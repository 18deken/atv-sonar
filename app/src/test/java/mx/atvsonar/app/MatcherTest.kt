package mx.atvsonar.app

import mx.atvsonar.app.data.Match
import mx.atvsonar.app.data.Matcher
import mx.atvsonar.app.data.Scanner
import mx.atvsonar.app.data.Song
import mx.atvsonar.app.data.TagData
import mx.atvsonar.app.data.TrackQuery
import mx.atvsonar.app.data.UNKNOWN_ALBUM
import mx.atvsonar.app.data.UNKNOWN_ARTIST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatcherTest {
    private fun song(title: String, artist: String, file: String, dur: Long = 201_000) =
        Song(1, title, artist, UNKNOWN_ALBUM, 5, "", dur, 0, 0, "", "/storage/emulated/0/Music/$file", "/storage/emulated/0/Music", 0, "audio/x-wav", 1)

    private fun m(title: String, artist: String, dur: Long, album: String = "X") =
        Match("Spotify", title, title, listOf(artist), album, listOf(artist), "2024-01-01", 1, 1, dur, null)

    @Test fun nombreDeArchivo() {
        val q = Matcher.queryFor(song("01 - Refugio Norte - Ni Mil Disculpas (Official Video)", UNKNOWN_ARTIST, "01 - Refugio Norte - Ni Mil Disculpas (Official Video).wav"))
        assertEquals("Refugio Norte", q.artist)
        assertEquals("Ni Mil Disculpas", q.title)
    }

    @Test fun usaEtiquetasSiHay() {
        val q = Matcher.queryFor(song("Goodbyes", "3 Doors Down", "track3.mp3"))
        assertEquals("Goodbyes", q.title); assertEquals("3 Doors Down", q.artist)
    }

    @Test fun eligeLaCorrecta() {
        val q = TrackQuery("Ni Mil Disculpas", "Refugio Norte", "", 201_000)
        val good = Matcher.score(q, m("Ni Mil Disculpas", "Refugio Norte", 200_500))
        val live = Matcher.score(q, m("Ni Mil Disculpas - En Vivo", "Refugio Norte", 260_000))
        val other = Matcher.score(q, m("Mil Disculpas", "Otro Grupo", 180_000))
        assertTrue("good=$good", good > 0.9)
        assertTrue(good > live); assertTrue(live > other)
        assertTrue("other=$other", other < 0.72)
    }

    @Test fun acentosYMayusculas() {
        assertTrue(Matcher.sim("Kilómetros de Ausencia", "KILOMETROS DE AUSENCIA") == 1.0)
    }

    @Test fun etiquetasWavReemplazanMediaStore() {
        val s = song("archivo", UNKNOWN_ARTIST, "archivo.wav")
        val t = Scanner.applyTags(s, TagData(title = "Ni Mil Disculpas", artist = "Refugio Norte", album = "De Repente", track = "3", disc = "1", year = "2025"))
        assertEquals("Ni Mil Disculpas", t.title); assertEquals("Refugio Norte", t.artist); assertEquals("De Repente", t.album)
        assertEquals(1003, t.track); assertEquals(2025, t.year)
        assertTrue(t.albumId >= Scanner.SYNTH_ALBUM)
    }

    @Test fun mapaDeTagLib() {
        val t = TagData.fromMap(mapOf("TITLE" to arrayOf("A"), "ARTIST" to arrayOf("X", "Y"), "TRACKNUMBER" to arrayOf("4/12"), "DATE" to arrayOf("2019-05-01")))
        assertEquals("X, Y", t.artist); assertEquals("4", t.track); assertEquals("2019", t.year)
    }
}
