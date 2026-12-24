package com.example.gawaya.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.gawaya.GawayaApp
import com.example.gawaya.data.GawayaRepository
import com.example.gawaya.data.SavedItemEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 100% offline smart reminder helpers for Location (foreground-scoped Android LocationManager,
 * zero Play Services, zero network, zero ACCESS_BACKGROUND_LOCATION) and On-App-Open reminders.
 */
object SmartReminderHelper {

    const val EXTRA_GEOFENCE_ITEM_ID = "extra_geofence_item_id"
    const val DEFAULT_RADIUS_METERS = 250
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val GEOFENCE_REQUEST_OFFSET = 500_000

    /**
     * Pure Haversine distance in meters between two WGS-84 coordinates.
     */
    fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun isInsideGeofence(
        currentLat: Double,
        currentLon: Double,
        targetLat: Double,
        targetLon: Double,
        radiusMeters: Int
    ): Boolean {
        val safeRadius = radiusMeters.coerceAtLeast(10)
        return distanceMeters(currentLat, currentLon, targetLat, targetLon) <= safeRadius
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun getBestLastKnownLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        )
        return providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    fun registerGeofence(
        context: Context,
        itemId: Long,
        lat: Double,
        lon: Double,
        radiusMeters: Int
    ) {
        if (!hasLocationPermission(context)) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val pi = geofencePendingIntent(context, itemId, PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            lm.addProximityAlert(
                lat,
                lon,
                radiusMeters.coerceAtLeast(25).toFloat(),
                -1L,
                pi
            )
        }
    }

    fun cancelGeofence(context: Context, itemId: Long) {
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val intent = Intent(context, GeofenceReceiver::class.java).apply {
            putExtra(EXTRA_GEOFENCE_ITEM_ID, itemId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            geofenceRequestCode(itemId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            runCatching { lm.removeProximityAlert(pi) }
            pi.cancel()
        }
    }

    private fun geofencePendingIntent(context: Context, itemId: Long, flags: Int): PendingIntent {
        val intent = Intent(context, GeofenceReceiver::class.java).apply {
            putExtra(EXTRA_GEOFENCE_ITEM_ID, itemId)
        }
        return PendingIntent.getBroadcast(
            context,
            geofenceRequestCode(itemId),
            intent,
            flags or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun geofenceRequestCode(itemId: Long): Int =
        (itemId.hashCode() and 0x3FFFFFFF) + GEOFENCE_REQUEST_OFFSET

    fun showSmartReminderNotification(
        context: Context,
        item: SavedItemEntity,
        labelPrefix: String
    ) {
        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (!canNotify) return

        ReminderScheduler.ensureNotificationChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ITEM_ID, item.id)
        }
        val openPi = PendingIntent.getActivity(
            context,
            ReminderScheduler.requestCodeFor(item.id),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = buildString {
            append(labelPrefix)
            if (!item.reminderLocationLabel.isNullOrBlank()) {
                append(" • ").append(item.reminderLocationLabel)
            }
            if (item.content.isNotBlank()) {
                append("\n").append(item.content.take(140))
            }
        }
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_gawaya_mark)
            .setContentTitle(item.title.ifBlank { context.getString(R.string.app_name) })
            .setContentText(body.take(160))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        NotificationManagerCompat.from(context).notify(
            geofenceRequestCode(item.id),
            notification
        )
    }

    /**
     * Checks active LOCATION reminders against current last-known coordinates when the app
     * comes to the foreground (or when a proximity broadcast arrives).
     */
    suspend fun checkForegroundLocationReminders(
        context: Context,
        repo: GawayaRepository
    ): List<SavedItemEntity> {
        val loc = getBestLastKnownLocation(context) ?: return emptyList()
        val triggered = repo.checkAndTriggerLocationReminders(loc.latitude, loc.longitude)
        if (triggered.isNotEmpty()) {
            val prefs = repo.preferences.getOnce()
            val localized = com.example.gawaya.ui.createLocalizedContext(context, prefs.language)
            val prefix = localized.getString(R.string.reminder_type_location)
            triggered.forEach { item ->
                showSmartReminderNotification(localized, item, prefix)
                cancelGeofence(context, item.id)
            }
        }
        return triggered
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra(SmartReminderHelper.EXTRA_GEOFENCE_ITEM_ID, -1L)
        if (itemId <= 0L) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? GawayaApp)?.repository ?: return@launch
                val item = repo.getItemOnce(itemId) ?: return@launch
                if (item.reminderTriggered || item.deletedAt != null) return@launch
                val targetLat = item.reminderLat ?: return@launch
                val targetLon = item.reminderLon ?: return@launch
                val radius = item.reminderRadiusMeters ?: SmartReminderHelper.DEFAULT_RADIUS_METERS

                val lastLoc = SmartReminderHelper.getBestLastKnownLocation(context)
                val shouldTrigger = if (lastLoc != null) {
                    SmartReminderHelper.isInsideGeofence(
                        lastLoc.latitude,
                        lastLoc.longitude,
                        targetLat,
                        targetLon,
                        radius
                    )
                } else {
                    intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, true)
                }
                if (shouldTrigger) {
                    repo.markReminderTriggered(item.id, true)
                    val prefs = repo.preferences.getOnce()
                    val localized = com.example.gawaya.ui.createLocalizedContext(context, prefs.language)
                    SmartReminderHelper.showSmartReminderNotification(
                        localized,
                        item,
                        localized.getString(R.string.reminder_type_location)
                    )
                    SmartReminderHelper.cancelGeofence(context, item.id)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
