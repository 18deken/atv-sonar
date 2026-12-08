package mx.atvsonar.app

import mx.atvsonar.app.data.FolderRules.isIncluded
import mx.atvsonar.app.data.FolderRules.pretty
import mx.atvsonar.app.data.splitArtists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderRulesTest {
    private val m = "/storage/emulated/0/Music"
    private val wa = "/storage/emulated/0/WhatsApp/Media/WhatsApp Audio"

    @Test fun todoElTelefono() {
        assertTrue(isIncluded("$m/Rock", true, emptyList(), emptyList()))
        assertTrue(isIncluded(wa, true, emptyList(), emptyList()))
    }

    @Test fun excluirEnTodoElTelefono() {
        val ex = listOf("/storage/emulated/0/WhatsApp")
        assertFalse(isIncluded(wa, true, emptyList(), ex))
        assertTrue(isIncluded(m, true, emptyList(), ex))
    }

    @Test fun rescatarSubcarpetaDeExcluida() {
        val ex = listOf("/storage/emulated/0/Download")
        val inc = listOf("/storage/emulated/0/Download/Discos")
        assertTrue(isIncluded("/storage/emulated/0/Download/Discos/Banda", true, inc, ex))
        assertFalse(isIncluded("/storage/emulated/0/Download/Otros", true, inc, ex))
    }

    @Test fun soloElegidas() {
        val inc = listOf(m)
        assertTrue(isIncluded("$m/Norteño", false, inc, emptyList()))
        assertFalse(isIncluded(wa, false, inc, emptyList()))
        assertFalse(isIncluded("$m/Norteño", false, emptyList(), emptyList()))
    }

    @Test fun excluirDentroDeElegida() {
        val inc = listOf(m); val ex = listOf("$m/Tonos")
        assertFalse(isIncluded("$m/Tonos/Alarmas", false, inc, ex))
        assertTrue(isIncluded("$m/Rock", false, inc, ex))
    }

    @Test fun prefijoNoEsSubcarpeta() {
        // "Music2" no está dentro de "Music"
        assertFalse(isIncluded("/storage/emulated/0/Music2", false, listOf(m), emptyList()))
    }

    @Test fun sdCard() {
        assertTrue(isIncluded("/storage/1A2B-3C4D/Musica", false, listOf("/storage/1A2B-3C4D"), emptyList()))
        assertEquals("Tarjeta SD / USB (1A2B-3C4D) › Musica", pretty("/storage/1A2B-3C4D/Musica"))
        assertEquals("Memoria interna › Music › Rock", pretty("$m/Rock"))
    }

    @Test fun artistas() {
        assertEquals(listOf("Leonardo Aguilar", "El Komander"), splitArtists("Leonardo Aguilar, El Komander"))
        assertEquals(listOf("Nivel", "Abelito Balderas"), splitArtists("Nivel feat. Abelito Balderas"))
        assertEquals(listOf("Refugio Norte"), splitArtists("Refugio Norte"))
    }
}
