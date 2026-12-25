package dev.baschen.prusalinkwidget

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/** Slicer's filament estimate for a whole print, from the metadata at the start of a `.bgcode` file. */
data class FilamentUse(val grams: Double, val type: String?) {
    companion object {
        private const val HEADER_SIZE_AFTER_MAGIC = 4 // version
        private const val PRINTER_METADATA = 3
        private const val MAX_BLOCK = 256 * 1024

        /**
         * Reads only up to the printer metadata block, which PrusaSlicer writes uncompressed before the
         * thumbnails and the G-code. Returns null when the file is not binary G-code or has no estimate.
         * Format: https://github.com/prusa3d/libbgcode/blob/main/doc/specifications.md
         */
        @Throws(IOException::class)
        fun read(stream: InputStream): FilamentUse? {
            val input = DataInputStream(stream)
            val magic = ByteArray(4).also(input::readFully)
            if (String(magic, Charsets.US_ASCII) != "GCDE") return null
            input.readFully(ByteArray(HEADER_SIZE_AFTER_MAGIC))
            val checksumSize = if (input.u16() == 1) 4 else 0
            repeat(4) {
                val type = input.u16()
                val compression = input.u16()
                val size = input.i32()
                if (compression != 0 || size !in 0..MAX_BLOCK) return null
                input.u16() // encoding, always INI
                val data = ByteArray(size).also(input::readFully)
                if (type == PRINTER_METADATA) return parse(String(data, Charsets.UTF_8))
                input.readFully(ByteArray(checksumSize))
            }
            return null
        }

        /** Printers with several tools list one value per tool. */
        internal fun parse(ini: String): FilamentUse? {
            val values = ini.lines().associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
            val grams = values["filament used [g]"]?.split(',', ';')?.mapNotNull { it.trim().toDoubleOrNull() }?.sum()
            if (grams == null || grams <= 0) return null
            val type = values["filament_type"]?.split(',', ';')?.map(String::trim)?.filter(String::isNotEmpty)
                ?.distinct()?.joinToString("/")?.ifEmpty { null }
            return FilamentUse(grams, type)
        }

        private fun DataInputStream.u16() = readUnsignedByte() or (readUnsignedByte() shl 8)
        private fun DataInputStream.i32() = u16() or (u16() shl 16)
    }
}
