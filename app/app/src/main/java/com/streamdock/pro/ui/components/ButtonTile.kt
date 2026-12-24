package com.streamdock.pro.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.streamdock.pro.ui.theme.AppUiStyle
import com.streamdock.pro.ui.theme.LocalAppUiStyle
import com.streamdock.pro.ui.theme.LocalStreamDockColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val LONG_PRESS_MS = 450L
private const val CONFIRM_HOLD_MS = 1200L

enum class TileFeedback {
    SUCCESS,
    ERROR,
}

@Composable
fun ButtonTile(
    position: Int,
    label: String,
    iconName: String? = null,
    iconTint: String? = null,
    backgroundColor: String? = null,
    fontSize: Int? = null,
    actionType: String? = null,
    actionValue: String? = null,
    isActive: Boolean = false,
    isMutedState: Boolean = false,
    isLiveState: Boolean = false,
    requireConfirmation: Boolean = false,
    isPushToTalk: Boolean = false,
    hasLongPressAction: Boolean = false,
    isMultiAction: Boolean = false,
    feedbackStatus: TileFeedback? = null,
    isOffline: Boolean = false,
    isEditMode: Boolean = false,
    isMovingSource: Boolean = false,
    isMoveDestinationCandidate: Boolean = false,
    tileHeight: Dp? = null,
    isDialTile: Boolean = false,
    dialMin: Int = 0,
    dialMax: Int = 100,
    dialStep: Int = 5,
    dialValue: Int = 50,
    dialUnit: String = "%",
    onDialRotate: ((delta: Int, nextValue: Int) -> Unit)? = null,
    sliderVolumePercent: Int? = null,
    onSliderVolumeChange: ((Int, Boolean) -> Unit)? = null,
    onPushToTalkChange: ((Boolean) -> Unit)? = null,
    onRequireConfirmHint: (() -> Unit)? = null,
    liveWidgetPrimary: String? = null,
    liveWidgetSecondary: String? = null,
    toggleBadgeText: String? = null,
    onDoubleClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnDoubleClick by rememberUpdatedState(onDoubleClick)
    val currentOnSliderChange by rememberUpdatedState(onSliderVolumeChange)
    val currentOnDialRotate by rememberUpdatedState(onDialRotate)
    val currentDialMin by rememberUpdatedState(dialMin)
    val currentDialMax by rememberUpdatedState(if (dialMax > dialMin) dialMax else dialMin + 100)
    val currentDialStep by rememberUpdatedState(dialStep.coerceAtLeast(1))
    val currentDialValue by rememberUpdatedState(dialValue)
    val currentOnPushToTalkChange by rememberUpdatedState(onPushToTalkChange)
    val currentOnRequireConfirmHint by rememberUpdatedState(onRequireConfirmHint)
    var confirmProgress by remember { mutableFloatStateOf(0f) }
    var isPttHeld by remember { mutableStateOf(false) }
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var pendingTapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val hasAction = !actionType.isNullOrBlank() && actionType != "NONE"
    val hasIcon = !iconName.isNullOrBlank() && iconName != "none"
    val isConfigured = label.isNotBlank() || hasAction || hasIcon || !liveWidgetPrimary.isNullOrBlank() || isDialTile
    val activeSliderPct = if (!isDialTile && onSliderVolumeChange != null) sliderVolumePercent else null
    val isVolumeSliderTile = activeSliderPct != null
    val usePushToTalk = isPushToTalk && isConfigured && !isEditMode && !isMovingSource && !isMoveDestinationCandidate && !isVolumeSliderTile && !isDialTile && onPushToTalkChange != null
    val needsHoldConfirm = requireConfirmation && !usePushToTalk && isConfigured && !isEditMode && !isMovingSource && !isMoveDestinationCandidate && !isVolumeSliderTile && !isDialTile
    val currentUsePushToTalk by rememberUpdatedState(usePushToTalk)
    val currentNeedsHoldConfirm by rememberUpdatedState(needsHoldConfirm)
    val isDimmedOffline = isOffline && isConfigured && !isEditMode && actionType != "NAVIGATE"

    val scale by animateFloatAsState(
        targetValue = when {
            isMovingSource -> 0.93f
            isPressed -> 0.92f
            else -> 1f
        },
        label = "scale",
    )

    val c = LocalStreamDockColors.current
    val uiStyle = LocalAppUiStyle.current

    // Colores neutros heredados del tema oscuro anterior se adaptan dinámicamente al tema activo
    val baseColor = remember(backgroundColor, isConfigured, c) {
        val raw = backgroundColor?.trim().orEmpty()
        val isLegacyNeutral = raw.isEmpty() ||
            raw.equals("#1E293B", ignoreCase = true) ||
            raw.equals("#13151E", ignoreCase = true) ||
            raw.equals("#242428", ignoreCase = true) ||
            raw.equals("#2A2A2E", ignoreCase = true) ||
            raw.equals("#1B1F2E", ignoreCase = true) ||
            raw.equals("#23263A", ignoreCase = true) ||
            raw.equals("#1E1E2E", ignoreCase = true) ||
            raw.equals("#252836", ignoreCase = true)
        if (!isLegacyNeutral) {
            try {
                Color(raw.toColorInt())
            } catch (_: Exception) {
                if (isConfigured) c.cardBg else c.tileEmptyBg
            }
        } else {
            if (isConfigured) c.cardBg else c.tileEmptyBg
        }
    }

    val isBrightBg = remember(baseColor, isConfigured, isVolumeSliderTile) {
        isConfigured && !isVolumeSliderTile && baseColor.luminance() > 0.52f
    }

    val contrastContentColor = if (isBrightBg) Color(0xFF1D1D1F) else Color.White

    val resolvedIconTint = remember(iconTint, contrastContentColor) {
        if (!iconTint.isNullOrBlank()) {
            try {
                Color(iconTint.toColorInt())
            } catch (_: Exception) {
                contrastContentColor
            }
        } else {
            contrastContentColor
        }
    }

    val bitmapIcon by produceState(
        initialValue = IconMapper.getCachedBitmap(iconName),
        key1 = iconName,
    ) {
        if (value == null && IconMapper.isBase64Icon(iconName)) {
            value = IconMapper.decodeBitmapAsync(iconName)
        }
    }
    val vectorIcon = remember(iconName, actionType, actionValue) {
        IconMapper.getIconForButton(iconName, actionType, actionValue)
    }

    val isCompactTile = tileHeight != null && tileHeight < 88.dp
    val cornerRadius = when (uiStyle) {
        AppUiStyle.MAC_STUDIO -> if (isCompactTile) 13.dp else 16.dp
        AppUiStyle.GRAPHITE_ZEN -> if (isCompactTile) 10.dp else 12.dp
    }
    val shape = RoundedCornerShape(cornerRadius)

    val gradient = if (isConfigured) {
        if (uiStyle == AppUiStyle.GRAPHITE_ZEN) {
            Brush.verticalGradient(listOf(baseColor, baseColor))
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    baseColor,
                    if (c.isDark) baseColor.copy(alpha = 0.86f) else baseColor,
                ),
            )
        }
    } else {
        Brush.verticalGradient(
            colors = listOf(c.tileEmptyBg, c.tileEmptyBg),
        )
    }

    val targetBorderColor = when {
        isPttHeld -> c.accentGreen
        feedbackStatus == TileFeedback.ERROR -> c.accentRed
        feedbackStatus == TileFeedback.SUCCESS -> c.accentGreen
        isMovingSource -> c.accentGreen
        isMoveDestinationCandidate -> c.accent.copy(alpha = 0.78f)
        isPressed -> c.accent
        isLiveState -> Color(0xFFFF2C55)
        isMutedState -> c.accentRed
        isActive -> c.accentGreen
        isEditMode && isConfigured -> c.accentAmber.copy(alpha = 0.85f)
        isEditMode && !isConfigured -> c.accent.copy(alpha = 0.42f)
        isConfigured -> if (uiStyle == AppUiStyle.MAC_STUDIO) c.tileRim else c.subtleBorder
        else -> c.hairline
    }

    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = tween(180),
        label = "borderColor",
    )

    val borderWidth = when {
        feedbackStatus != null || isMovingSource -> 2.5.dp
        isPressed || isActive || isLiveState || isMutedState -> 1.8.dp
        isMoveDestinationCandidate || isEditMode -> 1.5.dp
        uiStyle == AppUiStyle.GRAPHITE_ZEN -> 0.65.dp
        else -> 0.85.dp
    }

    val livePulseAlpha = if (isLiveState) {
        val infiniteTransition = rememberInfiniteTransition(label = "livePulse")
        val anim by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(650, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "liveAlpha",
        )
        anim
    } else {
        1f
    }

    val sizeModifier = if (tileHeight != null) {
        Modifier
            .fillMaxWidth()
            .height(tileHeight)
    } else {
        Modifier.aspectRatio(1f)
    }

    val dragSliderModifier = if (isDialTile && !isEditMode && !isMovingSource && !isMoveDestinationCandidate) {
        Modifier.pointerInput(position, isDialTile, isEditMode) {
            var accumPx = 0f
            var liveVal = currentDialValue
            detectVerticalDragGestures(
                onDragStart = {
                    accumPx = 0f
                    liveVal = currentDialValue
                },
                onVerticalDrag = { change, dragAmount ->
                    change.consume()
                    accumPx -= dragAmount // dragging up increases value
                    val pxPerTick = 18f
                    val ticks = (accumPx / pxPerTick).toInt()
                    if (ticks != 0) {
                        accumPx -= ticks * pxPerTick
                        val step = currentDialStep
                        val minV = currentDialMin
                        val maxV = currentDialMax
                        val nextVal = (liveVal + ticks * step).coerceIn(minV, maxV)
                        if (nextVal != liveVal) {
                            liveVal = nextVal
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnDialRotate?.invoke(ticks, nextVal)
                        }
                    }
                },
            )
        }
    } else if (isVolumeSliderTile && !isEditMode) {
        Modifier.pointerInput(position, isVolumeSliderTile, isEditMode) {
            var lastDragPct = sliderVolumePercent ?: 80
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val ratio = 1f - (offset.y / h).coerceIn(0f, 1f)
                    lastDragPct = (ratio * 100f).roundToInt().coerceIn(0, 100)
                    currentOnSliderChange?.invoke(lastDragPct, false)
                },
                onVerticalDrag = { change, _ ->
                    change.consume()
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val ratio = 1f - (change.position.y / h).coerceIn(0f, 1f)
                    val pct = (ratio * 100f).roundToInt().coerceIn(0, 100)
                    lastDragPct = pct
                    currentOnSliderChange?.invoke(pct, false)
                },
                onDragEnd = {
                    currentOnSliderChange?.invoke(lastDragPct, true)
                },
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = sizeModifier
            .scale(scale)
            .alpha(if (isDimmedOffline) 0.62f else 1f)
            .clip(shape)
            .background(
                if (isVolumeSliderTile) {
                    Brush.verticalGradient(listOf(Color(0xFF141724), Color(0xFF0E1019)))
                } else {
                    gradient
                },
            )
            .border(
                width = borderWidth,
                color = borderColor,
                shape = shape,
            )
            .then(dragSliderModifier)
            .pointerInput(position) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val press = PressInteraction.Press(down.position)
                    scope.launch { interactionSource.emit(press) }

                    if (currentUsePushToTalk) {
                        isPttHeld = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnPushToTalkChange?.invoke(true)

                        val up = waitForUpOrCancellation()
                        isPttHeld = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnPushToTalkChange?.invoke(false)

                        scope.launch {
                            interactionSource.emit(
                                if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press),
                            )
                        }
                    } else if (currentNeedsHoldConfirm) {
                        val confirmed = AtomicBoolean(false)
                        val holdJob = scope.launch {
                            val startMs = System.currentTimeMillis()
                            while (true) {
                                val elapsed = System.currentTimeMillis() - startMs
                                val progress = (elapsed.toFloat() / CONFIRM_HOLD_MS.toFloat()).coerceIn(0f, 1f)
                                confirmProgress = progress
                                if (progress >= 1f) {
                                    confirmed.set(true)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    confirmProgress = 0f
                                    currentOnClick()
                                    break
                                }
                                delay(16L)
                            }
                        }

                        val up = waitForUpOrCancellation()
                        holdJob.cancel()
                        confirmProgress = 0f

                        scope.launch {
                            interactionSource.emit(
                                if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press),
                            )
                        }

                        if (up != null && !confirmed.get()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnRequireConfirmHint?.invoke()
                        }
                    } else {
                        val longTriggered = AtomicBoolean(false)
                        val timerJob = scope.launch {
                            delay(LONG_PRESS_MS)
                            longTriggered.set(true)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnLongClick()
                        }

                        val up = waitForUpOrCancellation()
                        timerJob.cancel()

                        scope.launch {
                            interactionSource.emit(
                                if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press),
                            )
                        }

                        if (up != null && !longTriggered.get()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val dbl = currentOnDoubleClick
                            if (dbl != null && !isEditMode) {
                                val now = System.currentTimeMillis()
                                if (now - lastTapMs <= 300L) {
                                    pendingTapJob?.cancel()
                                    lastTapMs = 0L
                                    dbl()
                                } else {
                                    lastTapMs = now
                                    pendingTapJob?.cancel()
                                    pendingTapJob = scope.launch {
                                        delay(300L)
                                        lastTapMs = 0L
                                        currentOnClick()
                                    }
                                }
                            } else {
                                currentOnClick()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Vertical fill bar for Volume Slider tiles
        if (activeSliderPct != null) {
            val fillFraction = (activeSliderPct / 100f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(fillFraction)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                baseColor.copy(alpha = 0.85f),
                                baseColor.copy(alpha = 0.35f),
                            ),
                        ),
                    ),
            )
        }

        // 3D Glass Keycap top highlight bevel for configured buttons
        if (isConfigured) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(if (isCompactTile) 16.dp else 22.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isPressed) 0.25f else 0.14f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }

        // Subtle bottom readability scrim when a label is displayed on dark-text-free vibrant/icon tiles
        if (isConfigured && label.isNotEmpty() && !isBrightBg) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.42f)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.34f),
                            ),
                        ),
                    ),
            )
        }

        // Active / Muted / Live / Feedback inner glow overlay
        val overlayColor = when {
            feedbackStatus == TileFeedback.ERROR -> Color(0xFFFF453A).copy(alpha = 0.22f)
            feedbackStatus == TileFeedback.SUCCESS -> Color(0xFF00E676).copy(alpha = 0.20f)
            isPressed -> Color(0xFF38BDF8).copy(alpha = 0.14f)
            isLiveState -> Color(0xFFFF2C55).copy(alpha = 0.14f)
            isMutedState -> Color(0xFFFF453A).copy(alpha = 0.16f)
            isActive -> Color(0xFF00E676).copy(alpha = 0.14f)
            else -> null
        }
        if (overlayColor != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(overlayColor),
            )
        }

        // Live Tally badge (top-left): LIVE pill, Muted red dot, or Active emerald dot
        if (isConfigured && !isEditMode) {
            if (isLiveState) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCCFF2C55))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = livePulseAlpha)),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "LIVE",
                        color = Color.White,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
            } else if (isMutedState) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF453A))
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                )
            } else if (isActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF00E676))
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                )
            }
        }

        // Toggle ON/OFF pill badge (top-right when not in edit mode)
        if (!isEditMode && !toggleBadgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (toggleBadgeText == "ON") Color(0xCC16A34A) else Color(0xAA1F2937))
                    .padding(horizontal = 5.dp, vertical = 1.5.dp),
            ) {
                Text(
                    text = toggleBadgeText,
                    color = Color.White,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Black,
                )
            }
        }

        // Edit badge in top-right corner when in Edit Mode on a configured button
        if (isEditMode && isConfigured) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF59E0B)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    tint = Color(0xFF11111B),
                    modifier = Modifier.size(10.dp),
                )
            }
        }

        if (!isConfigured) {
            // Empty Recessed Slot: clean hardware look outside Edit Mode; show '+' only in Edit/Move mode
            if (isEditMode || isMoveDestinationCandidate) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Ranura Vacía",
                        tint = if (isMoveDestinationCandidate) Color(0xFF38BDF8) else Color(0xFF38BDF8).copy(alpha = 0.75f),
                        modifier = Modifier.size(if (isCompactTile) 18.dp else 22.dp),
                    )
                    if (isEditMode && !isCompactTile) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Añadir",
                            color = Color(0xFF38BDF8).copy(alpha = 0.8f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (isCompactTile) 4.dp else 6.dp,
                        vertical = if (isCompactTile) 4.dp else 6.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val resolvedBitmap = bitmapIcon
                if (isDialTile) {
                    val safeMax = if (dialMax > dialMin) dialMax else dialMin + 100
                    val ratio = ((dialValue - dialMin).toFloat() / (safeMax - dialMin).toFloat()).coerceIn(0f, 1f)
                    val dialAccent = if (isBrightBg) Color(0xFF0284C7) else Color(0xFF38BDF8)
                    val dialSize = if (isCompactTile) 38.dp else 48.dp
                    Box(
                        modifier = Modifier.size(dialSize),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokePx = (if (isCompactTile) 4.dp else 5.dp).toPx()
                            drawArc(
                                color = contrastContentColor.copy(alpha = 0.18f),
                                startAngle = 135f,
                                sweepAngle = 270f,
                                useCenter = false,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                            drawArc(
                                color = dialAccent,
                                startAngle = 135f,
                                sweepAngle = 270f * ratio,
                                useCenter = false,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                        Text(
                            text = "${dialValue}${dialUnit}",
                            color = contrastContentColor,
                            fontSize = if (isCompactTile) 9.sp else 11.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                        )
                    }
                    if (label.isNotEmpty()) Spacer(modifier = Modifier.height(2.dp))
                } else if (!liveWidgetPrimary.isNullOrBlank()) {
                    Text(
                        text = liveWidgetPrimary,
                        color = contrastContentColor,
                        fontSize = if (isCompactTile) 12.sp else 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!liveWidgetSecondary.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = liveWidgetSecondary,
                            color = contrastContentColor.copy(alpha = 0.8f),
                            fontSize = if (isCompactTile) 8.5.sp else 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (activeSliderPct != null) {
                    Text(
                        text = "🎚️ ${activeSliderPct}%",
                        color = Color.White,
                        fontSize = if (isCompactTile) 13.sp else 16.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                } else if (resolvedBitmap != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = resolvedBitmap,
                            contentDescription = label.ifEmpty { "App Icon" },
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize(if (label.isEmpty()) 0.86f else 0.76f)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    if (label.isNotEmpty()) Spacer(modifier = Modifier.height(if (isCompactTile) 2.dp else 3.dp))
                } else if (vectorIcon != null) {
                    val vectorSize = when {
                        isCompactTile && label.isNotEmpty() -> 22.dp
                        isCompactTile -> 30.dp
                        label.isEmpty() -> 46.dp
                        else -> 34.dp
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = vectorIcon,
                            contentDescription = label.ifEmpty { iconName },
                            tint = resolvedIconTint,
                            modifier = Modifier.size(vectorSize),
                        )
                    }
                    if (label.isNotEmpty()) Spacer(modifier = Modifier.height(if (isCompactTile) 2.dp else 3.dp))
                }

                if (label.isNotEmpty()) {
                    val defaultTextSp = if (isCompactTile) 9.5f else 11f
                    val textSize = (fontSize?.coerceIn(8, 22)?.toFloat() ?: defaultTextSp).sp
                    Text(
                        text = label,
                        color = contrastContentColor,
                        fontSize = textSize,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = (textSize.value + 1.5f).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Subtle Pro Mode / Safety corner badge (outside Edit Mode)
        val cornerBadge = when {
            isDialTile -> "DIAL"
            isPttHeld -> "🎙️ ON"
            isMultiAction -> "⚡"
            isPushToTalk -> "🎙️"
            requireConfirmation -> "🔒"
            hasLongPressAction -> "2x"
            else -> null
        }
        if (cornerBadge != null && isConfigured && !isEditMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (isPttHeld) Color(0xFF00C853) else Color.Black.copy(alpha = 0.62f),
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = cornerBadge,
                    color = Color.White,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }

        // Hold-to-Confirm 1.2s Radial Progress Overlay
        if (confirmProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(if (isCompactTile) 40.dp else 54.dp)) {
                    val strokePx = (if (isCompactTile) 4.dp else 5.dp).toPx()
                    drawCircle(
                        color = Color.White.copy(alpha = 0.22f),
                        style = Stroke(width = strokePx),
                    )
                    drawArc(
                        color = if (confirmProgress > 0.78f) Color(0xFF00E676) else Color(0xFFF59E0B),
                        startAngle = -90f,
                        sweepAngle = 360f * confirmProgress,
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = "🔒",
                    fontSize = if (isCompactTile) 12.sp else 16.sp,
                )
            }
        }
    }
}
