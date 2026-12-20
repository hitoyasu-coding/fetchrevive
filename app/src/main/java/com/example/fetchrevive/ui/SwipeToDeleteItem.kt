package com.example.fetchrevive.ui

import android.view.ViewConfiguration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import kotlinx.coroutines.launch
import kotlin.math.abs

private val SwipeDeleteShape = RoundedRectangle(24.dp, RoundedCornerStyle.Continuous)
private val SwipeDeleteTint = Color(0xFFE24B3B).copy(alpha = 0.52f)

/**
 * 微信风格的左滑删除容器。
 *
 * - 左滑露出右侧删除区域；
 * - 松手按半程阈值吸附；
 * - 点击删除后整行向左滑出，再回调 [onDelete] 移除数据；
 * - 调用方必须按稳定 id 设置 key，避免删除后列表状态复用导致红色背景残留。
 */
@Composable
internal fun SwipeToDeleteItem(
    modifier: Modifier = Modifier,
    backdrop: Backdrop,
    lowPower: Boolean = false,
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()
    val touchSlopPx = remember(context) {
        ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    }

    val offset = remember { Animatable(0f) }
    val offsetX by offset.asState()
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    var deleting by remember { mutableStateOf(false) }

    val revealDistancePx = remember(rowWidthPx, density) {
        minOf(rowWidthPx, with(density) { 96.dp.toPx() }).coerceAtLeast(1f)
    }
    val revealProgress = (-offsetX / revealDistancePx).coerceIn(0f, 1f)

    val closeInteractionSource = remember { MutableInteractionSource() }
    val deleteInteractionSource = remember { MutableInteractionSource() }

    fun close(animated: Boolean = true) {
        if (animated) {
            scope.launch {
                offset.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
            }
        } else {
            scope.launch { offset.snapTo(0f) }
        }
    }

    fun delete() {
        if (deleting) return
        deleting = true
        scope.launch {
            val exitDistance = if (rowWidthPx > 0f) {
                rowWidthPx + with(density) { 24.dp.toPx() }
            } else {
                revealDistancePx * 2f
            }
            offset.animateTo(-exitDistance, tween(220, easing = FastOutSlowInEasing))
            onDelete()
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .clip(SwipeDeleteShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    val startX = down.position.x
                    val startY = down.position.y
                    val startOffset = offset.value
                    var directionDecided = false
                    var horizontalDrag = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            if (horizontalDrag) change.consume()
                            break
                        }

                        val dx = change.position.x - startX
                        val dy = change.position.y - startY
                        if (!directionDecided &&
                            (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)
                        ) {
                            directionDecided = true
                            horizontalDrag = abs(dx) > abs(dy) && abs(dx) > touchSlopPx
                        }

                        if (horizontalDrag) {
                            change.consume()
                            val targetOffset = (startOffset + dx).coerceIn(-revealDistancePx, 0f)
                            scope.launch { offset.snapTo(targetOffset) }
                        }
                    }

                    if (horizontalDrag) {
                        val shouldReveal = offset.value < -revealDistancePx / 2f
                        val targetOffset = if (shouldReveal) -revealDistancePx else 0f
                        scope.launch {
                            offset.animateTo(targetOffset, tween(180, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }
    ) {
        // 删除层：仅在露出进度可见时绘制。回位到 0 后彻底不进入组合，
        // 避免深色模式下 alpha=0 的玻璃层残留一帧红色（drawBackdrop 在极低 alpha 下仍可能着色）。
        if (revealProgress > 0.01f || deleting) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(SwipeDeleteShape)
                    .liquidGlassSurface(
                        backdrop = backdrop,
                        dark = dark,
                        shape = SwipeDeleteShape,
                        lowPower = lowPower,
                        tintColor = SwipeDeleteTint,
                        layerBlock = { alpha = revealProgress }
                    )
                    .clickable(
                        enabled = revealProgress > 0.55f && !deleting,
                        interactionSource = deleteInteractionSource,
                        indication = null,
                        onClick = { delete() }
                    ),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = "删除",
                    kind = CouiTextKind.ItemTitle,
                    color = Color.White,
                    modifier = Modifier.padding(end = 22.dp)
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { rowWidthPx = it.width.toFloat() }
                .graphicsLayer { translationX = offsetX }
                // 内容层自带不透明底色：回位时即使有亚像素缝隙，也不会透出下方红色。
                .background(
                    if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7),
                    SwipeDeleteShape
                )
        ) {
            content()

            if (revealProgress > 0.02f && !deleting) {
                Box(
                    Modifier
                        .matchParentSize()
                        .zIndex(1f)
                        .clickable(
                            interactionSource = closeInteractionSource,
                            indication = null,
                            onClick = { close() }
                        )
                )
            }
        }
    }
}
