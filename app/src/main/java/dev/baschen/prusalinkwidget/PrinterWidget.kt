package dev.baschen.prusalinkwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.util.Date

class PrinterWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        redraw(context)
        RefreshWorker.startPeriodic(context)
        RefreshWorker.refreshNow(context)
    }

    override fun onDisabled(context: Context) = RefreshWorker.stop(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            redraw(context, refreshing = true)
            RefreshWorker.refreshNow(context)
        }
    }

    companion object {
        private const val ACTION_REFRESH = "dev.baschen.prusalinkwidget.REFRESH"

        private fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, PrinterWidget::class.java))

        fun isPlaced(context: Context) = ids(context).isNotEmpty()

        fun redraw(context: Context, refreshing: Boolean = false) {
            val ids = ids(context)
            if (ids.isEmpty()) return
            val views = RemoteViews(
                mapOf(
                    SizeF(110f, 40f) to build(context, R.layout.widget_small, refreshing),
                    SizeF(220f, 100f) to build(context, R.layout.widget_large, refreshing),
                )
            )
            AppWidgetManager.getInstance(context).updateAppWidget(ids, views)
        }

        /** Both layouts share view ids. Actions on ids a layout lacks are ignored. */
        private fun build(context: Context, layout: Int, refreshing: Boolean): RemoteViews {
            val store = Store(context)
            val status = store.status
            val views = RemoteViews(context.packageName, layout)

            views.setOnClickPendingIntent(
                R.id.root,
                PendingIntent.getActivity(
                    context, 0, Intent(context, SettingsActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            views.setOnClickPendingIntent(
                R.id.refresh,
                PendingIntent.getBroadcast(
                    context, 0,
                    Intent(context, PrinterWidget::class.java).setAction(ACTION_REFRESH),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )

            val problem = when {
                !store.isConfigured -> R.string.not_set_up
                store.problem == Store.Problem.BAD_KEY -> R.string.bad_key
                store.problem == Store.Problem.OFFLINE -> R.string.offline
                else -> null
            }
            val alert = store.isConfigured && (problem != null || status?.needsAttention == true)
            views.setTextViewText(
                R.id.state, context.getString(problem ?: status?.let { label(it.state) } ?: R.string.loading),
            )
            views.setColorStateList(
                R.id.state, "setTextColor", if (alert) R.color.widget_alert else R.color.widget_accent,
            )

            val progress = status?.progress
            views.setTextViewText(R.id.percent, progress?.let { context.getString(R.string.percent, it) } ?: "–")
            views.setProgressBar(R.id.progress, 100, progress ?: 0, false)
            views.setTextViewText(
                R.id.file,
                status?.fileName ?: context.getString(if (store.isConfigured) R.string.no_job else R.string.tap_to_set_up),
            )

            val ends = status?.takeIf { it.isPrinting }?.remainingSeconds
                ?.let { context.getString(R.string.ends, clock(context, store.fetchedAt + it * 1000)) }
            views.setTextViewText(R.id.ends, ends.orEmpty())
            views.setViewVisibility(R.id.ends, if (ends == null) View.GONE else View.VISIBLE)

            views.setTextViewText(
                R.id.temps,
                if (status?.nozzle == null || status.bed == null) "" else context.getString(
                    R.string.temps, temp(status.nozzle, status.nozzleTarget), temp(status.bed, status.bedTarget),
                ),
            )
            views.setTextViewText(
                R.id.updated,
                when {
                    refreshing -> context.getString(R.string.refreshing)
                    store.fetchedAt == 0L -> ""
                    else -> clock(context, store.fetchedAt)
                },
            )
            return views
        }

        private fun temp(actual: Int, target: Int?) =
            if (target == null || target == 0) "$actual°" else "$actual/$target°"

        /** Time of day, with the weekday when it is not today. */
        private fun clock(context: Context, millis: Long): String {
            val time = DateFormat.getTimeFormat(context).format(Date(millis))
            return if (DateUtils.isToday(millis)) time else "${DateFormat.format("EEE", millis)} $time"
        }

        private fun label(state: String) = when (state) {
            "IDLE" -> R.string.state_idle
            "READY" -> R.string.state_ready
            "BUSY" -> R.string.state_busy
            "PRINTING" -> R.string.state_printing
            "PAUSED" -> R.string.state_paused
            "FINISHED" -> R.string.state_finished
            "STOPPED" -> R.string.state_stopped
            "ATTENTION" -> R.string.state_attention
            "ERROR" -> R.string.state_error
            else -> R.string.state_unknown
        }
    }
}
