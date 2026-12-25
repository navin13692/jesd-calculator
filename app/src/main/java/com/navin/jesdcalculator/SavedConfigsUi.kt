package com.navin.jesdcalculator

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SGreen = Color(0xFF1B7A3E)
private val SGreenSoft = Color(0xFFE3F3E8)
private val SCardBg = Color(0xFFF3F5F3)
private val STextMain = Color(0xFF1A1C1A)
private val STextMuted = Color(0xFF6B716C)
private val SBorder = Color(0xFFB9BFBA)
private val SError = Color(0xFFB3261E)

fun formatSavedAt(epochMs: Long): String =
    if (epochMs <= 0L) "" else SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(epochMs))

@Composable
fun SaveConfigDialog(
    mode: JesdMode,
    inputs: JesdInputs,
    result: JesdResult.Ok,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf(SavedJesdConfig.suggestedName(mode, inputs)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        title = { Text("Save config", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SCardBg).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(mode.badge, color = SGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "L=${inputs.l.trim()}, M=${inputs.m.trim()}, F=${inputs.f.trim()}, S=${inputs.s.trim()}, " +
                            "N=${inputs.n.trim()}, Fs=${inputs.fs.trim()} MSPS",
                        color = STextMain, fontSize = 13.sp
                    )
                    Text("Lane rate: " + JesdCalculator.formatGbps(result.laneRate), color = STextMain,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Aggregate: " + JesdCalculator.formatGbps(result.aggregateLaneRate), color = STextMain, fontSize = 13.sp)
                    Text("N': " + JesdCalculator.formatNPrime(result.nPrime) + "  ·  Payload: " +
                        JesdCalculator.formatGbps(result.payloadPerLane), color = STextMuted, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim().ifEmpty { SavedJesdConfig.suggestedName(mode, inputs) }) },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black, contentColor = Color.White)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = STextMain) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedConfigsSheet(
    configs: List<SavedJesdConfig>,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onLoad: (SavedJesdConfig) -> Unit,
    onDelete: (SavedJesdConfig) -> Unit,
    onShare: (SavedJesdConfig) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.6f).dp
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Saved configs", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = STextMain,
                    modifier = Modifier.weight(1f))
                Text("${configs.size}", color = STextMuted, fontSize = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onExport, enabled = configs.isNotEmpty(), shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, SBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = STextMain),
                    modifier = Modifier.weight(1f)
                ) { Text("Export JSON") }
                OutlinedButton(
                    onClick = onImport, shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, SBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = STextMain),
                    modifier = Modifier.weight(1f)
                ) { Text("Import JSON") }
            }
            if (statusMessage != null) {
                Text(statusMessage, color = if (statusMessage.startsWith("Import failed") ||
                    statusMessage.startsWith("Export failed")) SError else SGreen, fontSize = 13.sp)
            }
            if (configs.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SCardBg).padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No saved configs yet.\nTap \"Save config\" to store the current setup and results, or import a JSON file.",
                        color = STextMuted, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = maxListHeight),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(configs, key = { it.id }) { c -> SavedConfigCard(c, onLoad, onDelete, onShare) }
                }
            }
        }
    }
}

@Composable
private fun SavedConfigCard(
    c: SavedJesdConfig,
    onLoad: (SavedJesdConfig) -> Unit,
    onDelete: (SavedJesdConfig) -> Unit,
    onShare: (SavedJesdConfig) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SCardBg)
            .clickable { onLoad(c) }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.name, color = STextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { onDelete(c) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete ${c.name}", tint = STextMuted,
                    modifier = Modifier.size(20.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.clip(RoundedCornerShape(50)).background(SGreenSoft).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Text(c.mode.badge, color = SGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(formatSavedAt(c.savedAtEpochMs), color = STextMuted, fontSize = 12.sp)
        }
        Text(
            "L=${c.inputs.l}, M=${c.inputs.m}, F=${c.inputs.f}, S=${c.inputs.s}, N=${c.inputs.n}, Fs=${c.inputs.fs} MSPS",
            color = STextMain, fontSize = 13.sp
        )
        // Configs saved/imported before invalid N' became a hard error may hold results that are no
        // longer valid; never show those stored N' / lane rates. Loading still works and shows the error card.
        val invalid = JesdCalculator.calculate(c.inputs, c.mode) as? JesdResult.Error
        if (invalid == null) {
            Text(
                "Lane: " + JesdCalculator.formatGbps(c.laneRateGbps) + " · Agg: " +
                    JesdCalculator.formatGbps(c.aggregateLaneRateGbps) + " · N': " + JesdCalculator.formatNPrime(c.nPrime),
                color = STextMain, fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
        } else {
            Text("⚠ " + invalid.title + " — no valid results", color = SError, fontSize = 13.sp,
                fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onShare(c) }, enabled = invalid == null) {
                val shareColor = if (invalid == null) SGreen else STextMuted
                Icon(Icons.Filled.Share, contentDescription = "Share " + c.name, tint = shareColor,
                    modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", color = shareColor, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = { onLoad(c) }) { Text("Load", color = SGreen, fontWeight = FontWeight.SemiBold) }
        }
    }
}
