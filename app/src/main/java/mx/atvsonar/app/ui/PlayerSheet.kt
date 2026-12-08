package mx.atvsonar.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Posición del reproductor completo: 0 = abierto, 1 = cerrado (fuera de la pantalla, abajo).
 * Sigue al dedo al deslizar el mini reproductor hacia arriba o el reproductor hacia abajo.
 */
@Stable
class PlayerSheet(private val scope: CoroutineScope, private val app: AppState) {
    val pos = Animatable(1f)
    var heightPx = 1f
    private var dragging = false

    val visible get() = pos.value < 0.999f || dragging

    fun dragBy(dyPx: Float) {
        dragging = true
        scope.launch { pos.snapTo((pos.value + dyPx / heightPx).coerceIn(0f, 1f)) }
    }

    /** Al soltar: decide por velocidad (px/s) o por la distancia recorrida. */
    fun settle(velocityY: Float) {
        dragging = false
        val open = when {
            velocityY < -900f -> true
            velocityY > 900f -> false
            else -> pos.value < 0.5f
        }
        app.playerOpen = open
        animateTo(open)
    }

    fun animateTo(open: Boolean) {
        scope.launch { pos.animateTo(if (open) 0f else 1f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) }
    }

    /** Para el reproductor (que tiene scroll): deslizar hacia abajo estando arriba del todo lo va cerrando. */
    val nested = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // si ya se movió hacia abajo y el dedo sube, primero regresa el panel
            if (source == NestedScrollSource.UserInput && available.y < 0 && pos.value > 0f) {
                val before = pos.value
                dragBy(available.y)
                return Offset(0f, if (before > 0f) available.y else 0f)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y > 0) { dragBy(available.y); return Offset(0f, available.y) }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (dragging || pos.value > 0f) { settle(available.y); return available }
            return Velocity.Zero
        }
    }
}

val LocalSheet = compositionLocalOf<PlayerSheet?> { null }
