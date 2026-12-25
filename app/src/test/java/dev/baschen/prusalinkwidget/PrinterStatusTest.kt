package dev.baschen.prusalinkwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrinterStatusTest {
    // Shape taken from a CORE One, firmware 9.2.0.
    private val printing = """{"job":{"id":14,"progress":73.0,"time_remaining":1800,"time_printing":5795},
        "printer":{"state":"PRINTING","temp_bed":59.8,"target_bed":60.0,"temp_nozzle":224.8,"target_nozzle":225.0}}"""
    private val job = """{"id":14,"state":"PRINTING","progress":73.0,"time_remaining":1800,
        "time_printing":5795,
        "file":{"name":"BOAT_4~1.BGC","display_name":"boat_4_gearbox.bgcode","m_timestamp":7,
        "refs":{"download":"/usb/BOAT_4~1.BGC"}}}"""

    @Test fun `reads a running print`() {
        val s = PrinterStatus.parse(printing, job)
        assertEquals(PrinterStatus(
            "PRINTING", 73, 1800, 5795, "boat_4_gearbox", 225, 225, 60, 60, "/usb/BOAT_4~1.BGC", "14:BOAT_4~1.BGC:7",
        ), s)
        assertTrue(s.isPrinting && s.isActive)
    }

    @Test fun `falls back to the status job when the job answer is empty`() {
        val s = PrinterStatus.parse(printing, null)
        assertEquals(73, s.progress)
        assertNull(s.fileName)
    }

    @Test fun `idle printer has no job`() {
        val s = PrinterStatus.parse("""{"printer":{"state":"IDLE","temp_bed":21.2,"temp_nozzle":22.0}}""", null)
        assertEquals(PrinterStatus("IDLE", null, null, null, null, 22, null, 21, null, null, null), s)
        assertFalse(s.isActive)
    }

    @Test fun `uses the short name without a display name`() {
        val s = PrinterStatus.parse(printing, """{"progress":5,"file":{"name":"BOAT_4~1.BGC","display_name":null}}""")
        assertEquals("BOAT_4~1", s.fileName)
        assertNull(s.remainingSeconds)
    }

    @Test fun `normalizes the address`() {
        assertEquals("http://192.168.1.50", PrusaLinkClient.normalizeHost(" 192.168.1.50/ "))
        assertEquals("https://printer.example:8443", PrusaLinkClient.normalizeHost("https://printer.example:8443"))
        listOf("", "http://", "ftp://printer", "my printer").forEach { assertNull(it, PrusaLinkClient.normalizeHost(it)) }
    }
}
