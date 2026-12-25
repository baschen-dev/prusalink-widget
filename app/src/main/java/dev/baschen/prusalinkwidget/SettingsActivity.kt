package dev.baschen.prusalinkwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import kotlin.concurrent.thread

class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val store = Store(this)
        val host = findViewById<EditText>(R.id.host)
        val key = findViewById<EditText>(R.id.key)
        if (savedInstanceState == null) host.setText(store.host)
        showSavedKey(key)

        findViewById<Button>(R.id.save).setOnClickListener { save(host, key, it) }

        val manager = getSystemService(AppWidgetManager::class.java)
        findViewById<Button>(R.id.add_widget).apply {
            visibility = if (manager.isRequestPinAppWidgetSupported) View.VISIBLE else View.GONE
            setOnClickListener {
                manager.requestPinAppWidget(ComponentName(context, PrinterWidget::class.java), null, null)
            }
        }
    }

    /** The saved key is never put back on screen, only its last characters. */
    private fun showSavedKey(field: EditText) {
        val key = Store(this).apiKey
        field.hint = when {
            key.isEmpty() -> null
            key.length < 8 -> getString(R.string.key_saved)
            else -> getString(R.string.key_saved_ending, key.takeLast(3))
        }
    }

    private fun save(host: EditText, key: EditText, button: View) {
        val result = findViewById<TextView>(R.id.result)
        val url = PrusaLinkClient.normalizeHost(host.text.toString())
        // Blank means: keep the saved key.
        val apiKey = key.text.toString().trim().ifEmpty { Store(this).apiKey }
        // Header values must be plain printable ASCII.
        if (url == null || apiKey.isEmpty() || apiKey.any { it !in '!'..'~' }) {
            result.setText(R.string.enter_both)
            return
        }
        Store(this).saveSettings(url, apiKey)
        key.text.clear()
        showSavedKey(key)
        result.setText(R.string.testing)
        button.isEnabled = false
        val app = applicationContext
        thread {
            val problem = RefreshWorker.refresh(app)
            PrinterWidget.redraw(app)
            if (PrinterWidget.isPlaced(app)) RefreshWorker.refreshNow(app) // restarts the polling
            runOnUiThread {
                button.isEnabled = true
                result.setText(
                    when (problem) {
                        Store.Problem.NONE -> R.string.connected
                        Store.Problem.BAD_KEY -> R.string.test_bad_key
                        Store.Problem.OFFLINE -> R.string.test_offline
                    }
                )
            }
        }
    }
}
