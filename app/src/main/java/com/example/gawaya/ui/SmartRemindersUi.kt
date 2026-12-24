package com.example.gawaya.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.gawaya.data.ReminderType
import com.example.gawaya.data.RepeatInterval
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.reminders.SmartReminderHelper
import java.util.Calendar
import java.util.Locale

/**
 * Unified 3-mode offline reminder picker:
 * - TIME (AlarmManager + repeat interval)
 * - LOCATION (native LocationManager proximity + foreground check; zero Play Services, zero background location)
 * - ON_APP_OPEN (in-app alert on next Gawaya launch)
 */
@Composable
fun SmartReminderPickerDialog(
    titleOverride: String? = null,
    currentType: ReminderType = ReminderType.TIME,
    currentReminderAt: Long? = null,
    currentRepeat: RepeatInterval = RepeatInterval.NONE,
    currentLat: Double? = null,
    currentLon: Double? = null,
    currentRadiusMeters: Int? = null,
    currentLocationLabel: String? = null,
    hasExistingReminder: Boolean = currentReminderAt != null || currentType != ReminderType.TIME,
    onSetTime: (Long, RepeatInterval) -> Unit,
    onSetLocation: (lat: Double, lon: Double, radiusMeters: Int, label: String) -> Unit,
    onSetAppOpen: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    skipLabel: String? = null
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current

    var selectedType by remember { mutableStateOf(currentType) }
    var selectedRepeat by remember { mutableStateOf(currentRepeat) }

    var label by remember { mutableStateOf(currentLocationLabel.orEmpty()) }
    var latText by remember { mutableStateOf(currentLat?.let { String.format(Locale.US, "%.5f", it) }.orEmpty()) }
    var lonText by remember { mutableStateOf(currentLon?.let { String.format(Locale.US, "%.5f", it) }.orEmpty()) }
    var radiusText by remember {
        mutableStateOf((currentRadiusMeters ?: SmartReminderHelper.DEFAULT_RADIUS_METERS).toString())
    }
    var locationNotice by remember { mutableStateOf<String?>(null) }

    val locNotAvail = stringResource(R.string.reminder_location_not_available)
    val locPermNeeded = stringResource(R.string.reminder_location_permission_needed)
    val locInvalid = stringResource(R.string.reminder_location_invalid)

    fun fillCurrentLocation() {
        val loc = SmartReminderHelper.getBestLastKnownLocation(context)
        if (loc != null) {
            latText = String.format(Locale.US, "%.5f", loc.latitude)
            lonText = String.format(Locale.US, "%.5f", loc.longitude)
            locationNotice = null
        } else {
            locationNotice = locNotAvail
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fillCurrentLocation()
        } else {
            locationNotice = locPermNeeded
        }
    }

    val oneHour = remember { System.currentTimeMillis() + 3_600_000L }
    val tomorrowMorning = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val nextWeek = remember {
        Calendar.getInstance().apply {
            add(Calendar.WEEK_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(
                    text = titleOverride ?: stringResource(R.string.reminder_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            ProvideLocalizedDialogContent(activeLang) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GawayaSegmentedControl(
                        options = listOf(
                            ReminderType.TIME to stringResource(R.string.reminder_type_time),
                            ReminderType.LOCATION to stringResource(R.string.reminder_type_location),
                            ReminderType.ON_APP_OPEN to stringResource(R.string.reminder_type_app_open)
                        ),
                        selected = selectedType,
                        onSelect = {
                            selectedType = it
                            locationNotice = null
                        },
                        optionTestTag = { "reminder_mode_${it.name.lowercase()}" }
                    )

                    when (selectedType) {
                        ReminderType.TIME -> {
                            val repeatOptions = listOf(
                                RepeatInterval.NONE to R.string.repeat_none,
                                RepeatInterval.DAILY to R.string.repeat_daily,
                                RepeatInterval.WEEKLY to R.string.repeat_weekly,
                                RepeatInterval.MONTHLY to R.string.repeat_monthly
                            )
                            Text(
                                text = stringResource(R.string.reminder_repeat_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            GawayaSegmentedControl(
                                options = repeatOptions.take(2).map { (i, res) -> i to stringResource(res) },
                                selected = selectedRepeat,
                                onSelect = { selectedRepeat = it }
                            )
                            GawayaSegmentedControl(
                                options = repeatOptions.drop(2).map { (i, res) -> i to stringResource(res) },
                                selected = selectedRepeat,
                                onSelect = { selectedRepeat = it }
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            listOf(
                                oneHour to R.string.reminder_in_1_hour,
                                tomorrowMorning to R.string.reminder_tomorrow_morning,
                                nextWeek to R.string.reminder_next_week
                            ).forEach { (timestamp, labelRes) ->
                                OutlinedButton(
                                    onClick = { onSetTime(timestamp, selectedRepeat) },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("reminder_preset_$labelRes")
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        ReminderType.LOCATION -> {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.reminder_location_honesty_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            GawayaSecondaryButton(
                                text = stringResource(R.string.reminder_use_current_location),
                                onClick = {
                                    if (SmartReminderHelper.hasLocationPermission(context)) {
                                        fillCurrentLocation()
                                    } else {
                                        locationPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reminder_use_location_btn")
                            )

                            OutlinedTextField(
                                value = label,
                                onValueChange = { label = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.reminder_location_label)) },
                                placeholder = { Text(stringResource(R.string.reminder_location_label_hint)) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = latText,
                                    onValueChange = {
                                        latText = it
                                        locationNotice = null
                                    },
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.reminder_location_lat)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reminder_lat_input")
                                )
                                OutlinedTextField(
                                    value = lonText,
                                    onValueChange = {
                                        lonText = it
                                        locationNotice = null
                                    },
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.reminder_location_lon)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("reminder_lon_input")
                                )
                            }

                            OutlinedTextField(
                                value = radiusText,
                                onValueChange = { radiusText = it.filter { ch -> ch.isDigit() } },
                                singleLine = true,
                                label = { Text(stringResource(R.string.reminder_location_radius)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (!locationNotice.isNullOrBlank()) {
                                Text(
                                    text = locationNotice!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            GawayaPrimaryButton(
                                text = stringResource(R.string.reminder_save_btn),
                                onClick = {
                                    val lat = latText.trim().replace(',', '.').toDoubleOrNull()
                                    val lon = lonText.trim().replace(',', '.').toDoubleOrNull()
                                    val radius = radiusText.toIntOrNull() ?: SmartReminderHelper.DEFAULT_RADIUS_METERS
                                    if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                                        locationNotice = locInvalid
                                        return@GawayaPrimaryButton
                                    }
                                    onSetLocation(lat, lon, radius, label)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reminder_save_location_btn")
                            )
                        }

                        ReminderType.ON_APP_OPEN -> {
                            Text(
                                text = stringResource(R.string.reminder_app_open_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            GawayaPrimaryButton(
                                text = stringResource(R.string.reminder_save_btn),
                                onClick = onSetAppOpen,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("reminder_save_app_open_btn")
                            )
                        }
                    }

                    if (hasExistingReminder) {
                        TextButton(
                            onClick = onClear,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("reminder_clear_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.reminder_cancel_btn),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogDismissButton(
                    text = skipLabel ?: stringResource(R.string.action_close),
                    onClick = onDismiss
                )
            }
        }
    )
}

@Composable
fun ActiveRemindersDialog(
    reminders: List<SavedItemEntity>,
    onOpenItem: (Long) -> Unit,
    onCancelReminder: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val activeLang = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(
                    text = stringResource(R.string.reminder_manage_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            ProvideLocalizedDialogContent(activeLang) {
                if (reminders.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.reminder_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.reminder_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .testTag("active_reminders_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(reminders, key = { it.id }) { item ->
                            val rType = ReminderType.fromString(item.reminderType)
                            val typeLabel = stringResource(
                                when (rType) {
                                    ReminderType.TIME -> R.string.reminder_type_time
                                    ReminderType.LOCATION -> R.string.reminder_type_location
                                    ReminderType.ON_APP_OPEN -> R.string.reminder_type_app_open_full
                                }
                            )
                            val icon = when (rType) {
                                ReminderType.TIME -> GawayaIcons.Alarm
                                ReminderType.LOCATION -> GawayaIcons.LocationOn
                                ReminderType.ON_APP_OPEN -> GawayaIcons.Schedule
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.background,
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenItem(item.id) }
                                    .testTag("active_reminder_row_${item.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = typeLabel,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title.ifBlank { item.content.take(40) },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val detailLine = when (rType) {
                                            ReminderType.LOCATION -> {
                                                val lbl = item.reminderLocationLabel.orEmpty()
                                                val rad = item.reminderRadiusMeters ?: SmartReminderHelper.DEFAULT_RADIUS_METERS
                                                if (lbl.isNotBlank()) "$typeLabel · $lbl"
                                                else "$typeLabel · ${stringResource(R.string.reminder_radius_fmt, rad)}"
                                            }
                                            ReminderType.ON_APP_OPEN -> typeLabel
                                            ReminderType.TIME -> typeLabel
                                        }
                                        Text(
                                            text = detailLine,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { onCancelReminder(item.id) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("cancel_reminder_btn_${item.id}")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_cancel),
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_close),
                    onClick = onDismiss
                )
            }
        }
    )
}

@Composable
fun SmartReminderAlertDialog(
    title: String,
    items: List<SavedItemEntity>,
    onOpenItem: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val activeLang = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            ProvideLocalizedDialogContent(activeLang) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEachIndexed { idx, item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenItem(item.id) }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = item.title.ifBlank { item.content.take(40) },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.content.isNotBlank() && item.content != item.title) {
                                Text(
                                    text = item.content.take(100),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = stringResource(R.string.reminder_open_item),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (idx < items.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogConfirmButton(
                    text = stringResource(R.string.reminder_dismiss),
                    onClick = onDismiss
                )
            }
        }
    )
}
