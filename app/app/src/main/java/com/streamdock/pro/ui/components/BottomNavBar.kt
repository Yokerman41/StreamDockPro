package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdock.pro.ui.i18n.AppStrings
import com.streamdock.pro.ui.i18n.LocalAppStrings
import com.streamdock.pro.ui.theme.LocalStreamDockColors

sealed class NavItem(val route: String, val label: String, val icon: ImageVector) {
    object Panel : NavItem("panel", "Panel Deck", Icons.Default.GridView)
    object Monitor : NavItem("monitor", "Monitor PC", Icons.Default.Speed)
    object Aplicaciones : NavItem("apps", "Quick Deck", Icons.Default.Bolt)
    object OBS : NavItem("obs", "OBS / LIVE", Icons.Default.Videocam)
    object Tareas : NavItem("tasks", "Tareas", Icons.Default.Memory)
    object Config : NavItem("config", "Conexión", Icons.Default.SettingsInputAntenna)

    fun localizedLabel(s: AppStrings): String = when (this) {
        Panel -> s.navPanel
        Monitor -> s.navMonitor
        Aplicaciones -> s.navQuickDeck
        OBS -> s.navObsLive
        Tareas -> s.navTasks
        Config -> s.navConnection
    }
}

private val navItems = listOf(
    NavItem.Panel,
    NavItem.Monitor,
    NavItem.Tareas,
    NavItem.Config,
)

/**
 * Barra inferior compacta estilo macOS Studio para orientación vertical.
 */
@Composable
fun BottomNavBar(
    selectedRoute: String,
    onRouteSelected: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.titleBarBg),
    ) {
        HorizontalDivider(color = c.hairline, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navItems.forEach { item ->
                val isSelected = selectedRoute == item.route ||
                    (item == NavItem.Panel && (selectedRoute == NavItem.Aplicaciones.route || selectedRoute == NavItem.OBS.route))
                val itemLabel = item.localizedLabel(s)

                Surface(
                    color = if (isSelected) c.navIndicatorBg else Color.Transparent,
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(
                        0.75.dp,
                        if (isSelected) c.accent.copy(alpha = 0.38f) else Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onRouteSelected(item.route) },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = itemLabel,
                            tint = if (isSelected) c.accent else c.textSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = itemLabel,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (isSelected) c.accent else c.textSecondary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Barra lateral estilo macOS Studio Sidebar (espejo del panel izquierdo del editor PC) para horizontal.
 */
@Composable
fun SideNavRail(
    selectedRoute: String,
    onRouteSelected: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalStreamDockColors.current

    Row(modifier = Modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(86.dp)
                .fillMaxHeight()
                .background(c.sidebarBg)
                .padding(horizontal = 7.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            navItems.forEach { item ->
                val isSelected = selectedRoute == item.route ||
                    (item == NavItem.Panel && (selectedRoute == NavItem.Aplicaciones.route || selectedRoute == NavItem.OBS.route))
                val itemLabel = item.localizedLabel(s)

                Surface(
                    color = if (isSelected) c.navIndicatorBg else Color.Transparent,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        0.75.dp,
                        if (isSelected) c.accent.copy(alpha = 0.4f) else Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onRouteSelected(item.route) },
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = itemLabel,
                            tint = if (isSelected) c.accent else c.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = itemLabel,
                            fontSize = 9.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (isSelected) c.textPrimary else c.textSecondary,
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(c.hairline),
        )
    }
}
