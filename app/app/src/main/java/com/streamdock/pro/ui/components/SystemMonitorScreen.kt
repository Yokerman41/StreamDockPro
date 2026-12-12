package com.streamdock.pro.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.network.dto.DiskMetric
import com.streamdock.pro.network.dto.SystemMetricsState
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.LocalStreamDockColors
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private const val MONITOR_POLL_INTERVAL_MS = 1_500L

private val BgCanvas: Color
    @Composable get() = LocalStreamDockColors.current.deckWellBg
private val CardBase: Color
    @Composable get() = LocalStreamDockColors.current.cardBg
private val TextPrimary: Color
    @Composable get() = LocalStreamDockColors.current.textPrimary
private val TextMuted: Color
    @Composable get() = LocalStreamDockColors.current.textSecondary
private val TextSubtle: Color
    @Composable get() = LocalStreamDockColors.current.textTertiary

internal enum class HardwareBrand(val badge: String, val accent: Color) {
    NVIDIA("NVIDIA", Color(0xFF76B900)),
    AMD("AMD", Color(0xFFED1C24)),
    INTEL("INTEL", Color(0xFF00A6FF)),
    GENERIC("PC", Color(0xFF38BDF8)),
}

internal fun detectHardwareBrand(rawName: String?): HardwareBrand {
    val name = rawName?.lowercase(Locale.ROOT).orEmpty()
    return when {
        "nvidia" in name || "geforce" in name || "rtx" in name || "gtx" in name || "quadro" in name -> HardwareBrand.NVIDIA
        "amd" in name || "ryzen" in name || "radeon" in name || "threadripper" in name || "epyc" in name || "athlon" in name -> HardwareBrand.AMD
        "intel" in name || "core" in name || "xeon" in name || "pentium" in name || "celeron" in name || "arc " in name || "iris" in name -> HardwareBrand.INTEL
        else -> HardwareBrand.GENERIC
    }
}

private fun shortenHardwareName(rawName: String?, brand: HardwareBrand): String {
    val clean = rawName?.trim().orEmpty()
    if (clean.isEmpty()) return brand.badge
    return clean
        .replace(Regex("""(?i)\bNVIDIA\s+GeForce\s+"""), "")
        .replace(Regex("""(?i)\bNVIDIA\s+"""), "")
        .replace(Regex("""(?i)\bAMD\s+"""), "")
        .replace(Regex("""(?i)\bIntel\(R\)\s+Core\(TM\)\s+"""), "Core ")
        .replace(Regex("""(?i)\bIntel\(R\)\s+"""), "")
        .replace(Regex("""(?i)\b\d+-Core\s+Processor\b"""), "")
        .replace(Regex("""(?i)\bProcessor\b"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .ifEmpty { clean }
}

@Composable
fun SystemMonitorScreen(
    connectionState: WebSocketClient.ConnectionState,
    metrics: SystemMetricsState?,
    history: List<SystemMetricsState>,
    onFetchMetrics: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED
    var isLivePolling by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(isConnected, isLivePolling) {
        if (!isConnected) return@LaunchedEffect
        onFetchMetrics()
        while (isLivePolling) {
            delay(MONITOR_POLL_INTERVAL_MS)
            onFetchMetrics()
        }
    }

    if (!isConnected) {
        MonitorOfflinePlaceholder()
        return
    }

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BgCanvas),
    ) {
        val isWide = maxWidth >= 560.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isWide) 14.dp else 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MinimalMonitorHeader(
                metrics = metrics,
                isLive = isLivePolling,
                onToggleLive = { isLivePolling = !isLivePolling },
                onRefresh = onFetchMetrics,
            )

            if (metrics == null) {
                BrandGlowCard(accent = Color(0xFF38BDF8), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = s.monReadingSensors,
                        color = TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                return@Column
            }

            // Fila 1: CPU + GPU compactas lado a lado con color de marca (AMD rojo / Intel azul / NVIDIA verde)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BrandCpuCard(
                    metrics = metrics,
                    history = history,
                    modifier = Modifier.weight(1f),
                )
                BrandGpuCard(
                    metrics = metrics,
                    history = history,
                    modifier = Modifier.weight(1f),
                )
            }

            // Fila 2: en horizontal caben RAM + Red + Discos juntos; en vertical RAM + Red y Discos debajo
            if (isWide && metrics.disks.isNotEmpty() && metrics.disks.size <= 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactRamCard(metrics = metrics, modifier = Modifier.weight(1f))
                    CompactNetworkCard(metrics = metrics, history = history, modifier = Modifier.weight(1f))
                    CompactDisksCard(disks = metrics.disks, modifier = Modifier.weight(1f))
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactRamCard(metrics = metrics, modifier = Modifier.weight(1f))
                    CompactNetworkCard(metrics = metrics, history = history, modifier = Modifier.weight(1f))
                }
                if (metrics.disks.isNotEmpty()) {
                    CompactDisksCard(disks = metrics.disks, modifier = Modifier.fillMaxWidth())
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun MinimalMonitorHeader(
    metrics: SystemMetricsState?,
    isLive: Boolean,
    onToggleLive: () -> Unit,
    onRefresh: () -> Unit,
) {
    val s = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleLive)
                .padding(vertical = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isLive) Color(0xFF00E676) else Color(0xFFF59E0B)),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isLive) s.monLive.uppercase() else s.monPaused,
                color = if (isLive) Color(0xFF00E676) else Color(0xFFF59E0B),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp,
            )
            if (metrics != null) {
                Text(
                    text = "  •  ${formatUptime(metrics.uptimeSeconds)}  •  ${metrics.processCount} ${s.monProcesses}",
                    color = TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(CardBase)
                    .clickable(onClick = onToggleLive),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isLive) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isLive) s.monPause else s.monLive,
                    tint = TextMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(CardBase)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = s.refresh,
                    tint = TextMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun BrandCpuCard(
    metrics: SystemMetricsState,
    history: List<SystemMetricsState>,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val brand = detectHardwareBrand(metrics.cpuName)
    val accent = brand.accent
    val shortModel = shortenHardwareName(metrics.cpuName, brand)
    val cpuSeries = history.map { it.cpuUsagePercent.coerceIn(0f, 100f) }

    BrandGlowCard(accent = accent, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandTag(label = brand.badge, accent = accent)
            Text(
                text = "CPU",
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = shortModel,
            color = TextPrimary.copy(alpha = 0.85f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "${metrics.cpuUsagePercent.roundToInt()}%",
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            metrics.cpuTempC?.let { temp ->
                Text(
                    text = "${temp.roundToInt()}°C",
                    color = thermalOrBrandColor(temp, accent),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        MinimalSparkline(
            values = cpuSeries,
            maxValue = 100f,
            lineColor = accent,
            height = 26.dp,
        )

        Spacer(modifier = Modifier.height(6.dp))

        val freqText = if (metrics.cpuFreqMhz > 0) {
            String.format(Locale.US, "%.1fGHz", metrics.cpuFreqMhz / 1000.0)
        } else {
            null
        }
        val meta = buildList {
            add("${metrics.cpuCores} ${s.monThreads}")
            if (freqText != null) add(freqText)
        }.joinToString(" • ")

        Text(
            text = meta,
            color = TextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BrandGpuCard(
    metrics: SystemMetricsState,
    history: List<SystemMetricsState>,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val brand = detectHardwareBrand(metrics.gpuName)
    val accent = brand.accent
    val shortModel = shortenHardwareName(metrics.gpuName, brand)
    val gpuUsage = metrics.gpuUsagePercent
    val gpuSeries = history.mapNotNull { it.gpuUsagePercent?.coerceIn(0f, 100f) }

    BrandGlowCard(accent = accent, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandTag(label = brand.badge, accent = accent)
            Text(
                text = "GPU",
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = if (metrics.gpuAvailable) shortModel else s.monGpuNotDetected,
            color = TextPrimary.copy(alpha = 0.85f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = gpuUsage?.let { "${it.roundToInt()}%" }
                    ?: if (metrics.gpuAvailable) s.monActive else "—",
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            metrics.gpuTempC?.let { temp ->
                Text(
                    text = "${temp.roundToInt()}°C",
                    color = thermalOrBrandColor(temp, accent),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (gpuSeries.size >= 2) {
            MinimalSparkline(
                values = gpuSeries,
                maxValue = 100f,
                lineColor = accent,
                height = 26.dp,
            )
        } else {
            val vramUsed = metrics.gpuVramUsedMb
            val vramTotal = metrics.gpuVramTotalMb
            if (vramUsed != null && vramTotal != null && vramTotal > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MinimalProgressBar(
                        percent = ((vramUsed.toFloat() / vramTotal.toFloat()) * 100f).coerceIn(0f, 100f),
                        color = accent,
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(26.dp))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val vramUsed = metrics.gpuVramUsedMb
        val vramTotal = metrics.gpuVramTotalMb
        val meta = buildList {
            if (vramUsed != null && vramTotal != null && vramTotal > 0) {
                add(String.format(Locale.US, "%.1f/%.0fG", vramUsed / 1024.0, vramTotal / 1024.0))
            }
            metrics.gpuPowerWatts?.let { add(String.format(Locale.US, "%.0fW", it)) }
            metrics.gpuFanPercent?.let { add("${it}%") }
        }.joinToString(" • ").ifEmpty { s.monNoNvml }

        Text(
            text = meta,
            color = TextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactRamCard(
    metrics: SystemMetricsState,
    modifier: Modifier = Modifier,
) {
    val accent = Color(0xFFA855F7)
    val usedGb = metrics.ramUsedMb / 1024.0
    val totalGb = metrics.ramTotalMb / 1024.0

    BrandGlowCard(accent = accent, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandTag(label = "RAM", accent = accent)
            Text(
                text = String.format(Locale.US, "%.1f/%.0fG", usedGb, totalGb),
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${metrics.ramUsagePercent.roundToInt()}%",
            color = TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        MinimalProgressBar(
            percent = metrics.ramUsagePercent,
            color = accent,
        )
    }
}

@Composable
private fun CompactNetworkCard(
    metrics: SystemMetricsState,
    history: List<SystemMetricsState>,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val accent = Color(0xFF06B6D4)
    val dlSeries = history.map { it.netDownloadKbps.toFloat().coerceAtLeast(0f) }
    val peak = (dlSeries.maxOrNull() ?: 0f).coerceAtLeast(64f)

    BrandGlowCard(accent = accent, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandTag(label = s.monNetTitle.take(4).uppercase(), accent = accent)
            Text(
                text = "↓ ${formatSpeed(metrics.netDownloadKbps)}",
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = "↑ ${formatSpeed(metrics.netUploadKbps)}",
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        MinimalSparkline(
            values = dlSeries,
            maxValue = peak,
            lineColor = accent,
            height = 20.dp,
        )
    }
}

@Composable
private fun CompactDisksCard(
    disks: List<DiskMetric>,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val accent = Color(0xFF38BDF8)

    BrandGlowCard(accent = accent, modifier = modifier) {
        BrandTag(label = s.monDisksTitle, accent = accent)
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            disks.forEach { disk ->
                val diskColor = if (disk.usagePercent >= 88f) Color(0xFFFF453A) else accent
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = disk.mount,
                            color = TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.0f/%.0fG • %.0f%%",
                                disk.usedGb,
                                disk.totalGb,
                                disk.usagePercent,
                            ),
                            color = TextMuted,
                            fontSize = 10.sp,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    MinimalProgressBar(
                        percent = disk.usagePercent,
                        color = diskColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandGlowCard(
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        color = CardBase,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f)),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.16f),
                            accent.copy(alpha = 0.04f),
                            Color.Transparent,
                        ),
                    ),
                )
                .padding(horizontal = 11.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun BrandTag(
    label: String,
    accent: Color,
) {
    Surface(
        color = accent.copy(alpha = 0.18f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.55f)),
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MinimalProgressBar(
    percent: Float,
    color: Color,
) {
    val animated by animateFloatAsState(
        targetValue = (percent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 400),
        label = "brand_bar",
    )
    val isDark = LocalStreamDockColors.current.isDark
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated.coerceAtLeast(0.02f))
                .height(4.dp)
                .clip(CircleShape)
                .background(
                    Brush.horizontalGradient(
                        listOf(color.copy(alpha = 0.65f), color),
                    ),
                ),
        )
    }
}

@Composable
private fun MinimalSparkline(
    values: List<Float>,
    maxValue: Float,
    lineColor: Color,
    height: Dp,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        if (values.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val safeMax = maxValue.coerceAtLeast(1f)
        val stepX = w / (values.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        values.forEachIndexed { idx, raw ->
            val x = idx * stepX
            val normalized = (raw / safeMax).coerceIn(0f, 1f)
            val y = h - (normalized * (h - 5f)) - 2.5f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun MonitorOfflinePlaceholder() {
    val s = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgCanvas)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = TextSubtle,
                modifier = Modifier.size(34.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = s.monOfflineTitle,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = s.monOfflineSubtitle,
                color = TextMuted,
                fontSize = 11.5.sp,
            )
        }
    }
}

private fun thermalOrBrandColor(tempC: Float, brandColor: Color): Color = when {
    tempC >= 84f -> Color(0xFFFF3B30)
    tempC >= 74f -> Color(0xFFF59E0B)
    else -> brandColor
}

private fun formatUptime(seconds: Long): String {
    val days = seconds / 86_400
    val hours = (seconds % 86_400) / 3_600
    val mins = (seconds % 3_600) / 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${mins}m"
        else -> "${mins}m"
    }
}

private fun formatSpeed(kbps: Double): String = when {
    kbps >= 1024.0 -> String.format(Locale.US, "%.1f MB/s", kbps / 1024.0)
    else -> String.format(Locale.US, "%.0f KB/s", kbps.coerceAtLeast(0.0))
}
