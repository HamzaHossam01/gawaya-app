package com.example.gawaya.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.gawaya.GawayaApp
import com.example.gawaya.data.RepeatInterval
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object ReminderScheduler {
    const val CHANNEL_ID = "gawaya_reminders"
    const val WEEKLY_CHANNEL_ID = "gawaya_weekly"
    const val BUBBLE_CHANNEL_ID = "gawaya_bubble"
    val BRAND_COLOR = 0xFF3D4B2F.toInt()
    const val EXTRA_ITEM_ID = "extra_item_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_REPEAT = "extra_repeat"
    const val SNOOZE_MILLIS = 10L * 60L * 1000L

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        // Reminders: the only channel allowed to make a sound or vibrate.
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_reminders_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_reminders_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L, 120L, 180L)
                enableLights(true)
                lightColor = BRAND_COLOR
                setShowBadge(true)
            }
        )

        // Weekly summary: quiet, no sound, no vibration, never a badge.
        manager.createNotificationChannel(
            NotificationChannel(
                WEEKLY_CHANNEL_ID,
                context.getString(R.string.notif_channel_weekly_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_channel_weekly_desc)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )

        // Quick-save bubble: silent foreground notice, only while the bubble is on.
        manager.createNotificationChannel(
            NotificationChannel(
                BUBBLE_CHANNEL_ID,
                context.getString(R.string.notif_channel_bubble_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = context.getString(R.string.notif_channel_bubble_desc)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
    }

    /**
     * Pure helper for calculating next repeating reminder timestamp (unit-tested).
     */
    fun computeNextTriggerMillis(
        currentTriggerMillis: Long,
        repeat: RepeatInterval,
        nowMillis: Long = currentTriggerMillis
    ): Long? {
        if (repeat == RepeatInterval.NONE) return null
        val cal = Calendar.getInstance().apply { timeInMillis = currentTriggerMillis }
        var guard = 0
        do {
            when (repeat) {
                RepeatInterval.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                RepeatInterval.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                RepeatInterval.MONTHLY -> cal.add(Calendar.MONTH, 1)
                RepeatInterval.NONE -> return null
            }
            guard++
        } while (cal.timeInMillis <= nowMillis && guard < 120)
        return cal.timeInMillis
    }

    /**
     * Pure helper returning snooze target timestamp (+10 minutes).
     */
    fun computeSnoozeMillis(baseMillis: Long = System.currentTimeMillis()): Long =
        baseMillis + SNOOZE_MILLIS

    fun schedule(
        context: Context,
        itemId: Long,
        triggerAtMillis: Long,
        title: String,
        body: String,
        repeat: RepeatInterval
    ) {
        if (triggerAtMillis <= System.currentTimeMillis() - 5_000L) return
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ITEM_ID, itemId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
            putExtra(EXTRA_REPEAT, repeat.name)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(itemId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    fun cancel(context: Context, itemId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCodeFor(itemId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun requestCodeFor(itemId: Long): Int = (itemId.hashCode() and 0x7FFFFFFF)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra(ReminderScheduler.EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return
        val rawTitle = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val body = intent.getStringExtra(ReminderScheduler.EXTRA_BODY).orEmpty()
        val repeat = RepeatInterval.fromString(
            intent.getStringExtra(ReminderScheduler.EXTRA_REPEAT) ?: RepeatInterval.NONE.name
        )

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? GawayaApp)?.repository
                val prefs = repo?.preferences?.getOnce()
                val localized = if (prefs != null) {
                    com.example.gawaya.ui.createLocalizedContext(context, prefs.language)
                } else {
                    context
                }
                ReminderScheduler.ensureNotificationChannel(localized)

                val title = rawTitle.ifBlank { localized.getString(R.string.app_name) }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_ITEM_ID, itemId)
                }
                val openPi = PendingIntent.getActivity(
                    context,
                    ReminderScheduler.requestCodeFor(itemId),
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val snoozeIntent = Intent(context, SnoozeReceiver::class.java).apply {
                    putExtra(ReminderScheduler.EXTRA_ITEM_ID, itemId)
                    putExtra(ReminderScheduler.EXTRA_TITLE, title)
                    putExtra(ReminderScheduler.EXTRA_BODY, body)
                    putExtra(ReminderScheduler.EXTRA_REPEAT, repeat.name)
                }
                val snoozePi = PendingIntent.getBroadcast(
                    context,
                    ReminderScheduler.requestCodeFor(itemId) + 100000,
                    snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val doneIntent = Intent(context, ReminderDoneReceiver::class.java).apply {
                    putExtra(ReminderScheduler.EXTRA_ITEM_ID, itemId)
                    putExtra(ReminderScheduler.EXTRA_REPEAT, repeat.name)
                }
                val donePi = PendingIntent.getBroadcast(
                    context,
                    ReminderScheduler.requestCodeFor(itemId) + 200000,
                    doneIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED

                if (canNotify) {
                    val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_gawaya_mark)
                        .setColor(ReminderScheduler.BRAND_COLOR)
                        .setContentTitle(title)
                        .setContentText(body.take(160))
                        .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(400)))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                        .setAutoCancel(true)
                        .setContentIntent(openPi)
                        .addAction(0, localized.getString(R.string.reminder_snooze_10), snoozePi)
                        .addAction(0, localized.getString(R.string.reminder_done_action), donePi)
                        .build()
                    NotificationManagerCompat.from(context).notify(
                        ReminderScheduler.requestCodeFor(itemId),
                        notification
                    )
                }

                // Handle repeat scheduling or clear one-shot reminder
                if (repo != null) {
                    val now = System.currentTimeMillis()
                    val next = ReminderScheduler.computeNextTriggerMillis(
                        currentTriggerMillis = now,
                        repeat = repeat,
                        nowMillis = now
                    )
                    if (next != null) {
                        repo.updateReminderOnly(itemId, next, repeat)
                        ReminderScheduler.schedule(context, itemId, next, title, body, repeat)
                    } else {
                        repo.updateReminderOnly(itemId, null, RepeatInterval.NONE)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra(ReminderScheduler.EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val body = intent.getStringExtra(ReminderScheduler.EXTRA_BODY).orEmpty()
        val repeat = RepeatInterval.fromString(
            intent.getStringExtra(ReminderScheduler.EXTRA_REPEAT) ?: RepeatInterval.NONE.name
        )

        NotificationManagerCompat.from(context).cancel(ReminderScheduler.requestCodeFor(itemId))
        val snoozeAt = ReminderScheduler.computeSnoozeMillis()
        ReminderScheduler.schedule(context, itemId, snoozeAt, title, body, repeat)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? GawayaApp)?.repository ?: return@launch
                repo.updateReminderOnly(itemId, snoozeAt, repeat)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class ReminderDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra(ReminderScheduler.EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return
        val repeat = RepeatInterval.fromString(
            intent.getStringExtra(ReminderScheduler.EXTRA_REPEAT) ?: RepeatInterval.NONE.name
        )
        NotificationManagerCompat.from(context).cancel(ReminderScheduler.requestCodeFor(itemId))
        if (repeat == RepeatInterval.NONE) {
            ReminderScheduler.cancel(context, itemId)
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = (context.applicationContext as? GawayaApp)?.repository ?: return@launch
                    repo.updateReminderOnly(itemId, null, RepeatInterval.NONE)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? GawayaApp)?.repository ?: return@launch
                repo.rescheduleAllReminders()
                DailyMaintenanceScheduler.schedule(context)
                val prefs = repo.preferences.getOnce()
                if (prefs.weeklySummaryEnabled) {
                    WeeklySummaryScheduler.schedule(context)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Daily on-device maintenance: empties recycle-bin items older than 30 days and runs
 * the optional daily auto backup, even on days the user never opens the app.
 *
 * A plain AlarmManager alarm (no new dependency), re-armed after every run and after a
 * reboot, so it keeps working on a phone that is only opened once in a while.
 */
object DailyMaintenanceScheduler {
    const val REQUEST_CODE = 900_002
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    /**
     * Pure helper returning the next maintenance timestamp: tomorrow at 03:30 local time.
     */
    fun computeNextRunMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 3)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.timeInMillis = nowMillis + DAY_MILLIS
        }
        return cal.timeInMillis
    }

    fun schedule(context: Context, triggerAtMillis: Long = computeNextRunMillis()) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, DailyMaintenanceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val exact = !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms())
        runCatching {
            if (exact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }.onFailure {
            runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi) }
        }
    }
}

class DailyMaintenanceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? GawayaApp)?.repository
                if (repo != null) {
                    repo.purgeExpiredTrash()
                    repo.backupManager.runDailyAutoBackupIfNeeded(repo.preferences.getOnce())
                }
            } catch (_: Throwable) {
            } finally {
                DailyMaintenanceScheduler.schedule(context)
                pendingResult.finish()
            }
        }
    }
}

object WeeklySummaryScheduler {
    const val REQUEST_CODE = 900_001
    private const val NOTIFICATION_ID = 900_001
    private const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L

    /**
     * Pure helper returning the next weekly summary timestamp (~7 days ahead at 10:00 AM local).
     */
    fun computeNextWeeklyMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 7)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.timeInMillis = nowMillis + SEVEN_DAYS_MILLIS
        }
        return cal.timeInMillis
    }

    fun schedule(context: Context, triggerAtMillis: Long = computeNextWeeklyMillis()) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, WeeklySummaryReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, WeeklySummaryReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    internal fun notificationId(): Int = NOTIFICATION_ID
}

class WeeklySummaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as? GawayaApp)?.repository ?: return@launch
                val prefs = repo.preferences.getOnce()
                if (!prefs.weeklySummaryEnabled) return@launch

                val localized = com.example.gawaya.ui.createLocalizedContext(context, prefs.language)
                ReminderScheduler.ensureNotificationChannel(localized)
                val weekAgo = System.currentTimeMillis() - (7L * 24L * 60L * 60L * 1000L)
                val count = repo.countSavedSince(weekAgo)

                val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED

                if (canNotify && count > 0) {
                    val openIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(MainActivity.EXTRA_FILTER_LAST_WEEK, true)
                    }
                    val openPi = PendingIntent.getActivity(
                        context,
                        WeeklySummaryScheduler.REQUEST_CODE,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, ReminderScheduler.WEEKLY_CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_gawaya_mark)
                        .setColor(ReminderScheduler.BRAND_COLOR)
                        .setContentTitle(localized.getString(R.string.weekly_summary_title))
                        .setContentText(localized.getString(R.string.weekly_summary_body, count))
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                        .setCategory(NotificationCompat.CATEGORY_STATUS)
                        .setAutoCancel(true)
                        .setContentIntent(openPi)
                        .build()
                    NotificationManagerCompat.from(context).notify(
                        WeeklySummaryScheduler.notificationId(),
                        notification
                    )
                }

                // Schedule next week's summary
                WeeklySummaryScheduler.schedule(context)
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
