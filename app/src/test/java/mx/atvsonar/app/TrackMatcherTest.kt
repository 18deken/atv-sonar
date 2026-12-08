package mx.atvsonar.app

import mx.atvsonar.app.data.YtCandidate
import mx.atvsonar.app.online.MatchTarget
import mx.atvsonar.app.online.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMatcherTest {
    private fun c(id: String, title: String, artists: List<String>, dur: Int, atv: Boolean = false, video: Boolean = false, album: String = "") =
        YtCandidate(id, title, artists, album, dur, atv, video, null)

    @Test fun prefiereAudioOficialSobreLiveYRemix() {
        val t = MatchTarget("Tití Me Preguntó", "Bad Bunny", "Un Verano Sin Ti", 243)
        val r = TrackMatcher.rank(t, listOf(
            c("live", "Tití Me Preguntó (En Vivo)", listOf("Bad Bunny"), 260),
            c("vid", "Bad Bunny - Tití Me Preguntó (Official Video)", listOf("Bad Bunny"), 290, video = true),
            c("ok", "Tití Me Preguntó", listOf("Bad Bunny"), 244, atv = true, album = "Un Verano Sin Ti"),
            c("remix", "Tití Me Preguntó (Remix)", listOf("Bad Bunny", "DJ X"), 230),
        ))
        assertEquals("ok", r.best!!.candidate.videoId)
        assertTrue(r.confident)
    }

    @Test fun aceptaVariantePedida() {
        val t = MatchTarget("Despacito (Remix)", "Luis Fonsi", "", 229)
        val r = TrackMatcher.rank(t, listOf(
            c("orig", "Despacito", listOf("Luis Fonsi", "Daddy Yankee"), 229, atv = true),
            c("rmx", "Despacito (Remix)", listOf("Luis Fonsi", "Daddy Yankee", "Justin Bieber"), 229, atv = true),
        ))
        assertEquals("rmx", r.best!!.candidate.videoId)
    }

    @Test fun videoConArtistaEnTitulo() {
        val t = MatchTarget("Bohemian Rhapsody", "Queen", "A Night at the Opera", 354)
        val r = TrackMatcher.rank(t, listOf(
            c("v1", "Queen – Bohemian Rhapsody (Official Video Remastered)", listOf("Queen Official"), 359, video = true),
            c("k", "Bohemian Rhapsody (Karaoke Version)", listOf("Karaoke Hits"), 355),
        ))
        assertEquals("v1", r.best!!.candidate.videoId)
    }

    @Test fun noConfiaSiDuracionNoCuadra() {
        val t = MatchTarget("Canción Rara", "Artista Desconocido", "", 200)
        val r = TrackMatcher.rank(t, listOf(
            c("a", "Canción Rara", listOf("Otro Artista"), 410),
            c("b", "Algo Distinto", listOf("Artista Desconocido"), 199),
        ))
        assertFalse(r.confident)
    }

    @Test fun acentosYFeat() {
        val t = MatchTarget("La Bachata", "Manuel Turizo", "", 162)
        val r = TrackMatcher.rank(t, listOf(
            c("x", "LA BACHATA", listOf("Manuel Turizo"), 163, atv = true),
            c("y", "La Bachata (Letra/Lyrics)", listOf("Lyrics Channel"), 162),
        ))
        assertEquals("x", r.best!!.candidate.videoId)
        assertTrue(r.confident)
    }
}
