package com.saurabhtiwari.voicetranscriber

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun SignInScreenView(
    busy: Boolean,
    message: String,
    error: String,
    onSendLink: (String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    Box(
        modifier = Modifier.fillMaxSize().background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).clip(RoundedCornerShape(18.dp))
                .background(Color.White).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BrandMarkView()
            Text("PRIVATE MEETING WORKSPACE", color = Muted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text(
                "Every conversation,\nmade useful.",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Ink
            )
            Text(
                "Sign in to keep your recordings, transcripts and meeting notes together across devices.",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Work email") },
                singleLine = true
            )
            Button(
                onClick = { onSendLink(email.trim()) },
                enabled = !busy && email.contains("@") && email.contains("."),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                else Text("Email me a sign-in link", fontWeight = FontWeight.SemiBold)
            }
            if (message.isNotBlank()) InfoMessage(message, GreenTint, Green)
            if (error.isNotBlank()) InfoMessage(error, Color(0xFFFFEEEE), Color(0xFFB33C46))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                androidx.compose.material3.Icon(Icons.Default.Lock, null, tint = Green, modifier = Modifier.size(15.dp))
                Text("Authenticated access · Private audio · Your own workspace", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun BrandMarkView() {
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(BlueTint),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(Icons.Default.GraphicEq, null, tint = Blue, modifier = Modifier.size(18.dp))
    }
}
