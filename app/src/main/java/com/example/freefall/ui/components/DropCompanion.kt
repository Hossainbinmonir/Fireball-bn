package com.example.freefall.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.freefall.core.BuddyMood
import com.example.freefall.core.ConfirmPrompt
import com.example.freefall.core.DrawAnnotation
import com.example.freefall.core.DrawKind
import com.example.freefall.core.LocalStrings
import com.example.freefall.ui.theme.FreefallColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Port of BuddyViews.swift DropShape teardrop companion with live state animations.
 */
@Composable
fun DropCompanionBadge(
    mood: BuddyMood,
    reduceMotion: Boolean,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "drop_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val ringExpand by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring"
    )

    val activeScale by animateFloatAsState(
        targetValue = when {
            reduceMotion -> 1f
            mood == BuddyMood.THINKING || mood == BuddyMood.WORKING -> pulse
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.7f),
        label = "scale"
    )

    val fillColor = when (mood) {
        BuddyMood.IDLE -> FreefallColors.Canopy
        BuddyMood.LISTENING -> FreefallColors.Sky
        BuddyMood.THINKING -> FreefallColors.CanopyHi
        BuddyMood.WORKING -> FreefallColors.Canopy
        BuddyMood.WAITING -> FreefallColors.Hold
        BuddyMood.ERROR -> FreefallColors.Cutaway
        BuddyMood.DONE -> FreefallColors.Landed
    }

    val cd = "Freefall companion state: ${mood.name.lowercase()}"

    Box(
        modifier = modifier
            .size(size)
            .scale(activeScale)
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!reduceMotion && mood == BuddyMood.LISTENING) {
                val r = this.size.minDimension * (0.48f + 0.25f * ringExpand)
                drawCircle(
                    color = FreefallColors.Sky.copy(alpha = (1f - ringExpand) * 0.45f),
                    radius = r,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            if (!reduceMotion && mood == BuddyMood.DONE) {
                val burstR = this.size.minDimension * 0.49f
                drawCircle(
                    color = FreefallColors.Landed.copy(alpha = 0.22f),
                    radius = burstR,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            drawDropPath(color = fillColor)
        }

        when (mood) {
            BuddyMood.WAITING -> Icon(
                imageVector = Icons.Rounded.Pause,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.4f)
            )
            BuddyMood.ERROR -> Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.4f)
            )
            BuddyMood.DONE -> Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.42f)
            )
            else -> Unit
        }
    }
}

private fun DrawScope.drawDropPath(color: Color) {
    // 28x28 normalized DropShape pointing at (3,3)
    val sx = size.width / 28f
    val sy = size.height / 28f
    val path = Path().apply {
        moveTo(3f * sx, 3f * sy)
        cubicTo(
            13f * sx, 3f * sy,
            24f * sx, 9f * sy,
            24f * sx, 16.5f * sy
        )
        cubicTo(
            24f * sx, 22.3f * sy,
            19.3f * sx, 25.5f * sy,
            14f * sx, 25.5f * sy
        )
        cubicTo(
            8.4f * sx, 25.5f * sy,
            4.5f * sx, 21.3f * sy,
            4f * sx, 15.5f * sy
        )
        cubicTo(
            3.6f * sx, 11f * sy,
            3f * sx, 6.2f * sy,
            3f * sx, 3f * sy
        )
        close()
    }
    drawPath(path = path, color = color)
    drawPath(
        path = path,
        color = Color.White.copy(alpha = 0.85f),
        style = Stroke(width = 1.6.dp.toPx())
    )
}

@Composable
fun LabelPill(
    label: String,
    mood: BuddyMood,
    modifier: Modifier = Modifier
) {
    val bg = when (mood) {
        BuddyMood.WAITING -> MaterialTheme.colorScheme.tertiaryContainer
        BuddyMood.ERROR -> MaterialTheme.colorScheme.errorContainer
        BuddyMood.DONE -> FreefallColors.Landed.copy(alpha = 0.14f)
        BuddyMood.LISTENING -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when (mood) {
        BuddyMood.WAITING -> MaterialTheme.colorScheme.onTertiaryContainer
        BuddyMood.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        BuddyMood.DONE -> FreefallColors.Landed
        BuddyMood.LISTENING -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = CircleShape
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

/**
 * Safety countdown confirmation pill for risky / close / multi-line actions.
 * Ported from BuddyViews.swift ConfirmPill.
 */
@Composable
fun ConfirmPill(
    prompt: ConfirmPrompt?,
    onCancel: () -> Unit,
    onProceedNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = prompt != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (prompt == null) return@AnimatedVisibility
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("confirm_pill")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val progress = if (prompt.countdownTotalSeconds > 0) {
                            prompt.secondsRemaining.toFloat() / prompt.countdownTotalSeconds.toFloat()
                        } else {
                            0f
                        }
                        CircularProgressIndicator(
                            progress = { progress },
                            color = FreefallColors.Hold,
                            trackColor = FreefallColors.Hold.copy(alpha = 0.2f),
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "${prompt.secondsRemaining}s",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val s = LocalStrings.current
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.confirmActionTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = prompt.reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = prompt.command.raw,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    val s = LocalStrings.current
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("confirm_cancel_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.cancelBtn)
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = onProceedNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FreefallColors.Canopy,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("confirm_now_button")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.nowBtn)
                    }
                }
            }
        }
    }
}

/**
 * Renders Guide-mode ink annotations (point, circle, arrow, highlight, box) over normalized coordinates.
 * Ported from DrawOverlay.swift.
 */
@Composable
fun InkOverlayCanvas(
    annotations: List<DrawAnnotation>,
    modifier: Modifier = Modifier
) {
    if (annotations.isEmpty()) return
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = "Freefall guide ink annotations" }
    ) {
        for (item in annotations) {
            val rect = item.targetRect
            val cx = (rect?.centerX ?: item.x) * size.width
            val cy = (rect?.centerY ?: item.y) * size.height
            val rw = ((rect?.width ?: 0.16f) * size.width).coerceAtLeast(36.dp.toPx())
            val rh = ((rect?.height ?: 0.08f) * size.height).coerceAtLeast(28.dp.toPx())

            when (item.kind) {
                DrawKind.POINT -> {
                    drawCircle(
                        color = FreefallColors.Canopy.copy(alpha = 0.25f),
                        radius = 18.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = FreefallColors.Canopy,
                        radius = 7.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }
                DrawKind.CIRCLE -> {
                    val radius = (maxOf(rw, rh) / 2f) + 8.dp.toPx()
                    drawCircle(
                        color = FreefallColors.Canopy,
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                DrawKind.HIGHLIGHT -> {
                    drawRoundRect(
                        color = FreefallColors.Sky.copy(alpha = 0.24f),
                        topLeft = Offset(cx - rw / 2f - 4.dp.toPx(), cy - rh / 2f - 4.dp.toPx()),
                        size = Size(rw + 8.dp.toPx(), rh + 8.dp.toPx()),
                        cornerRadius = CornerRadius(12.dp.toPx())
                    )
                }
                DrawKind.BOX -> {
                    drawRoundRect(
                        color = FreefallColors.Canopy,
                        topLeft = Offset(cx - rw / 2f - 4.dp.toPx(), cy - rh / 2f - 4.dp.toPx()),
                        size = Size(rw + 8.dp.toPx(), rh + 8.dp.toPx()),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
                DrawKind.ARROW -> {
                    val start = Offset((cx - 54.dp.toPx()).coerceAtLeast(8f), (cy - 44.dp.toPx()).coerceAtLeast(8f))
                    val end = Offset(cx - 6.dp.toPx(), cy - 6.dp.toPx())
                    drawLine(
                        color = FreefallColors.Canopy,
                        start = start,
                        end = end,
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
                    val headLen = 12.dp.toPx()
                    val a1 = angle - PI / 6
                    val a2 = angle + PI / 6
                    drawLine(
                        color = FreefallColors.Canopy,
                        start = end,
                        end = Offset(
                            end.x - (headLen * cos(a1)).toFloat(),
                            end.y - (headLen * sin(a1)).toFloat()
                        ),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = FreefallColors.Canopy,
                        start = end,
                        end = Offset(
                            end.x - (headLen * cos(a2)).toFloat(),
                            end.y - (headLen * sin(a2)).toFloat()
                        ),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
