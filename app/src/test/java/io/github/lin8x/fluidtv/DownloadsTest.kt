package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.feature.Downloads
import io.github.lin8x.fluidtv.ui.dlLine
import io.github.lin8x.fluidtv.ui.dlSize
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class DownloadsTest {
    @Test fun freeNameCountsUpAndSkipsPartFiles() {
        val d = Files.createTempDirectory("dl").toFile()
        assertEquals("report.pdf", Downloads.freeName(d, "report.pdf"))
        java.io.File(d, "report.pdf").writeText("x")
        assertEquals("report (2).pdf", Downloads.freeName(d, "report.pdf"))
        java.io.File(d, "report (2).pdf.part").writeText("")
        assertEquals("report (3).pdf", Downloads.freeName(d, "report.pdf"))
    }

    @Test fun freeNameCleansBadNames() {
        val d = Files.createTempDirectory("dl").toFile()
        assertEquals("a_b_c.txt", Downloads.freeName(d, "a/b\\c.txt"))
        assertEquals("passwd", Downloads.freeName(d, "../passwd".replace("/", "")))
        assertEquals("download", Downloads.freeName(d, "  "))
    }

    @Test fun statusLines() {
        val it = Downloads.Item("d1", "a.zip", "https://x/a.zip", 0, 0, "running", 0, "/tmp/a.zip")
        assertEquals("1.0 MB of 2.0 MB · about 2 s left", dlLine(it, Downloads.Prog(1_000_000, 2_000_000, 500_000)))
        assertEquals("Failed · the server said 404", dlLine(it.copy(status = "failed", why = "the server said 404"), null))
        assertEquals("Paused · 840 KB of 1.2 MB", dlLine(it.copy(status = "paused", done = 840_000, size = 1_200_000), null))
        assertEquals("78 MB", dlSize(78_000_000))
    }
}
