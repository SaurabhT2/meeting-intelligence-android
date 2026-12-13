package com.saurabhtiwari.voicetranscriber

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
internal fun WorkspaceNavigationBar(
    selectedTab: WorkspaceTab,
    onTabSelected: (WorkspaceTab) -> Unit
) {
    NavigationBar(containerColor = androidx.compose.ui.graphics.Color.White) {
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.OVERVIEW,
            onClick = { onTabSelected(WorkspaceTab.OVERVIEW) },
            icon = { androidx.compose.material3.Icon(Icons.Default.GraphicEq, null) },
            label = { Text("Home") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.HISTORY,
            onClick = { onTabSelected(WorkspaceTab.HISTORY) },
            icon = { androidx.compose.material3.Icon(Icons.Default.LibraryMusic, null) },
            label = { Text("Meetings") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.ACTIONS,
            onClick = { onTabSelected(WorkspaceTab.ACTIONS) },
            icon = { androidx.compose.material3.Icon(Icons.Default.CheckCircle, null) },
            label = { Text("Actions") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.ASK,
            onClick = { onTabSelected(WorkspaceTab.ASK) },
            icon = { androidx.compose.material3.Icon(Icons.Default.AutoAwesome, null) },
            label = { Text("Ask") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.AGENTS,
            onClick = { onTabSelected(WorkspaceTab.AGENTS) },
            icon = { androidx.compose.material3.Icon(Icons.Default.Psychology, null) },
            label = { Text("Agents") }
        )
    }
}
