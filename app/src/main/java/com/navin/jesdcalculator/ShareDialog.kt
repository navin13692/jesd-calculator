package com.navin.jesdcalculator

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DGreen = Color(0xFF1B7A3E)
private val DCardBg = Color(0xFFF3F5F3)
private val DTextMain = Color(0xFF1A1C1A)
private val DTextMuted = Color(0xFF6B716C)

/** "Share as…" chooser with JPEG image and JSON file options. */
@Composable
fun ShareFormatDialog(snapshot: ShareSnapshot, onDismiss: () -> Unit, onChoose: (ShareFormat) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        title = { Text("Share as…", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(snapshot.subject, color = DTextMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                ShareOption("JPEG image", "Styled summary card like the app screen") { onChoose(ShareFormat.JPEG) }
                ShareOption("JSON file", "Config & results, importable in app") { onChoose(ShareFormat.JSON) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = DTextMain) } }
    )
}

@Composable
private fun ShareOption(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(DCardBg)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFE3F3E8)),
            contentAlignment = Alignment.Center
        ) {
            if (title.startsWith("JPEG")) {
                Icon(Icons.Filled.Share, contentDescription = null, tint = DGreen, modifier = Modifier.size(20.dp))
            } else {
                Text("{ }", color = DGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = DTextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = DTextMuted, fontSize = 12.sp)
        }
    }
}
