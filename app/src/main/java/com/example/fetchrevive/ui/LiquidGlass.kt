package com.example.fetchrevive.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.RoundedRectangle
import com.kyant.shapes.RoundedCornerStyle

internal object LiquidGlassSpec {
    const val SurfaceAlpha: Float = 0.12f
    const val BlurRadiusDp: Float = 8f
    const val LensHeightDp: Float = 24f
    const val LensAmountDp: Float = 24f
    const val HighlightAlpha: Float = 0.32f
    const val ShadowRadiusDp: Float = 12f
    const val ShadowAlpha: Float = 0.10f
}

private val GlassLightContainer = Color(0xFFFAFAFA)
private val GlassDarkContainer = Color(0xFF121212)

private fun glassContainerColor(dark: Boolean, alpha: Float): Color =
    (if (dark) GlassDarkContainer else GlassLightContainer).copy(alpha = alpha)

/**
 * Project-level extraction of the Catalog glass container pattern.
 * All surfaces use the same vibrancy / blur / lens / highlight stack.
 */
internal fun Modifier.liquidGlassSurface(
    backdrop: Backdrop,
    dark: Boolean,
    shape: Shape,
    lowPower: Boolean = false,
    showLens: Boolean = true,
    collapsed: Boolean = false,
    effectsEnabled: Boolean = true,
    cornerHighlight: Boolean = true,
    tintAlpha: Float = 0.40f,
    tintColor: Color? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null
): Modifier = composed {
    val density = LocalDensity.current
    val surface = tintColor ?: glassContainerColor(dark, tintAlpha)
    if (!effectsEnabled) {
        // 明确关闭效果的组件（如需要纯色的兜底）走纯色。
        background(surface)
    } else if (lowPower) {
        // 低电量：保留轻量模糊让背景不被看穿，去掉 lens / vibrancy / chromatic 等高开销效果。
        drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                blur(with(density) { (LiquidGlassSpec.BlurRadiusDp * 0.75f).dp.toPx() })
            },
            onDrawSurface = { drawRect(surface) }
        )
    } else {
        drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(with(density) { LiquidGlassSpec.BlurRadiusDp.dp.toPx() })
                if (Build.VERSION.SDK_INT >= 33 && showLens && !collapsed) {
                    lens(
                        refractionHeight = with(density) { LiquidGlassSpec.LensHeightDp.dp.toPx() },
                        refractionAmount = with(density) { LiquidGlassSpec.LensAmountDp.dp.toPx() },
                        chromaticAberration = true,
                        depthEffect = true
                    )
                }
            },
            highlight = {
                Highlight.Default.copy(alpha = if (cornerHighlight) LiquidGlassSpec.HighlightAlpha else 0f)
            },
            shadow = {
                Shadow(
                    radius = LiquidGlassSpec.ShadowRadiusDp.dp,
                    color = Color.Black.copy(alpha = LiquidGlassSpec.ShadowAlpha)
                )
            },
            layerBlock = layerBlock,
            onDrawSurface = { drawRect(surface) }
        )
    }
}

/**
 * Catalog-style glass container used by panels, groups, cards and fields.
 */
@Composable
internal fun LiquidGlassContainer(
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedRectangle(28.dp, RoundedCornerStyle.Continuous),
    lowPower: Boolean = false,
    showLens: Boolean = true,
    collapsed: Boolean = false,
    effectsEnabled: Boolean = true,
    cornerHighlight: Boolean = true,
    tintAlpha: Float = 0.40f,
    tintColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .clip(shape)
            .liquidGlassSurface(
                backdrop = backdrop,
                dark = dark,
                shape = shape,
                lowPower = lowPower,
                showLens = showLens,
                collapsed = collapsed,
                effectsEnabled = effectsEnabled,
                cornerHighlight = cornerHighlight,
                tintAlpha = tintAlpha,
                tintColor = tintColor
            ),
        content = content
    )
}

@Composable
private fun Modifier.progressiveBlurBand(
    backdrop: Backdrop
): Modifier = composed {
    drawBackdrop(
        backdrop = backdrop,
        shape = { RoundedRectangle(0.dp, RoundedCornerStyle.Continuous) },
        effects = {
            blur(12f.dp.toPx())
        },
        highlight = { Highlight.Default.copy(alpha = 0f) },
        shadow = { Shadow(radius = 0.dp, color = Color.Transparent) },
        onDrawSurface = {}
    )
}

@Composable
private fun BoxScope.ProgressiveBlurEdge(
    backdrop: Backdrop,
    fromTop: Boolean,
    totalHeight: Dp,
    intensity: Float = 1f
) {
    val bands = 3
    val bandHeight = totalHeight / bands
    repeat(bands) { index ->
        val strength = when {
            fromTop -> 1f - index / bands.toFloat()
            else -> (index + 1f) / bands.toFloat()
        }
        Box(
            Modifier
                .align(if (fromTop) Alignment.TopCenter else Alignment.BottomCenter)
                .then(
                    if (fromTop) Modifier.padding(top = bandHeight * index)
                    else Modifier.padding(bottom = bandHeight * (bands - 1 - index))
                )
                .fillMaxWidth()
                .height(bandHeight + 0.5.dp)
                .graphicsLayer { alpha = strength * 0.28f * intensity }
                .progressiveBlurBand(backdrop)
        )
    }
}

@Composable
internal fun BoxScope.LiquidProgressiveBlurEdges(
    backdrop: Backdrop,
    lowPower: Boolean,
    topHeight: Dp = 40.dp,
    bottomHeight: Dp = 32.dp,
    intensity: Float = 1f
) {
    if (lowPower || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    ProgressiveBlurEdge(backdrop = backdrop, fromTop = true, totalHeight = topHeight, intensity = intensity)
    ProgressiveBlurEdge(backdrop = backdrop, fromTop = false, totalHeight = bottomHeight, intensity = intensity)
}

/**
 * Full-width clickable row built on the official LiquidButton.
 * Use for independent action rows and selected states.
 */
@Composable
internal fun LiquidActionRow(
    backdrop: Backdrop,
    dark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    height: Dp = 48.dp,
    content: @Composable RowScope.() -> Unit
) {
    LiquidButton(
        onClick = onClick,
        backdrop = backdrop,
        modifier = modifier.fillMaxWidth(),
        height = height,
        horizontalPadding = 12.dp,
        surfaceColor = when {
            selected -> Color(0xFF0066CC).copy(alpha = 0.72f)
            dark -> Color.Black.copy(alpha = 0.52f)
            else -> Color.White.copy(alpha = 0.66f)
        },
        content = content
    )
}

/**
 * Project-level extraction of ProgressiveBlurContent.
 * The pinned Backdrop 1.0.6 artifact has no runtimeShaderEffect API, so the
 * catalog alpha-mask shader is reproduced with an equivalent vertical gradient mask.
 */
