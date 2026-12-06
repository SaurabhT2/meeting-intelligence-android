package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

internal val Canvas = Color(0xFFF7F9FC)
internal val Ink = Color(0xFF18212F)
internal val Muted = Color(0xFF7B8798)
internal val Border = Color(0xFFE8EDF3)
internal val Blue = Color(0xFF3269E8)
internal val BlueTint = Color(0xFFEDF2FF)
private val Violet = Color(0xFF7458D8)
private val VioletTint = Color(0xFFF2EFFF)
internal val Green = Color(0xFF16845D)
internal val GreenTint = Color(0xFFEAF7F1)
internal val Amber = Color(0xFFAD761D)
internal val AmberTint = Color(0xFFFFF7E8)

private val WorkspaceColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    secondary = Violet,
    onSecondary = Color.White,
    background = Canvas,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF3F6FA),
    onSurfaceVariant = Muted,
    outline = Border,
    error = Color(0xFFB33C46)
)

@Composable
internal fun WorkspaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WorkspaceColors, content = content)
}

@Composable
internal fun LoadingScreen(message: String) {
    Box(
        modifier = Modifier.fillMaxSize().background(Canvas),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = Blue)
            Text(message, color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Scrollable tab body that fills the remaining height; History uses a LazyColumn instead. */
internal val SpeakerPalette = listOf(Blue, Green, Violet, Amber, Color(0xFFC2410C), Color(0xFF0E7490))

internal fun speakerColor(index: Int): Color =
    if (index < 0) Muted else SpeakerPalette[index % SpeakerPalette.size]

@Composable
internal fun StatCard(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(11.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Border)
    ) {
        Row(
            Modifier.padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(31.dp).clip(RoundedCornerShape(9.dp)).background(BlueTint), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(icon, null, tint = Blue, modifier = Modifier.size(16.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Ink)
                Text(label, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun WorkspaceCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
            content = content
        )
    }
}

@Composable
internal fun PanelHeading(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tag: String
) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(35.dp).clip(RoundedCornerShape(9.dp)).background(BlueTint), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, tint = Blue, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text(tag, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1)
    }
}

@Composable
internal fun InfoMessage(
    message: String,
    background: Color,
    foreground: Color,
    onDismiss: (() -> Unit)? = null
) {
    Surface(shape = RoundedCornerShape(9.dp), color = background, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(message, modifier = Modifier.weight(1f), color = foreground, style = MaterialTheme.typography.bodySmall)
            if (onDismiss != null) {
                Text("Dismiss", modifier = Modifier.clickable(onClick = onDismiss), color = foreground, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun Footer() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("MEETING INTELLIGENCE WORKSPACE", color = Muted, style = MaterialTheme.typography.labelSmall)
        Text("Private by design", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

internal fun formatDuration(durationMs: Int): String {
    val totalSeconds = (durationMs / 1_000).coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}
