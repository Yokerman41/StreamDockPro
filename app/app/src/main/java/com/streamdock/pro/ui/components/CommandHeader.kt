package com.streamdock.pro.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.network.websocket.WebSocketClient
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.LocalStreamDockColors

/**
 * Opción 1 — Barra superior estilo macOS Studio Mirror (idéntica a MainWindow.xaml del servidor PC).
 */
@Composable
fun CommandHeader(
    title: String,
    icon: ImageVector,
    connectionState: WebSocketClient.ConnectionState,
    showBackButton: Boolean = false,
    onBackClick: () -> Unit = {},
    showDeleteButton: Boolean = true,
    showEditButton: Boolean = false,
    isEditMode: Boolean = false,
    onToggleEditMode: () -> Unit = {},
    showConsoleButton: Boolean = false,
    onEnterConsoleMode: () -> Unit = {},
    onStatusClick: () -> Unit = {},
    onQuickToggleTheme: () -> Unit = {},
    compact: Boolean = false,
    onDeleteClick: () -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED
    val statusColor = when (connectionState) {
        WebSocketClient.ConnectionState.CONNECTED -> c.accentGreen
        WebSocketClient.ConnectionState.ERROR,
        WebSocketClient.ConnectionState.AUTH_REQUIRED,
        -> c.accentRed
        else -> c.accentAmber
    }

    val statusText = when (connectionState) {
        WebSocketClient.ConnectionState.CONNECTED -> s.statusOnline
        WebSocketClient.ConnectionState.CONNECTING,
        WebSocketClient.ConnectionState.REGISTERING,
        -> s.statusConnecting
        WebSocketClient.ConnectionState.AUTH_REQUIRED -> s.statusPinRequired
        WebSocketClient.ConnectionState.ERROR -> "ERROR"
        WebSocketClient.ConnectionState.DISCONNECTED -> s.statusOffline
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "alpha",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.titleBarBg)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (compact) 5.dp else 8.dp,
                    bottom = if (compact) 5.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Izquierda: semáforo estilo macOS Studio + botón atrás opcional + icono y título
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                if (showBackButton) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.size(if (compact) 28.dp else 32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = s.backContentDesc,
                            tint = c.accent,
                            modifier = Modifier.size(if (compact) 17.dp else 20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                } else {
                    // 3 puntos sutiles estilo macOS Desktop Studio
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFF5F57)))
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFEBC2E)))
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF28C840)))
                    }
                    Spacer(modifier = Modifier.width(9.dp))
                }

                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = c.accent,
                    modifier = Modifier.size(if (compact) 16.dp else 19.dp),
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = title,
                    color = c.textPrimary,
                    fontSize = if (compact) 13.5.sp else 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Derecha: controles estilo macOS (Consola, Editar, Tema rápido, Estado, Borrar)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showConsoleButton) {
                    Surface(
                        onClick = onEnterConsoleMode,
                        color = c.cardBg,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(0.75.dp, c.subtleBorder),
                        modifier = Modifier.height(if (compact) 26.dp else 29.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = s.consoleMenuBtn,
                                tint = c.accent,
                                modifier = Modifier.size(15.dp),
                            )
                            if (!compact) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "DECK",
                                    color = c.accent,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                if (showEditButton) {
                    Surface(
                        onClick = onToggleEditMode,
                        color = if (isEditMode) c.accentAmber else c.cardBg,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(
                            0.75.dp,
                            if (isEditMode) c.accentAmber else c.subtleBorder,
                        ),
                        modifier = Modifier.height(if (compact) 26.dp else 29.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Default.Check else Icons.Default.Edit,
                                contentDescription = if (isEditMode) s.done else s.edit,
                                tint = if (isEditMode) Color(0xFF111113) else c.accentAmber,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = (if (isEditMode) s.done else s.edit).uppercase(),
                                color = if (isEditMode) Color(0xFF111113) else c.accentAmber,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Botón rápido Claro / Oscuro (como el botón de tema en la barra del PC)
                Surface(
                    onClick = onQuickToggleTheme,
                    color = c.cardBg,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(0.75.dp, c.subtleBorder),
                    modifier = Modifier.size(if (compact) 26.dp else 29.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (c.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = s.cfgThemeSection,
                            tint = c.textSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                // Píldora interactiva de conexión estilo Mac
                Surface(
                    onClick = onStatusClick,
                    color = statusColor.copy(alpha = if (c.isDark) 0.14f else 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.75.dp, statusColor.copy(alpha = 0.42f)),
                    modifier = Modifier.height(if (compact) 26.dp else 29.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.5.dp)
                                .clip(CircleShape)
                                .background(
                                    statusColor.copy(
                                        alpha = if (!isConnected) pulseAlpha else 1f,
                                    ),
                                ),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                if (showDeleteButton) {
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = s.delete,
                            tint = c.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = c.hairline, thickness = 1.dp)
    }
}

/**
 * Opción 5 — Barra única ultra-limpia Minimal Graphite Zen (estilo Linear / Raycast).
 * Reemplaza tanto el header como el rail lateral / barra inferior para dar ~90% de pantalla al deck.
 */
@Composable
fun ZenCommandBar(
    selectedRoute: String,
    activeProfileName: String,
    connectionState: WebSocketClient.ConnectionState,
    showBackButton: Boolean,
    showEditButton: Boolean,
    isEditMode: Boolean,
    showConsoleButton: Boolean,
    showDeleteButton: Boolean,
    isLandscape: Boolean,
    onRouteSelected: (String) -> Unit,
    onBackClick: () -> Unit,
    onToggleEditMode: () -> Unit,
    onEnterConsoleMode: () -> Unit,
    onStatusClick: () -> Unit,
    onQuickToggleTheme: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current
    val isConnected = connectionState == WebSocketClient.ConnectionState.CONNECTED
    val statusColor = when (connectionState) {
        WebSocketClient.ConnectionState.CONNECTED -> c.accentGreen
        WebSocketClient.ConnectionState.ERROR,
        WebSocketClient.ConnectionState.AUTH_REQUIRED,
        -> c.accentRed
        else -> c.accentAmber
    }

    val zenNavItems = listOf(
        NavItem.Panel,
        NavItem.Monitor,
        NavItem.Tareas,
        NavItem.Config,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.titleBarBg)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLandscape) 38.dp else 44.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Izquierda: estado en vivo + identidad/perfil
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = if (showBackButton) onBackClick else onStatusClick)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                if (showBackButton) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = s.backContentDesc,
                        tint = c.accent,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                }
                if (isLandscape) {
                    Text(
                        text = "STREAM DOCK",
                        color = c.textPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        text = "/",
                        color = c.textTertiary,
                        fontSize = 10.sp,
                    )
                    Text(
                        text = activeProfileName,
                        color = c.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (!isConnected) {
                    Text(
                        text = s.statusOffline,
                        color = statusColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            // Centro: navegación inline ultra-compacta (sin barra inferior ni rail lateral)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                zenNavItems.forEach { item ->
                    val isSelected = selectedRoute == item.route ||
                        (item == NavItem.Panel && (selectedRoute == NavItem.Aplicaciones.route || selectedRoute == NavItem.OBS.route))
                    val label = item.localizedLabel(s)
                    Surface(
                        onClick = { onRouteSelected(item.route) },
                        color = if (isSelected) c.navIndicatorBg else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            0.6.dp,
                            if (isSelected) c.accent.copy(alpha = 0.45f) else Color.Transparent,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (isLandscape) 9.dp else 7.dp,
                                vertical = 5.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = label,
                                tint = if (isSelected) c.accent else c.textTertiary,
                                modifier = Modifier.size(13.dp),
                            )
                            if (isLandscape || isSelected) {
                                Text(
                                    text = label,
                                    color = if (isSelected) c.textPrimary else c.textSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Derecha: micro-controles (Editar, Fullscreen, Claro/Oscuro, Borrar)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showEditButton) {
                    Surface(
                        onClick = onToggleEditMode,
                        color = if (isEditMode) c.accentAmber else Color.Transparent,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(
                            0.6.dp,
                            if (isEditMode) c.accentAmber else c.subtleBorder,
                        ),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Default.Check else Icons.Default.Edit,
                                contentDescription = if (isEditMode) s.done else s.edit,
                                tint = if (isEditMode) Color(0xFF111113) else c.accentAmber,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }

                if (showConsoleButton) {
                    Surface(
                        onClick = onEnterConsoleMode,
                        color = Color.Transparent,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(0.6.dp, c.subtleBorder),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = s.consoleMenuBtn,
                                tint = c.textSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                Surface(
                    onClick = onQuickToggleTheme,
                    color = Color.Transparent,
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(0.6.dp, c.subtleBorder),
                    modifier = Modifier.size(26.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (c.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = s.cfgThemeSection,
                            tint = c.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                if (showDeleteButton) {
                    Surface(
                        onClick = onDeleteClick,
                        color = Color.Transparent,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = s.delete,
                                tint = c.textTertiary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = c.hairline, thickness = 0.6.dp)
    }
}
