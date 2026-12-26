package com.example.normpix.wallet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.example.normpix.ui.components.focusRing
import com.example.normpix.ui.components.holdFocus
import com.example.normpix.ui.components.rememberAppHaptics
import com.example.normpix.ui.theme.AppMotion
import com.example.normpix.ui.theme.AppRadius
import com.example.normpix.ui.theme.rememberReducedMotion
import com.example.normpix.wallet.motion.CardTiltState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Reusable 3D-flippable card container with optional gyroscope tilt and press-sink focus feedback.
 * Swaps smoothly between [front] (< 90 deg) and [back] (>= 90 deg, pre-rotated 180 deg so back text reads normally).
 */
@Composable
fun FlippableCard(
    modifier: Modifier = Modifier,
    aspectRatio: Float = CARD_ASPECT,
    tilt: CardTiltState? = null,
    flipped: Boolean,
    onFlipChange: (Boolean) -> Unit,
    holdToFocus: Boolean = true,
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val haptics = rememberAppHaptics()
    val rotation = remember { Animatable(if (flipped) 180f else 0f) }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(flipped, reduced) {
        val target = if (flipped) 180f else 0f
        if (reduced) {
            rotation.snapTo(target)
        } else {
            rotation.animateTo(target, tween(AppMotion.MEDIUM_MS, easing = AppMotion.standard))
        }
    }

    val angle = rotation.value
    val showingBack = angle >= 90f
    val lift = sin((angle / 180f) * PI).toFloat() * 0.04f

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .then(if (holdToFocus) Modifier.holdFocus(interactionSource, AppRadius.rLg, longPress = false) else Modifier)
            .focusRing(interactionSource, AppRadius.rLg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = if (showingBack) "Show front" else "Show back",
                onClick = {
                    haptics.selection()
                    onFlipChange(!flipped)
                },
            )
            .semantics {
                stateDescription = if (showingBack) "Showing the back" else "Showing the front"
            }
            .graphicsLayer {
                cameraDistance = 14f * density
                scaleX = 1f + lift
                scaleY = 1f + lift
                rotationX = tilt?.let { -it.pitch } ?: 0f
                rotationY = angle + (tilt?.roll ?: 0f)
            }
            .then(if (tilt != null) Modifier.drawWithContent { drawContent(); drawSheen(tilt) } else Modifier),
    ) {
        if (showingBack) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                back()
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                front()
            }
        }
    }
}
