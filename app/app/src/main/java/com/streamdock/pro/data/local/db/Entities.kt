package com.streamdock.pro.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "workspaces")
data class WorkspaceEntity(
    @PrimaryKey val clientUuid: String,
    val version: Long,
    val activeProfileId: String,
    val gridRows: Int,
    val gridCols: Int,
)

@Entity(
    tableName = "profiles",
    foreignKeys = [
        ForeignKey(
            entity = WorkspaceEntity::class,
            parentColumns = ["clientUuid"],
            childColumns = ["workspaceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["workspaceId"])],
)
data class ProfileEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val name: String,
    val autoSwitchProcess: String? = null,
    val autoSwitchButtonIdsJson: String? = null,
    val isDefault: Boolean = false,
    val iconName: String,
    val backgroundColor: String,
    val gridRows: Int,
    val gridCols: Int,
    val showPcVolumeDock: Boolean = false,
    val showSpotifyVolumeDock: Boolean = false,
    val showVoicemeeterVolumeDock: Boolean = false,
    val voicemeeterDockTarget: String = "STRIP0",
    val pinnedRowEnabled: Boolean = false,
    val autoReturnSeconds: Int = 0,
    val autoReturnProfileId: String? = null,
    val customVolumeBarsJson: String? = null,
)

@Entity(
    tableName = "buttons",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["profileId"])],
)
data class ButtonEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val position: Int,
    val label: String,
    val iconName: String,
    val iconTint: String? = null,
    val backgroundColor: String? = null,
    val fontSize: Int? = null,
    val actionType: String,
    val actionValue: String,
    val isActiveState: Boolean = false,
    val requireConfirmation: Boolean = false,
    val isPushToTalk: Boolean = false,
    val longPressActionType: String? = null,
    val longPressActionValue: String? = null,
    val doubleTapActionType: String? = null,
    val doubleTapActionValue: String? = null,
    val toggleStateEnabled: Boolean = false,
    val toggleLabel: String? = null,
    val toggleColor: String? = null,
    val toggleIcon: String? = null,
    val toggleActionValue: String? = null,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val liveWidget: String? = null,
    val folderAutoReturnSec: Int = 0,
    val macroStepsJson: String? = null,
    val widgetKind: String = "button",
    val dialMin: Int = 0,
    val dialMax: Int = 100,
    val dialStep: Int = 5,
    val dialValue: Int = 50,
    val dialUnit: String = "%",
    val dialTarget: String = "",
    val dialPressActionType: String? = null,
    val dialPressActionValue: String? = null,
)
