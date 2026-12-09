package com.poseidon.browser.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.poseidon.browser.ui.theme.OceanBlue
import com.poseidon.browser.ui.theme.Turquoise
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Bouton flottant d'Ariane : déplaçable, aimanté aux bords, taille et transparence réglables.
 * La position est exprimée en fractions (0..1) de la zone disponible et sauvegardée.
 */
@Composable
fun ArianeFloatingButton(
    xFraction: Float,
    yFraction: Float,
    sizeDp: Int,
    alpha: Float,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onMoved: (Float, Float) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val sizePx = with(density) { sizeDp.dp.toPx() }
        val margin = with(density) { 8.dp.toPx() }
        val maxX = (constraints.maxWidth - sizePx - 2 * margin).coerceAtLeast(1f)
        val maxY = (constraints.maxHeight - sizePx - 2 * margin).coerceAtLeast(1f)
        val x = remember { Animatable(xFraction * maxX) }
        val y = remember { Animatable(yFraction * maxY) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(xFraction, yFraction, maxX, maxY) {
            x.snapTo(xFraction * maxX); y.snapTo(yFraction * maxY)
        }
        Box(
            Modifier
                .offset { IntOffset((margin + x.value).roundToInt(), (margin + y.value).roundToInt()) }
                .size(sizeDp.dp)
                .alpha(alpha)
                .shadow(6.dp, CircleShape)
                .background(Brush.linearGradient(listOf(OceanBlue, Turquoise)), CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
                }
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDrag = { change, drag ->
                            change.consume()
                            scope.launch {
                                x.snapTo((x.value + drag.x).coerceIn(0f, maxX))
                                y.snapTo((y.value + drag.y).coerceIn(0f, maxY))
                            }
                        },
                        onDragEnd = {
                            // Aimantation au bord le plus proche
                            val targetX = if (x.value < maxX / 2) 0f else maxX
                            scope.launch {
                                x.animateTo(targetX, spring())
                                onMoved(x.value / maxX, y.value / maxY)
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Retour au sommaire (Ariane)", tint = Color.White,
                modifier = Modifier.size((sizeDp * 0.5f).dp))
        }
    }
}
