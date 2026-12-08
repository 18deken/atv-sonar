package mx.atvsonar.app

import mx.atvsonar.app.data.LibState
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.online.DzTrack
import mx.atvsonar.app.online.LocalMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalMatchTest {
    private fun song(id: Long, title: String, artist: String, sec: Int) =
        Song(id, title, artist, "Álbum", 1, artist, sec * 1000L, 1, 2022, "", "/m/$title.mp3", "/m", 0, "audio/mpeg", 1)

    private fun dz(title: String, artist: String, sec: Int) = DzTrack(9, title, artist, 1, "Álbum", 1, sec, null, null)

    private val lib = LibState(loaded = true, songs = listOf(
        song(1, "Tití Me Preguntó", "Bad Bunny", 243),
        song(2, "La Bachata", "Manuel Turizo", 162),
        song(3, "Ella Baila Sola", "Eslabon Armado, Peso Pluma", 165),
    ))

    @Test fun encuentraConAcentosYMayusculas() {
        assertEquals(1L, LocalMatch.find(dz("TITI ME PREGUNTO", "Bad Bunny", 244), lib)?.id)
    }

    @Test fun encuentraConVariosArtistas() {
        assertEquals(3L, LocalMatch.find(dz("Ella Baila Sola", "Eslabon Armado", 165), lib)?.id)
    }

    @Test fun noConfundeOtraVersion() {
        assertNull(LocalMatch.find(dz("La Bachata", "Manuel Turizo", 240), lib))   // otra duración: otra versión
        assertNull(LocalMatch.find(dz("La Bachata", "Otro Artista", 162), lib))
    }
}
