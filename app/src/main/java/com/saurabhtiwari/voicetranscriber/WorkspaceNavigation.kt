package com.saurabhtiwari.voicetranscriber

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.UploadFile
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
            label = { Text("Overview") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.TRANSCRIBE,
            onClick = { onTabSelected(WorkspaceTab.TRANSCRIBE) },
            icon = { androidx.compose.material3.Icon(Icons.Default.UploadFile, null) },
            label = { Text("Transcribe") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.HISTORY,
            onClick = { onTabSelected(WorkspaceTab.HISTORY) },
            icon = { androidx.compose.material3.Icon(Icons.Default.LibraryMusic, null) },
            label = { Text("My recordings") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.ACTIONS,
            onClick = { onTabSelected(WorkspaceTab.ACTIONS) },
            icon = { androidx.compose.material3.Icon(Icons.Default.CheckCircle, null) },
            label = { Text("My Actions") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.MEMORY,
            onClick = { onTabSelected(WorkspaceTab.MEMORY) },
            icon = { androidx.compose.material3.Icon(Icons.Default.AutoAwesome, null) },
            label = { Text("Memory") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.LOCATION,
            onClick = { onTabSelected(WorkspaceTab.LOCATION) },
            icon = { androidx.compose.material3.Icon(Icons.Default.Place, null) },
            label = { Text("Places") }
        )
        NavigationBarItem(
            selected = selectedTab == WorkspaceTab.ASK,
            onClick = { onTabSelected(WorkspaceTab.ASK) },
            icon = { androidx.compose.material3.Icon(Icons.Default.AutoAwesome, null) },
            label = { Text("Ask") }
        )
    }
}
