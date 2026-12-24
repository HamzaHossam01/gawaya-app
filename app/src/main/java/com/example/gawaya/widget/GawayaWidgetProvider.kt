package com.example.gawaya.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.gawaya.quicksave.QuickSaveActivity

class GawayaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.gawaya_widget_layout)

        val quickSaveIntent = Intent(context, QuickSaveActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val quickSavePi = PendingIntent.getActivity(
            context,
            widgetId,
            quickSaveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Tapping the mark opens Gawaya itself, on the saved list - not a blank launch.
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "saved")
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            widgetId + 100000,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val localized = com.example.gawaya.ui.createLocalizedContext(
            context,
            com.example.gawaya.ui.GawayaLocaleHelper.getSavedLanguage(context)
        )
        views.setTextViewText(R.id.widget_input_trigger, localized.getString(R.string.widget_hint))
        views.setTextViewText(R.id.widget_save_btn, localized.getString(R.string.action_save))
        views.setContentDescription(R.id.widget_mark, localized.getString(R.string.app_name))
        views.setOnClickPendingIntent(R.id.widget_input_trigger, quickSavePi)
        views.setOnClickPendingIntent(R.id.widget_save_btn, quickSavePi)
        views.setOnClickPendingIntent(R.id.widget_mark, openAppPi)
        manager.updateAppWidget(widgetId, views)
    }
}
