package com.streamdock.pro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt

@Composable
internal fun VectorIconBadge(
    iconKey: String,
    accentColor: Color,
    size: Dp = 24.dp,
    iconSize: Dp = 14.dp,
) {
    val vector = IconMapper.getIcon(iconKey) ?: IconMapper.getIcon("default")
    Surface(
        modifier = Modifier.size(size),
        color = accentColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (vector != null) {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}

@Composable
internal fun PresetCardContent(
    iconKey: String,
    accentHex: String,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    horizontalPadding: Dp = 9.dp,
    verticalPadding: Dp = 7.dp,
) {
    val accent = remember(accentHex) {
        try {
            Color(accentHex.toColorInt())
        } catch (_: Throwable) {
            Color(0xFF60A5FA)
        }
    }
    Row(
        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VectorIconBadge(
            iconKey = iconKey,
            accentColor = accent,
            size = 24.dp,
            iconSize = 14.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isSelected) Color(0xFF00E676) else Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color(0xFF9499B0),
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun IconItem(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick),
        color = if (isSelected) Color(0xFF2563EB) else Color(0xFF1A1B26),
        shape = RoundedCornerShape(8.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (name == "none") {
                Text("X", color = Color.White, fontSize = 12.sp)
            } else {
                IconMapper.getIcon(name)?.let {
                    Icon(
                        imageVector = it,
                        contentDescription = name,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DialDropdownField(
    label: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = options.firstOrNull { it.first.equals(selectedKey, ignoreCase = true) }?.second
        ?: options.firstOrNull()?.second.orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            color = Color(0xFF94A3B8),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                color = Color(0xFF1A1E2E),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (expanded) Color(0xFF38BDF8) else Color(0xFF2E364F)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedTitle,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .background(Color(0xFF1B2030))
                    .border(1.dp, Color(0xFF2E364F), RoundedCornerShape(8.dp)),
            ) {
                options.forEach { (key, title) ->
                    val isSel = key.equals(selectedKey, ignoreCase = true)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = title,
                                color = if (isSel) Color(0xFF38BDF8) else Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            onSelect(key)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}
