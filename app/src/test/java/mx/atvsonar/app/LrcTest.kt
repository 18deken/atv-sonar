package mx.atvsonar.app

import mx.atvsonar.app.data.LyricLine
import mx.atvsonar.app.data.Lrc
import mx.atvsonar.app.ui.currentLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {
    private val lrc = """
        [ar:Refugio Norte]
        [ti:Ni Mil Disculpas]
        [00:12.50] Primera línea
        [00:15.3]Segunda
        [00:20.123][01:05.00] Coro repetido
        [00:25.00]
    """.trimIndent()

    @Test fun lee() {
        val l = Lrc.parse(lrc)
        assertEquals(5, l.size)
        assertEquals(LyricLine(12_500, "Primera línea"), l[0])
        assertEquals(15_300, l[1].timeMs)
        assertEquals(20_123, l[2].timeMs)
        assertEquals("Coro repetido", l[2].text)
        assertEquals(65_000, l.last().timeMs) // el coro repetido queda al final por orden de tiempo
        assertTrue(Lrc.isSynced(lrc))
        assertFalse(Lrc.isSynced("solo texto\nsin tiempos"))
    }

    @Test fun offset() {
        val l = Lrc.parse("[offset:+500]\n[00:10.00] a\n[00:11.00] b")
        assertEquals(9_500, l[0].timeMs)
    }

    @Test fun mover() {
        val s = Lrc.shift("[00:10.00] a\n[00:11.00] b", 500)
        assertEquals("[00:10.50] a\n[00:11.50] b", s)
        assertEquals(0, Lrc.parse(Lrc.shift("[00:00.20] a\n[00:01.00] b", -1000))[0].timeMs)
    }

    @Test fun textoPlano() {
        assertEquals("Primera línea\nSegunda\nCoro repetido", Lrc.plain(lrc).lines().take(3).joinToString("\n"))
    }

    @Test fun lineaActual() {
        val l = Lrc.parse(lrc)
        assertEquals(-1, currentLine(l, 5_000))
        assertEquals(0, currentLine(l, 13_000))
        assertEquals(1, currentLine(l, 15_200)) // 150 ms de margen
        assertEquals(4, currentLine(l, 200_000))
    }
}
