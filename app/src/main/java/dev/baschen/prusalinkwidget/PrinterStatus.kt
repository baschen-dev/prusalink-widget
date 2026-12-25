package dev.baschen.prusalinkwidget

import org.json.JSONObject

/** What the widget shows, parsed from PrusaLink's `/api/v1/status` and `/api/v1/job`. */
data class PrinterStatus(
    val state: String,
    val progress: Int?,
    val remainingSeconds: Long?,
    val elapsedSeconds: Long?,
    val fileName: String?,
    val nozzle: Int?,
    val nozzleTarget: Int?,
    val bed: Int?,
    val bedTarget: Int?,
    /** Path of the G-code file on the printer, for one more read of its metadata. */
    val downloadPath: String?,
    /** Changes with every job, so file metadata is read once per print. */
    val jobKey: String?,
) {
    val isPrinting get() = state == "PRINTING"

    /** States that can change soon, so the widget polls faster. */
    val isActive get() = state in setOf("PRINTING", "PAUSED", "BUSY", "ATTENTION")

    val needsAttention get() = state in setOf("PAUSED", "ATTENTION", "ERROR")

    companion object {
        /** [jobJson] is null when the printer has no job (HTTP 204). */
        fun parse(statusJson: String, jobJson: String?): PrinterStatus {
            val status = JSONObject(statusJson)
            val printer = status.getJSONObject("printer")
            val job = jobJson?.takeIf { it.isNotBlank() }?.let(::JSONObject) ?: status.optJSONObject("job")
            val file = job?.optJSONObject("file")
            return PrinterStatus(
                state = printer.optString("state", "UNKNOWN"),
                progress = job?.number("progress")?.toInt()?.coerceIn(0, 100),
                remainingSeconds = job?.number("time_remaining")?.toLong()?.takeIf { it >= 0 },
                elapsedSeconds = job?.number("time_printing")?.toLong()?.takeIf { it >= 0 },
                fileName = file?.run { text("display_name") ?: text("name") }?.replace(EXTENSION, ""),
                nozzle = printer.number("temp_nozzle")?.let(Math::round)?.toInt(),
                nozzleTarget = printer.number("target_nozzle")?.let(Math::round)?.toInt(),
                bed = printer.number("temp_bed")?.let(Math::round)?.toInt(),
                bedTarget = printer.number("target_bed")?.let(Math::round)?.toInt(),
                downloadPath = file?.optJSONObject("refs")?.text("download")?.takeIf { it.startsWith("/") },
                jobKey = job?.number("id")?.let { "${it.toLong()}:${file?.text("name")}:${file?.optLong("m_timestamp")}" },
            )
        }

        private val EXTENSION = Regex("\\.(bgcode|gcode|bgc|gco|g)$", RegexOption.IGNORE_CASE)

        private fun JSONObject.number(key: String): Double? = optDouble(key).takeUnless { it.isNaN() }

        private fun JSONObject.text(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    }
}
