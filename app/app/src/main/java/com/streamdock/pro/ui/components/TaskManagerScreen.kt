package com.streamdock.pro.ui.components

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.streamdock.pro.network.dto.ProcessItem
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.LocalStreamDockColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private val TasksCanvas: Color
    @Composable get() = LocalStreamDockColors.current.deckWellBg
private val TasksCardBase: Color
    @Composable get() = LocalStreamDockColors.current.cardBg
private val TasksControlBg: Color
    @Composable get() = LocalStreamDockColors.current.controlBg
private val TasksBorderSubtle: Color
    @Composable get() = LocalStreamDockColors.current.subtleBorder
private val TasksTextPrimary: Color
    @Composable get() = LocalStreamDockColors.current.textPrimary
private val TasksTextMuted: Color
    @Composable get() = LocalStreamDockColors.current.textSecondary
private val TasksTextSubtle: Color
    @Composable get() = LocalStreamDockColors.current.textTertiary
private val TasksAccentCyan: Color
    @Composable get() = LocalStreamDockColors.current.accent
private val TasksAccentGreen: Color
    @Composable get() = LocalStreamDockColors.current.accentGreen
private val TasksAccentAmber: Color
    @Composable get() = LocalStreamDockColors.current.accentAmber
private val TasksAccentRose: Color
    @Composable get() = LocalStreamDockColors.current.accentRed

private val FallbackBadgePalette = listOf(
    Color(0xFF38BDF8),
    Color(0xFF818CF8),
    Color(0xFFA855F7),
    Color(0xFF10B981),
    Color(0xFF06B6D4),
    Color(0xFFF59E0B),
    Color(0xFFEC4899),
)

private enum class TaskSortMode { RAM, NAME }

internal fun formatMemoryMb(memoryMb: Long): String {
    return when {
        memoryMb <= 0L -> "<1 MB"
        memoryMb >= 1024L -> String.format(Locale.US, "%.1f GB", memoryMb / 1024.0)
        else -> "$memoryMb MB"
    }
}

internal fun cleanProcessDisplayTitle(process: ProcessItem): String {
    val title = process.windowTitle?.trim()
    if (!title.isNullOrEmpty()) return title
    val stripped = process.name.trim().removeSuffix(".exe").removeSuffix(".EXE")
    return stripped.ifEmpty { process.name }
}

internal fun processMonogram(name: String): String {
    val clean = name.trim().removeSuffix(".exe").removeSuffix(".EXE")
    val letters = clean.filter { it.isLetterOrDigit() }
    return when {
        letters.length >= 2 -> letters.substring(0, 2).uppercase(Locale.US)
        letters.length == 1 -> letters.uppercase(Locale.US)
        else -> "?"
    }
}

internal fun formatKillConfirmation(template: String, name: String, pid: Long): String {
    return try {
        String.format(template, name, pid)
    } catch (_: Throwable) {
        "$template \"$name\" (PID $pid)"
    }
}

@Composable
fun TaskManagerScreen(
    connectionState: WebSocketClient.ConnectionState,
    processes: List<ProcessItem>,
    onFetchProcesses: () -> Unit,
    onKillProcess: (Long) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterOnlyApps by remember { mutableStateOf(true) }
    var sortMode by remember { mutableStateOf(TaskSortMode.RAM) }
    var processToKill by remember { mutableStateOf<ProcessItem?>(null) }
    var isManualRefreshing by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val configuration = LocalConfiguration.current
    val isWide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 640
    val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED
    val s = LocalAppStrings.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnFetchProcesses by rememberUpdatedState(onFetchProcesses)

    // Carga inicial + auto-refresco cada 5s pausado automáticamente en segundo plano
    LaunchedEffect(isConnected, lifecycleOwner) {
        if (!isConnected) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                currentOnFetchProcesses()
                delay(5_000L)
            }
        }
    }

    val appsList = remember(processes) { processes.filter { it.isApp } }
    val totalCount = processes.size
    val appsCount = appsList.size
    val totalRamMb = remember(processes) { processes.sumOf { it.memoryMb } }

    val filteredProcesses = remember(processes, searchQuery, filterOnlyApps, sortMode) {
        val baseList = if (filterOnlyApps) appsList else processes
        val q = searchQuery.trim().lowercase()
        val matched = if (q.isEmpty()) {
            baseList
        } else {
            baseList.filter {
                it.name.lowercase().contains(q) ||
                    (it.windowTitle?.lowercase()?.contains(q) == true) ||
                    it.pid.toString().contains(q)
            }
        }
        when (sortMode) {
            TaskSortMode.RAM -> matched.sortedWith(
                compareByDescending<ProcessItem> { it.isApp }
                    .thenByDescending { it.memoryMb }
                    .thenBy { it.name.lowercase() },
            )
            TaskSortMode.NAME -> matched.sortedWith(
                compareBy<ProcessItem> { cleanProcessDisplayTitle(it).lowercase() }
                    .thenByDescending { it.memoryMb },
            )
        }
    }

    val maxVisibleRamMb = remember(filteredProcesses) {
        filteredProcesses.maxOfOrNull { it.memoryMb }?.coerceAtLeast(256L) ?: 1024L
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TasksCanvas),
    ) {
        if (!isConnected) {
            TasksOfflinePlaceholder()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = if (isWide) 14.dp else 12.dp,
                    vertical = 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                // 1. ENCABEZADO COMPACTO
                item(key = "header_section") {
                    TasksHeader(
                        appsCount = appsCount,
                        totalCount = totalCount,
                        totalRamMb = totalRamMb,
                        sortMode = sortMode,
                        isRefreshing = isManualRefreshing,
                        onToggleSort = {
                            sortMode = if (sortMode == TaskSortMode.RAM) TaskSortMode.NAME else TaskSortMode.RAM
                        },
                        onRefresh = {
                            if (!isManualRefreshing) {
                                isManualRefreshing = true
                                onFetchProcesses()
                                coroutineScope.launch {
                                    delay(550L)
                                    isManualRefreshing = false
                                }
                            }
                        },
                    )
                }

                // 2. BÚSQUEDA + SEGMENTED TABS
                item(key = "controls_section") {
                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1.15f)) {
                                CompactSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                )
                            }
                            Box(modifier = Modifier.weight(0.85f)) {
                                SegmentedProcessTabs(
                                    filterOnlyApps = filterOnlyApps,
                                    appsCount = appsCount,
                                    totalCount = totalCount,
                                    onSelectOnlyApps = { filterOnlyApps = it },
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            CompactSearchBar(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                            )
                            SegmentedProcessTabs(
                                filterOnlyApps = filterOnlyApps,
                                appsCount = appsCount,
                                totalCount = totalCount,
                                onSelectOnlyApps = { filterOnlyApps = it },
                            )
                        }
                    }
                }

                // 3. LISTA DE PROCESOS O ESTADO VACÍO
                if (filteredProcesses.isEmpty()) {
                    item(key = "empty_search_state") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 44.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (searchQuery.isNotEmpty()) {
                                    "${s.tasksEmpty} (\"$searchQuery\")"
                                } else {
                                    s.tasksEmpty
                                },
                                color = TasksTextMuted,
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else if (isWide) {
                    items(
                        items = filteredProcesses.chunked(2),
                        key = { pair -> pair.joinToString("-") { "${it.pid}-${it.name}" } },
                    ) { rowPair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (process in rowPair) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ProcessCard(
                                        process = process,
                                        maxRamMb = maxVisibleRamMb,
                                        showAppDot = !filterOnlyApps,
                                        onKillClick = { processToKill = process },
                                    )
                                }
                            }
                            if (rowPair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredProcesses,
                        key = { "${it.pid}-${it.name}" },
                    ) { process ->
                        ProcessCard(
                            process = process,
                            maxRamMb = maxVisibleRamMb,
                            showAppDot = !filterOnlyApps,
                            onKillClick = { processToKill = process },
                        )
                    }
                }
            }
        }
    }

    // DIÁLOGO DE CONFIRMACIÓN CON ICONO REAL DEL PROGRAMA
    processToKill?.let { proc ->
        AlertDialog(
            onDismissRequest = { processToKill = null },
            icon = {
                ProcessIconBadge(
                    process = proc,
                    size = 48.dp,
                )
            },
            title = {
                Text(
                    text = s.tasksKillTitle,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TasksTextPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = formatKillConfirmation(s.tasksKillBody, proc.name, proc.pid),
                        color = TasksTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!proc.windowTitle.isNullOrBlank()) {
                        Text(
                            text = proc.windowTitle,
                            color = TasksAccentCyan,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        color = TasksControlBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.75.dp, TasksBorderSubtle),
                    ) {
                        Text(
                            text = "PID ${proc.pid}  •  RAM ${formatMemoryMb(proc.memoryMb)}",
                            color = TasksTextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }
            },
            containerColor = TasksCardBase,
            shape = RoundedCornerShape(16.dp),
            confirmButton = {
                Button(
                    onClick = {
                        val pid = proc.pid
                        processToKill = null
                        onKillProcess(pid)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE11D48),
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = s.tasksKillAction,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { processToKill = null }) {
                    Text(
                        text = s.cancel,
                        color = TasksTextMuted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                    )
                }
            },
        )
    }
}

@Composable
private fun TasksHeader(
    appsCount: Int,
    totalCount: Int,
    totalRamMb: Long,
    sortMode: TaskSortMode,
    isRefreshing: Boolean,
    onToggleSort: () -> Unit,
    onRefresh: () -> Unit,
) {
    val s = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(TasksAccentGreen),
                )
                Text(
                    text = s.navTasks.uppercase(),
                    color = TasksTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$appsCount ${s.tasksAppsTab.lowercase()}  •  $totalCount ${s.monProcesses.lowercase()}  •  ${formatMemoryMb(totalRamMb)}",
                color = TasksTextSubtle,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 14.dp),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Ordenar por RAM o A-Z
            Surface(
                color = TasksControlBg,
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(0.75.dp, TasksBorderSubtle),
                modifier = Modifier
                    .height(30.dp)
                    .clickable(onClick = onToggleSort),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapVert,
                        contentDescription = null,
                        tint = TasksAccentCyan,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (sortMode == TaskSortMode.RAM) "RAM ↓" else "A-Z",
                        color = TasksTextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            // Botón compacto de refrescar
            Surface(
                color = TasksControlBg,
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(0.75.dp, TasksBorderSubtle),
                modifier = Modifier
                    .size(30.dp)
                    .clickable(onClick = onRefresh),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            color = TasksAccentCyan,
                            strokeWidth = 1.8.dp,
                            modifier = Modifier.size(13.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = s.refresh,
                            tint = TasksTextMuted,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    Surface(
        color = TasksControlBg,
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(
            0.75.dp,
            if (query.isNotEmpty()) TasksAccentCyan.copy(alpha = 0.55f) else TasksBorderSubtle,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = if (query.isNotEmpty()) TasksAccentCyan else TasksTextSubtle,
                modifier = Modifier.size(16.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = s.tasksSearchPlaceholder,
                        color = TasksTextSubtle,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = TasksTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(TasksAccentCyan),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                val isDark = LocalStreamDockColors.current.isDark
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f))
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = s.cancel,
                        tint = TasksTextMuted,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedProcessTabs(
    filterOnlyApps: Boolean,
    appsCount: Int,
    totalCount: Int,
    onSelectOnlyApps: (Boolean) -> Unit,
) {
    val s = LocalAppStrings.current
    Surface(
        color = TasksControlBg,
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(0.75.dp, TasksBorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SegmentedTabPill(
                selected = filterOnlyApps,
                icon = Icons.Default.Layers,
                label = s.tasksAppsTab,
                count = appsCount,
                onClick = { onSelectOnlyApps(true) },
                modifier = Modifier.weight(1f),
            )
            SegmentedTabPill(
                selected = !filterOnlyApps,
                icon = Icons.Default.Memory,
                label = s.tasksAllTab,
                count = totalCount,
                onClick = { onSelectOnlyApps(false) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SegmentedTabPill(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) TasksAccentCyan.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(180),
        label = "tab_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) TasksAccentCyan.copy(alpha = 0.45f) else Color.Transparent,
        animationSpec = tween(180),
        label = "tab_border",
    )
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.75.dp, borderColor),
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) TasksAccentCyan else TasksTextSubtle,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) TasksTextPrimary else TasksTextMuted,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(5.dp))
            val isDark = LocalStreamDockColors.current.isDark
            Surface(
                color = if (selected) TasksAccentCyan.copy(alpha = 0.22f)
                else if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f),
                shape = RoundedCornerShape(5.dp),
            ) {
                Text(
                    text = "$count",
                    color = if (selected) TasksAccentCyan else TasksTextSubtle,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun ProcessCard(
    process: ProcessItem,
    maxRamMb: Long,
    showAppDot: Boolean,
    onKillClick: () -> Unit,
) {
    val s = LocalAppStrings.current
    val memColor = when {
        process.memoryMb >= 900L -> TasksAccentRose
        process.memoryMb >= 300L -> TasksAccentAmber
        else -> TasksAccentGreen
    }
    val cardAccent = when {
        process.memoryMb >= 900L -> TasksAccentRose
        process.isApp -> TasksAccentCyan
        else -> Color(0xFF475569)
    }
    val borderAlpha = if (process.isApp || process.memoryMb >= 900L) 0.28f else 0.16f
    val glowAlpha = if (process.isApp) 0.11f else if (process.memoryMb >= 900L) 0.10f else 0.04f

    val ramFraction by animateFloatAsState(
        targetValue = (process.memoryMb.toFloat() / maxRamMb.toFloat()).coerceIn(0.02f, 1f),
        animationSpec = tween(350),
        label = "proc_ram_bar",
    )

    val displayTitle = remember(process.windowTitle, process.name) {
        cleanProcessDisplayTitle(process)
    }

    Surface(
        color = TasksCardBase,
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(0.85.dp, cardAccent.copy(alpha = borderAlpha)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            cardAccent.copy(alpha = glowAlpha),
                            Color.Transparent,
                        ),
                        start = Offset.Zero,
                        end = Offset(280f, 160f),
                    ),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Icono real del programa (o monograma elegante de respaldo)
                ProcessIconBadge(
                    process = process,
                    size = 40.dp,
                )

                Spacer(modifier = Modifier.width(10.dp))

                // Nombre, detalles y barra proporcional de RAM
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = displayTitle,
                            color = TasksTextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = if (process.isApp) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (showAppDot && process.isApp) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(TasksAccentCyan),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(1.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = process.name,
                            color = TasksTextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "• ${process.pid}",
                            color = TasksTextSubtle,
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                        )
                    }

                    Spacer(modifier = Modifier.height(5.dp))

                    // Barra fina de RAM relativa
                    val trackBg = if (LocalStreamDockColors.current.isDark) {
                        Color.White.copy(alpha = 0.06f)
                    } else {
                        Color.Black.copy(alpha = 0.07f)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(trackBg),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ramFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(memColor.copy(alpha = 0.65f), memColor),
                                    ),
                                ),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(9.dp))

                // Pill de consumo de RAM
                Surface(
                    color = memColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(0.6.dp, memColor.copy(alpha = 0.32f)),
                ) {
                    Text(
                        text = formatMemoryMb(process.memoryMb),
                        color = memColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }

                Spacer(modifier = Modifier.width(7.dp))

                // Botón compacto para finalizar proceso
                Surface(
                    color = TasksAccentRose.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(0.75.dp, TasksAccentRose.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(onClick = onKillClick),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = s.tasksKillAction,
                            tint = TasksAccentRose,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProcessIconBadge(
    process: ProcessItem,
    size: Dp,
) {
    val iconData = process.iconData
    val bitmap by produceState<ImageBitmap?>(
        initialValue = IconMapper.getCachedBitmap(iconData),
        key1 = process.iconKey,
        key2 = iconData,
    ) {
        if (value == null && IconMapper.isBase64Icon(iconData)) {
            value = IconMapper.decodeBitmapAsync(iconData)
        }
    }

    val accentColor = remember(process.name, process.isApp) {
        if (process.isApp) {
            val idx = abs(process.name.lowercase().hashCode()) % FallbackBadgePalette.size
            FallbackBadgePalette[idx]
        } else {
            Color(0xFF64748B)
        }
    }

    val corner = (size.value * 0.27f).dp

    if (bitmap != null) {
        val isDark = LocalStreamDockColors.current.isDark
        // Contenedor cristalino sutil para que iconos oscuros y claros destaquen nítidamente
        Surface(
            color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.04f),
            shape = RoundedCornerShape(corner),
            border = BorderStroke(
                0.75.dp,
                if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
            ),
            modifier = Modifier.size(size),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = process.name,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    } else {
        // Respaldo elegante con monograma (servicios de Windows / procesos sin icono)
        Surface(
            color = accentColor.copy(alpha = if (process.isApp) 0.18f else 0.11f),
            shape = RoundedCornerShape(corner),
            border = BorderStroke(0.75.dp, accentColor.copy(alpha = if (process.isApp) 0.40f else 0.22f)),
            modifier = Modifier.size(size),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = processMonogram(process.name),
                    color = if (process.isApp) accentColor else TasksTextMuted,
                    fontSize = (size.value * 0.31f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.5.sp,
                )
            }
        }
    }
}

@Composable
private fun TasksOfflinePlaceholder() {
    val s = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                color = TasksAccentAmber.copy(alpha = 0.12f),
                shape = CircleShape,
                border = BorderStroke(1.dp, TasksAccentAmber.copy(alpha = 0.3f)),
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = TasksAccentAmber,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = s.monOfflineTitle,
                color = TasksTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = s.tasksOffline,
                color = TasksTextMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
            )
        }
    }
}
