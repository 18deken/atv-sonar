package mx.atvsonar.app.online

import mx.atvsonar.app.data.Matcher
import mx.atvsonar.app.data.YtCandidate
import kotlin.math.abs

/** Lo que se busca: viene de Deezer (o de cualquier ficha con título, artista y duración). */
data class MatchTarget(val title: String, val artist: String, val album: String = "", val durationSec: Int = 0)

data class Scored(val candidate: YtCandidate, val score: Double, val durationDiff: Int?)

data class MatchResult(val best: Scored?, val ranked: List<Scored>) {
    /** Suficientemente seguro para reproducir/descargar sin preguntar. */
    val confident: Boolean
        get() {
            val b = best ?: return false
            val durOk = b.durationDiff == null || b.durationDiff <= 12
            val clear = ranked.getOrNull(1)?.let { b.score - it.score >= 0.04 || it.candidate.videoId == b.candidate.videoId } ?: true
            return durOk && (b.score >= 0.80 || (b.score >= 0.70 && clear))
        }
}

/**
 * Elige el mejor resultado en línea para una canción identificada en Deezer.
 * Puntúa título, artista y duración, y castiga versiones que no se pidieron (en vivo, cover, remix…).
 */
object TrackMatcher {
    private val VARIANTS = listOf(
        "live", "en vivo", "en directo", "ao vivo", "cover", "karaoke", "instrumental", "remix", "rmx",
        "sped up", "speed up", "slowed", "reverb", "nightcore", "8d", "acoustic", "acustico", "acústico",
        "version", "versión", "edit", "mix", "bootleg", "tribute", "tributo", "piano", "lyrics", "letra",
        "1 hour", "1 hora", "loop", "extended", "unplugged", "demo", "reaction", "reacción",
    )

    private fun words(s: String) = " " + Matcher.norm(s) + " "

    /** Palabras de variante que aparecen en el candidato pero no en lo que se buscó. */
    fun unwantedVariants(target: String, candidate: String): List<String> {
        val t = " " + target.lowercase() + " "
        val c = " " + candidate.lowercase() + " "
        return VARIANTS.filter { v -> c.contains(Regex("(?<![\\p{L}\\d])${Regex.escape(v)}(?![\\p{L}\\d])")) && !t.contains(Regex("(?<![\\p{L}\\d])${Regex.escape(v)}(?![\\p{L}\\d])")) }
    }

    fun score(target: MatchTarget, c: YtCandidate): Scored {
        // título: el candidato puede traer al artista pegado («Artista - Canción»)
        val title = maxOf(
            Matcher.sim(target.title, c.title),
            Matcher.sim("${target.artist} ${target.title}", c.title) * 0.95,
        )
        val artist = when {
            target.artist.isBlank() -> 0.6
            c.artists.isEmpty() -> if (words(c.title).contains(words(target.artist).trim())) 0.85 else 0.35
            else -> maxOf(
                c.artists.maxOf { Matcher.sim(target.artist, it) },
                Matcher.sim(target.artist, c.artist),
                // Deezer da el artista principal; el candidato puede listar varios
                if (c.artists.any { words(target.artist).contains(words(it).trim()) || words(it).contains(words(target.artist).trim()) }) 0.9 else 0.0,
            )
        }
        val diff = if (target.durationSec > 0 && c.durationSec > 0) abs(target.durationSec - c.durationSec) else null
        val dur = when {
            diff == null -> 0.55
            diff <= 2 -> 1.0
            diff <= 5 -> 0.9
            diff <= 10 -> 0.7
            diff <= 20 -> 0.4
            diff <= 45 -> 0.15
            else -> 0.0
        }
        var s = title * 0.42 + artist * 0.30 + dur * 0.28
        if (c.officialAudio) s += 0.06                     // pista oficial de audio: sin intros de video
        else if (c.isVideo) s -= 0.03
        if (target.album.isNotBlank() && c.album.isNotBlank() && Matcher.sim(target.album, c.album) > 0.8) s += 0.03
        s -= 0.12 * unwantedVariants("${target.title} ${target.album}", "${c.title} ${c.album}").size.coerceAtMost(3)
        return Scored(c, s.coerceIn(0.0, 1.0), diff)
    }

    fun rank(target: MatchTarget, candidates: List<YtCandidate>): MatchResult {
        val ranked = candidates.distinctBy { it.videoId }.map { score(target, it) }.sortedByDescending { it.score }
        return MatchResult(ranked.firstOrNull(), ranked)
    }

    /**
     * Busca en línea: primero solo canciones; si no hay nada claro, también videos.
     * Devuelve la clasificación completa para poder ofrecer alternativas.
     */
    suspend fun find(target: MatchTarget): MatchResult {
        val q = listOf(target.artist, target.title).filter { it.isNotBlank() }.joinToString(" ")
        val songs = runCatching { mx.atvsonar.app.data.Innertube.searchCandidates(q, videos = false) }.getOrElse { emptyList() }
        val first = rank(target, songs)
        if (first.confident) return first
        val videos = runCatching { mx.atvsonar.app.data.Innertube.searchCandidates(q, videos = true) }.getOrElse { emptyList() }
        val all = rank(target, songs + videos)
        if (all.ranked.isEmpty() && songs.isEmpty()) {
            // Si las dos búsquedas fallaron, que se vea el error real
            mx.atvsonar.app.data.Innertube.searchCandidates(q, videos = false)
        }
        return all
    }
}
