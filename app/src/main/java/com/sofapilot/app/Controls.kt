package com.sofapilot.app

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ---- Pressable surface: the base of every button ------------------------------------------

/**
 * A raised button that sinks when pressed: it shrinks a little, its shadow drops and its
 * gradient flips, so it looks pushed in. Vibrates on press.
 *
 * Normal buttons fire when you lift your finger (so scrolling past one never triggers it).
 * With [repeatWhileHeld] it fires straight away and keeps firing while held, for volume and arrows.
 */
@Composable
fun PressSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    top: Color = Palette.ButtonTop,
    bottom: Color = Palette.ButtonBottom,
    enabled: Boolean = true,
    repeatWhileHeld: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    flat: Boolean = false, // no raised look; just a soft glow when pressed (for buttons inside the glass slider)
    content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalHaptics.current
    var pressed by remember { mutableStateOf(false) }
    val depth by animateFloatAsState(
        if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "press",
    )
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)

    Box(
        modifier
            .graphicsLayer {
                val s = 1f - 0.07f * depth
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.4f
            }
            .then(
                if (flat) Modifier.clip(shape).background(Color.White.copy(alpha = 0.14f * depth))
                else Modifier
                    .shadow((1f + 9f * (1f - depth)).dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(lerp(top, bottom, depth), lerp(bottom, top, depth * 0.6f))))
                    .border(
                        1.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f * (1f - depth)), Color.Transparent)),
                        shape,
                    ),
            )
            .then(
                if (!enabled) Modifier
                else Modifier.pointerInput(repeatWhileHeld, onLongClick != null) {
                    if (repeatWhileHeld) {
                        detectTapGestures(onPress = {
                            pressed = true
                            haptics.click()
                            click()
                            coroutineScope {
                                val repeater = launch {
                                    delay(400)
                                    while (isActive) {
                                        click()
                                        haptics.tick()
                                        delay(140)
                                    }
                                }
                                tryAwaitRelease()
                                repeater.cancel()
                            }
                            pressed = false
                        })
                    } else {
                        detectTapGestures(
                            onPress = {
                                pressed = true
                                tryAwaitRelease()
                                pressed = false
                            },
                            onTap = {
                                haptics.click()
                                click()
                            },
                            onLongPress = if (onLongClick != null) {
                                { haptics.heavy(); longClick?.invoke() }
                            } else null,
                        )
                    }
                },
            )
            .semantics {
                role = Role.Button
                if (description != null) contentDescription = description
                onClick { click(); true }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun RoundButton(
    onClick: () -> Unit,
    icon: ImageVector,
    description: String,
    size: Dp = 56.dp,
    iconSize: Dp = 24.dp,
    tint: Color = Palette.Text,
    top: Color = Palette.ButtonTop,
    bottom: Color = Palette.ButtonBottom,
    repeatWhileHeld: Boolean = false,
    enabled: Boolean = true,
) {
    PressSurface(
        onClick = onClick,
        modifier = Modifier.size(size),
        top = top, bottom = bottom,
        repeatWhileHeld = repeatWhileHeld,
        enabled = enabled,
        description = description,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    top: Color = Palette.ButtonTop,
    bottom: Color = Palette.ButtonBottom,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    PressSurface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(50),
        top = top, bottom = bottom,
        enabled = enabled,
        onLongClick = onLongClick,
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
fun PillText(text: String, color: Color = Palette.Text) {
    Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
}

/** Pill that opens a list (TV inputs, TV apps). */
@Composable
fun PickerPill(label: String, icon: ImageVector, items: List<LgTv.Item>, modifier: Modifier, onPick: (LgTv.Item) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        PillButton(onClick = { open = true }, enabled = items.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Icon(icon, contentDescription = null, tint = Palette.TextDim, modifier = Modifier.size(20.dp))
            PillText(label)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                DropdownMenuItem(text = { Text(item.label) }, onClick = {
                    open = false
                    onPick(item)
                })
            }
        }
    }
}

// ---- D-pad ring -----------------------------------------------------------------------------

/** The pad's buttons by position; the screen decides what each one does (TV or Denon). */
enum class PadKey { Up, Down, Left, Right, Ok, TopLeft, TopRight, BottomRight, BottomLeft }

/** Where each corner button sits, in degrees clockwise from 3 o'clock. */
private val cornerAngles = mapOf(
    PadKey.TopLeft to 225f, PadKey.TopRight to 315f, PadKey.BottomRight to 45f, PadKey.BottomLeft to 135f,
)
private val arrowAngles = mapOf(
    PadKey.Right to 0f, PadKey.Down to 90f, PadKey.Left to 180f, PadKey.Up to 270f,
)

// Radii as fractions of half the pad's width.
private const val RING_OUTER = 0.98f
private const val RING_INNER = 0.70f
private const val DISC = 0.62f
private const val OK = 0.25f

/**
 * Green direction pad with OK in the middle and four labelled buttons around it.
 * Arrows repeat while held; the pressed part darkens and sinks.
 */
@Composable
fun DPadRing(onKey: (PadKey) -> Unit, cornerLabels: Map<PadKey, String>, modifier: Modifier = Modifier) {
    val haptics = LocalHaptics.current
    val send by rememberUpdatedState(onKey)
    val measurer = rememberTextMeasurer()
    var pressedKey by remember { mutableStateOf<PadKey?>(null) }
    var shownKey by remember { mutableStateOf<PadKey?>(null) } // stays set while the release animates
    val depth by animateFloatAsState(
        if (pressedKey != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "pad",
    )
    val labelStyle = TextStyle(color = Palette.TextDim, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
    val okStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)

    Canvas(
        modifier
            .semantics { contentDescription = "Direction pad" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = { pos ->
                    val key = hitTest(pos, size.width.toFloat(), size.height.toFloat()) ?: return@detectTapGestures
                    pressedKey = key
                    shownKey = key
                    if (key in arrowAngles) {
                        haptics.click()
                        send(key)
                        coroutineScope {
                            val repeater = launch {
                                delay(400)
                                while (isActive) {
                                    send(key)
                                    haptics.tick()
                                    delay(150)
                                }
                            }
                            tryAwaitRelease()
                            repeater.cancel()
                        }
                        pressedKey = null
                    } else {
                        val released = tryAwaitRelease()
                        pressedKey = null
                        if (released) {
                            haptics.click()
                            send(key)
                        }
                    }
                })
            },
    ) {
        val r = min(size.width, size.height) / 2f
        val c = center
        val active = shownKey

        // Corner buttons around the disc.
        val ringWidth = (RING_OUTER - RING_INNER) * r
        val ringMid = (RING_OUTER + RING_INNER) / 2f * r
        for ((key, angle) in cornerAngles) {
            val d = if (key == active) depth else 0f
            val width = ringWidth * (1f - 0.08f * d)
            arc(c, ringMid, angle, 76f, width, Color.Black.copy(alpha = 0.45f * (1f - d)), yOffset = 5.dp.toPx() * (1f - d))
            arc(c, ringMid, angle, 76f, width, lerp(Palette.ButtonTop, Palette.ButtonBottom, 0.3f + 0.7f * d))
            arc(c, ringMid + width / 2f - 1.dp.toPx(), angle, 70f, 1.dp.toPx(), Color.White.copy(alpha = 0.10f * (1f - d)))

            // Label along the arc, kept upright.
            val rad = Math.toRadians(angle.toDouble())
            val pos = Offset(c.x + ringMid * cos(rad).toFloat(), c.y + ringMid * sin(rad).toFloat())
            val rotation = if (angle > 180f) angle + 90f else angle - 90f
            val text = measurer.measure(cornerLabels[key] ?: "", labelStyle)
            rotate(rotation, pivot = pos) {
                drawText(text, topLeft = Offset(pos.x - text.size.width / 2f, pos.y - text.size.height / 2f))
            }
        }

        // Green disc.
        val discPressed = active != null && (active in arrowAngles || active == PadKey.Ok)
        val discDepth = if (discPressed) depth else 0f
        val discR = DISC * r
        scale(1f - 0.03f * discDepth, pivot = c) {
            drawCircle(Color.Black.copy(alpha = 0.5f), radius = discR, center = c + Offset(0f, 7.dp.toPx() * (1f - discDepth)))
            drawCircle(
                Brush.radialGradient(
                    listOf(Palette.GreenTop, Palette.Green),
                    center = c + Offset(0f, -discR * 0.5f),
                    radius = discR * 1.6f,
                ),
                radius = discR, center = c,
            )
            // Darken the pressed quarter.
            if (active != null && active in arrowAngles) {
                val a = arrowAngles.getValue(active)
                drawArc(
                    Color.Black.copy(alpha = 0.22f * depth),
                    startAngle = a - 45f, sweepAngle = 90f, useCenter = true,
                    topLeft = c - Offset(discR, discR), size = Size(discR * 2, discR * 2),
                )
            }
            // Arrows.
            val arrowR = (DISC + OK) / 2f * r + 4.dp.toPx()
            for ((_, angle) in arrowAngles) triangle(c, arrowR, angle, 7.dp.toPx())

            // OK.
            val okR = OK * r
            val okDepth = if (active == PadKey.Ok) depth else 0f
            drawCircle(lerp(Palette.Green, Palette.GreenDark, 0.25f + 0.75f * okDepth), radius = okR, center = c)
            drawCircle(Palette.GreenDark, radius = okR, center = c, style = Stroke(2.5.dp.toPx()))
            val ok = measurer.measure("OK", okStyle)
            drawText(ok, topLeft = Offset(c.x - ok.size.width / 2f, c.y - ok.size.height / 2f))
        }
    }
}

private fun hitTest(pos: Offset, w: Float, h: Float): PadKey? {
    val r = min(w, h) / 2f
    val dx = pos.x - w / 2f
    val dy = pos.y - h / 2f
    val dist = hypot(dx, dy)
    val deg = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() // -180..180, 0 = right, 90 = down
    return when {
        dist <= OK * r -> PadKey.Ok
        dist <= DISC * r + 6f -> when {
            deg >= -45f && deg < 45f -> PadKey.Right
            deg >= 45f && deg < 135f -> PadKey.Down
            deg >= -135f && deg < -45f -> PadKey.Up
            else -> PadKey.Left
        }
        dist >= RING_INNER * r - 8f && dist <= RING_OUTER * r + 8f -> when {
            deg < -90f -> PadKey.TopLeft
            deg < 0f -> PadKey.TopRight
            deg < 90f -> PadKey.BottomRight
            else -> PadKey.BottomLeft
        }
        else -> null
    }
}

private fun DrawScope.arc(c: Offset, radius: Float, centerDeg: Float, sweep: Float, width: Float, color: Color, yOffset: Float = 0f) {
    drawArc(
        color,
        startAngle = centerDeg - sweep / 2f, sweepAngle = sweep, useCenter = false,
        topLeft = Offset(c.x - radius, c.y - radius + yOffset), size = Size(radius * 2, radius * 2),
        style = Stroke(width),
    )
}

private fun DrawScope.triangle(c: Offset, radius: Float, angleDeg: Float, half: Float) {
    val rad = Math.toRadians(angleDeg.toDouble())
    val tip = Offset(c.x + (radius + half) * cos(rad).toFloat(), c.y + (radius + half) * sin(rad).toFloat())
    val base = Offset(c.x + (radius - half * 0.4f) * cos(rad).toFloat(), c.y + (radius - half * 0.4f) * sin(rad).toFloat())
    val perp = Offset(-sin(rad).toFloat(), cos(rad).toFloat()) * half
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(base.x + perp.x, base.y + perp.y)
        lineTo(base.x - perp.x, base.y - perp.y)
        close()
    }
    drawPath(path, Color.White.copy(alpha = 0.92f))
}

// ---- Glass volume slider ---------------------------------------------------------------------

/**
 * Frosted-glass slider: drag or tap anywhere on the track. Sends the level while you drag
 * (at most every 150 ms so the receiver isn't flooded) and again when you let go.
 * Ticks under your finger at each step. The speaker icons step down / up and repeat while held.
 */
@Composable
fun GlassVolumeSlider(
    volume: Double?,
    max: Float,
    onSet: (Int) -> Unit,
    onStepDown: () -> Unit,
    onStepUp: () -> Unit,
) {
    val haptics = LocalHaptics.current
    val set by rememberUpdatedState(onSet)
    val enabled = volume != null

    var drag by remember { mutableStateOf<Float?>(null) }
    var trackWidth by remember { mutableIntStateOf(1) }
    var lastSentAt by remember { mutableLongStateOf(0L) }
    var lastStep by remember { mutableIntStateOf(-1) }

    val target = (drag ?: volume?.toFloat() ?: 0f).coerceIn(0f, max)
    val shown by animateFloatAsState(
        target,
        animationSpec = if (drag != null) snap() else tween(220),
        label = "volume",
    )
    val grab by animateFloatAsState(if (drag != null) 1f else 0f, label = "grab")

    fun moveTo(x: Float) {
        val v = (x / trackWidth * max).coerceIn(0f, max)
        drag = v
        val step = v.roundToInt()
        if (step != lastStep) {
            haptics.tick()
            lastStep = step
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastSentAt > 150) {
            set(step)
            lastSentAt = now
        }
    }

    fun finish() {
        drag?.let { set(it.roundToInt()) }
        drag = null
        lastStep = -1
    }

    val shape = RoundedCornerShape(36.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f))),
            )
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.08f))),
                shape,
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PressSurface(
            onClick = onStepDown, modifier = Modifier.size(52.dp), repeatWhileHeld = true,
            enabled = enabled, flat = true, description = "Volume down",
        ) { Icon(SofaIcons.VolumeDown, null, tint = Palette.Text, modifier = Modifier.size(24.dp)) }

        Box(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .padding(horizontal = 8.dp)
                .onSizeChanged { trackWidth = it.width.coerceAtLeast(1) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(onTap = { moveTo(it.x); finish() })
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { moveTo(it.x) },
                        onHorizontalDrag = { change, _ -> moveTo(change.position.x) },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() },
                    )
                }
                .semantics { contentDescription = "Volume ${target.roundToInt()}" },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val trackH = 8.dp.toPx()
                val y = size.height / 2f
                val radius = CornerRadius(trackH / 2f)
                drawRoundRect(
                    Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(0f, y - trackH / 2f), size = Size(size.width, trackH), cornerRadius = radius,
                )
                val fx = size.width * shown / max
                if (fx > 0f) {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Palette.BlueDeep, Palette.Blue), endX = fx),
                        topLeft = Offset(0f, y - trackH / 2f), size = Size(fx, trackH), cornerRadius = radius,
                    )
                }
                // Glass thumb, a little bigger while held.
                val tw = (42 + 6 * grab).dp.toPx()
                val th = (28 + 4 * grab).dp.toPx()
                val tx = (fx - tw / 2f).coerceIn(0f, size.width - tw)
                val thumbRadius = CornerRadius(th / 2f)
                drawRoundRect(
                    Color.Black.copy(alpha = 0.35f),
                    topLeft = Offset(tx, y - th / 2f + 3.dp.toPx()), size = Size(tw, th), cornerRadius = thumbRadius,
                )
                drawRoundRect(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.16f)),
                        startY = y - th / 2f, endY = y + th / 2f,
                    ),
                    topLeft = Offset(tx, y - th / 2f), size = Size(tw, th), cornerRadius = thumbRadius,
                )
                drawRoundRect(
                    Color.White.copy(alpha = 0.6f),
                    topLeft = Offset(tx, y - th / 2f), size = Size(tw, th), cornerRadius = thumbRadius,
                    style = Stroke(1.5.dp.toPx()),
                )
            }
        }

        PressSurface(
            onClick = onStepUp, modifier = Modifier.size(52.dp), repeatWhileHeld = true,
            enabled = enabled, flat = true, description = "Volume up",
        ) { Icon(SofaIcons.VolumeUp, null, tint = Palette.Text, modifier = Modifier.size(24.dp)) }
    }
}

// ---- Small bits ----------------------------------------------------------------------------

@Composable
fun SectionLabel(text: String) {
    Text(text, color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
}

@Composable
fun StatusDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, color = Palette.TextDim, fontSize = 12.sp)
    }
}

@Composable
fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
        Text(label, color = Palette.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A labelled on/off switch: thumb slides right and the track turns green when on. */
@Composable
fun LabeledSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Palette.Green,
                checkedBorderColor = Palette.Green,
                uncheckedThumbColor = Palette.TextDim,
                uncheckedTrackColor = Palette.ButtonBottom,
                uncheckedBorderColor = Palette.TextDim,
            ),
        )
    }
}

/** Two-way "TV | Denon" switch above the direction pad. */
@Composable
fun PadTargetSwitch(denon: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = LocalHaptics.current
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Palette.ButtonBottom)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(50))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(false to "TV", true to "Denon").forEach { (isDenon, label) ->
            val selected = denon == isDenon
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (selected) Brush.verticalGradient(listOf(Palette.AccentTop, Palette.Accent))
                        else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
                    )
                    .pointerInput(isDenon) {
                        detectTapGestures(onTap = {
                            if (!selected) haptics.click()
                            onChange(isDenon)
                        })
                    }
                    .semantics { role = Role.Tab; contentDescription = "Direction pad controls $label" }
                    .padding(horizontal = 28.dp, vertical = 10.dp),
            ) {
                Text(
                    label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = if (selected) Color.White else Palette.TextDim,
                )
            }
        }
    }
}
