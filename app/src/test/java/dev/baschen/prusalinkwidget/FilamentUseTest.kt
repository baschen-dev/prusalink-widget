package dev.baschen.prusalinkwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException

class FilamentUseTest {
    private fun ByteArrayOutputStream.le(value: Int, bytes: Int) = repeat(bytes) { write(value shr (8 * it)) }

    private fun file(metadata: String, compression: Int = 0): ByteArray = ByteArrayOutputStream().apply {
        write("GCDE".toByteArray()); le(1, 4); le(1, 2)
        for ((type, text) in listOf(0 to "Producer=PrusaSlicer 2.9.7\n", 3 to metadata)) {
            le(type, 2); le(compression, 2); le(text.length, 4); le(0, 2)
            write(text.toByteArray()); le(0, 4)
        }
    }.toByteArray()

    private val metadata = "filament_type=PLA\nfilament used [mm]=17499.62\nfilament used [g]=52.19\n"

    @Test fun `reads grams and type`() =
        assertEquals(FilamentUse(52.19, "PLA"), FilamentUse.read(file(metadata).inputStream()))

    @Test fun `adds up several tools`() =
        assertEquals(FilamentUse(15.5, "PLA/PETG"), FilamentUse.parse("filament_type=PLA;PETG;PLA\nfilament used [g]=10.5, 5.0, 0"))

    @Test fun `ignores files without an estimate`() {
        assertNull(FilamentUse.read("; plain G-code".byteInputStream()))
        assertNull(FilamentUse.read(file("filament_type=PLA\n").inputStream()))
        assertNull(FilamentUse.read(file(metadata, compression = 1).inputStream()))
    }

    @Test fun `a cut off file is an error, so it is read again`() {
        assertThrows(EOFException::class.java) { FilamentUse.read(file(metadata).copyOf(60).inputStream()) }
    }
}
