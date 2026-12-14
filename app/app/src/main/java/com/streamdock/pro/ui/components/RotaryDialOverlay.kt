package com.streamdock.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class RotaryDialMode(val label: String, val emoji: String) {
    MASTER("Volumen PC", "🔊"),
    MIC("Micrófono", "🎙️"),
    SCRUB("Timeline", "🎞️"),
    ZOOM("Zoom", "🔍"),
}

@Composable
fun RotaryDialOverlay(
    initialMode: RotaryDialMode = RotaryDialMode.MASTER,
    initialVolumePercent: Int = 50,
    onSetMasterVolume: (Int) -> Unit,
    onSetMicVolume: (Int) -> Unit,
    onSendHotkey: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var dialValue by remember(initialVolumePercent) { mutableIntStateOf(initialVolumePercent.coerceIn(0, 100)) }
    var lastAngle by remember { mutableFloatStateOf(Float.NaN) }
    val haptics = LocalHapticFeedback.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = Color(0xFF111827),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("🎛️ Dial Rotatorio Virtual", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    text = "${mode.emoji} ${mode.label} — gira en círculo para ajustar con precisión",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.5.sp,
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(210.dp)
                        .pointerInput(mode) {
                            detectDragGestures(
                                onDragEnd = { lastAngle = Float.NaN },
                                onDragCancel = { lastAngle = Float.NaN },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val angle = (atan2(change.position.y - cy, change.position.x - cx) * 180f / PI.toFloat())
                                    if (lastAngle.isNaN()) {
                                        lastAngle = angle
                                        return@detectDragGestures
                                    }
                                    var delta = angle - lastAngle
                                    if (delta > 180f) delta -= 360f
                                    if (delta < -180f) delta += 360f
                                    if (abs(delta) < 7f) return@detectDragGestures
                                    lastAngle = angle
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                                    val step = if (delta > 0f) 2 else -2
                                    when (mode) {
                                        RotaryDialMode.MASTER -> {
                                            dialValue = (dialValue + step).coerceIn(0, 100)
                                            onSetMasterVolume(dialValue)
                                        }
                                        RotaryDialMode.MIC -> {
                                            dialValue = (dialValue + step).coerceIn(0, 100)
                                            onSetMicVolume(dialValue)
                                        }
                                        RotaryDialMode.SCRUB -> {
                                            onSendHotkey(if (delta > 0f) "RIGHT" else "LEFT")
                                        }
                                        RotaryDialMode.ZOOM -> {
                                            onSendHotkey(if (delta > 0f) "CTRL+PLUS" else "CTRL+MINUS")
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    Canvas(modifier = Modifier.size(200.dp)) {
                        val stroke = 14.dp.toPx()
                        val pad = stroke / 2f + 6.dp.toPx()
                        val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                        drawArc(
                            color = Color(0xFF1F2937),
                            startAngle = 135f,
                            sweepAngle = 270f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        val sweep = (dialValue / 100f) * 270f
                        drawArc(
                            color = Color(0xFF38BDF8),
                            startAngle = 135f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        val knobAngleRad = (135f + sweep) * (PI / 180.0)
                        val radius = arcSize.width / 2f
                        val kx = size.width / 2f + (radius * cos(knobAngleRad)).toFloat()
                        val ky = size.height / 2f + (radius * sin(knobAngleRad)).toFloat()
                        drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(kx, ky))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when (mode) {
                                RotaryDialMode.SCRUB -> "⇆"
                                RotaryDialMode.ZOOM -> "±"
                                else -> "$dialValue%"
                            },
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(mode.label, color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                }

                // Mode selector chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RotaryDialMode.entries.forEach { m ->
                        val active = m == mode
                        Surface(
                            color = if (active) Color(0xFF2563EB) else Color(0xFF1F2937),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { mode = m },
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(m.emoji, fontSize = 15.sp)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = m.label.split(" ").first(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDismiss() },
                ) {
                    Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text("Cerrar Dial", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
