package mx.atvsonar.app

import mx.atvsonar.app.data.Autoplay
import mx.atvsonar.app.data.Covers
import mx.atvsonar.app.data.Library
import mx.atvsonar.app.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoplayTest {
    private fun song(id: Long) = Song(id, "t$id", "a", "al", 1, "", 200_000, 0, 0, "", "/storage/emulated/0/Music/t$id.mp3", "/storage/emulated/0/Music", 0, "audio/mpeg", 1)

    @Test fun noRepiteLoQueEstaEnLaFila() {
        Library.setForPreview((1L..20L).map { song(it) })
        repeat(200) {
            val p = Autoplay.pick(setOf(1L, 2L, 3L))
            assertNotNull(p); assertFalse(p!!.id in setOf(1L, 2L, 3L))
        }
    }

    @Test fun bibliotecaChicaSiempreDaAlgo() {
        Library.setForPreview(listOf(song(1)))
        assertEquals(1L, Autoplay.pick(setOf(1L))!!.id)
    }

    @Test fun clavesDePortada() {
        assertEquals("playlist_ab12", Covers.fileKey("playlist:ab12"))
        assertTrue(Covers.supports("liked")); assertTrue(Covers.supports("playlist:x"))
        assertFalse(Covers.supports("album:3")); assertFalse(Covers.supports("artist:Refugio Norte"))
    }
}
