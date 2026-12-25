package dev.baschen.prusalinkwidget

import android.content.Context
import android.content.SharedPreferences

/** Settings and the last answer from the printer, in the app's private storage. */
class Store(context: Context) {
    enum class Problem { NONE, OFFLINE, BAD_KEY }

    private val prefs = context.getSharedPreferences("prusalink", Context.MODE_PRIVATE)

    val host: String get() = prefs.getString("host", null).orEmpty()
    val apiKey: String get() = prefs.getString("key", null).orEmpty()
    val isConfigured get() = host.isNotEmpty() && apiKey.isNotEmpty()

    /** When [status] was read from the printer, in epoch milliseconds. */
    val fetchedAt: Long get() = prefs.getLong("fetchedAt", 0)

    val problem: Problem
        get() = Problem.entries.firstOrNull { it.name == prefs.getString("problem", null) } ?: Problem.NONE

    val status: PrinterStatus?
        get() = prefs.getString("status", null)?.let {
            runCatching { PrinterStatus.parse(it, prefs.getString("job", null)) }.getOrNull()
        }

    fun saveSettings(host: String, apiKey: String) = edit {
        if (host != this@Store.host) clear()
        putString("host", host)
        putString("key", apiKey)
    }

    fun saveResponse(response: PrusaLinkClient.Response, now: Long) = edit {
        putString("status", response.status)
        putString("job", response.job)
        putLong("fetchedAt", now)
        putString("problem", Problem.NONE.name)
    }

    /** Filament of the job [jobKey], or null when unknown. */
    fun filament(jobKey: String?): FilamentUse? {
        val grams = prefs.getFloat("filamentGrams", 0f)
        if (!isFilamentKnown(jobKey) || grams <= 0) return null
        return FilamentUse(grams.toDouble(), prefs.getString("filamentType", null))
    }

    /** True once the file of [jobKey] was read, even when it had no estimate. */
    fun isFilamentKnown(jobKey: String?) = jobKey != null && prefs.getString("filamentJob", null) == jobKey

    fun saveFilament(jobKey: String, use: FilamentUse?) = edit {
        putString("filamentJob", jobKey)
        putFloat("filamentGrams", use?.grams?.toFloat() ?: 0f)
        putString("filamentType", use?.type)
    }

    fun saveProblem(problem: Problem) = edit { putString("problem", problem.name) }

    private fun edit(change: SharedPreferences.Editor.() -> Unit) = prefs.edit().apply(change).apply()
}
