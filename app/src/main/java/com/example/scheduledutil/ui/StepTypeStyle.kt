package com.example.scheduledutil.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.scheduledutil.StepType

data class StepTypeVisual(
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
fun StepType.visual(): StepTypeVisual {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        StepType.LAUNCH_APP -> StepTypeVisual(
            Icons.Outlined.Apps,
            scheme.tertiaryContainer,
            scheme.onTertiaryContainer
        )
        StepType.DELAY -> StepTypeVisual(
            Icons.Outlined.Schedule,
            scheme.secondaryContainer,
            scheme.onSecondaryContainer
        )
        StepType.CLICK_TEXT -> StepTypeVisual(
            Icons.Outlined.TouchApp,
            scheme.primaryContainer,
            scheme.onPrimaryContainer
        )
        StepType.CLICK_COORD -> StepTypeVisual(
            Icons.Outlined.MyLocation,
            scheme.primaryContainer,
            scheme.onPrimaryContainer
        )
        StepType.GESTURE -> StepTypeVisual(
            Icons.Outlined.Gesture,
            scheme.tertiaryContainer,
            scheme.onTertiaryContainer
        )
        StepType.SYSTEM_ACTION -> StepTypeVisual(
            Icons.Outlined.Home,
            scheme.secondaryContainer,
            scheme.onSecondaryContainer
        )
        StepType.WAKE_UNLOCK -> StepTypeVisual(
            Icons.Outlined.LockOpen,
            scheme.tertiaryContainer,
            scheme.onTertiaryContainer
        )
        StepType.SCREENSHOT -> StepTypeVisual(
            Icons.Outlined.Screenshot,
            scheme.secondaryContainer,
            scheme.onSecondaryContainer
        )
    }
}
