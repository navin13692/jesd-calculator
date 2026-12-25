package com.navin.jesdcalculator

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val MTextMain = Color(0xFF1A1C1A)
private val MTextMuted = Color(0xFF6B716C)
private val MGreen = Color(0xFF1B7A3E)
private val MGreenSoft = Color(0xFFE3F3E8)
private val MGrid = Color(0xFFE1E4E1)
private val MHeaderBg = Color(0xFFF1F3F1)
private val MAmberBg = Color(0xFFFFF4D6)
private val MAmberText = Color(0xFF7A5300)
private val TailBg = Color(0xFFE6E8EA)
private val TailFg = Color(0xFF5A6066)

/** Pastel background + crisp text colour per converter, cycled. */
private val ConverterPalette = listOf(
    Color(0xFFDCEBFF) to Color(0xFF0B4A9E),
    Color(0xFFDDF3E4) to Color(0xFF1B6B38),
    Color(0xFFFFE8CC) to Color(0xFF8A4B00),
    Color(0xFFF0E1FA) to Color(0xFF6A2C91),
    Color(0xFFFFE0E6) to Color(0xFFA3264A),
    Color(0xFFD8F3F5) to Color(0xFF0C6670),
    Color(0xFFFFF4C2) to Color(0xFF7A5B00),
    Color(0xFFE4E7FF) to Color(0xFF33399E),
    Color(0xFFE8F5C8) to Color(0xFF4C6B00),
    Color(0xFFFBE0D2) to Color(0xFF8C3A12),
)

private fun convColors(i: Int) = ConverterPalette[i % ConverterPalette.size]

private val CellWidth = 132.dp
private val RowHeight = 64.dp
private val LaneColWidth = 42.dp
private val HeaderHeight = 34.dp

@Composable
fun JesdMappingTab(
    inputs: JesdInputs,
    mode: JesdMode,
    calc: JesdResult,
    stale: Boolean,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            "JESD204 transport-layer frame mapping for the last computed parameters.",
            color = MTextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp)
        )
        if (calc is JesdResult.Error) {
            InvalidCard("The current parameters are invalid:\n" + calc.messages.joinToString("\n"))
            return@Column
        }
        val ok = calc as JesdResult.Ok
        when (val mapping = JesdFrameMapper.map(inputs)) {
            is FrameMappingResult.InvalidMapping -> {
                SummaryStrip(inputs, mode, ok, null)
                InvalidCard(mapping.reason)
            }
            is FrameMappingResult.ValidMapping -> {
                SummaryStrip(inputs, mode, ok, mapping)
                MappingTable(mapping)
                Legend(mapping)
            }
        }
    }
}

@Composable
private fun NoteBanner(text: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MAmberBg).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(text, color = MAmberText, fontSize = 13.sp)
    }
}

@Composable
private fun InvalidCard(reason: String) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mapping not available", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MTextMain)
            Text(reason, color = MTextMuted, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun Pill(text: String, bg: Color, fg: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ParamChip(label: String, value: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFF3F4F2)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label + " ", color = MTextMuted, fontSize = 12.sp)
        Text(value, color = MTextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SummaryStrip(inputs: JesdInputs, mode: JesdMode, calc: JesdResult.Ok, mapping: FrameMappingResult.ValidMapping?) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Frame mapping", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MTextMain,
                    modifier = Modifier.weight(1f))
                Pill(mode.badge, MGreenSoft, MGreen)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ParamChip("L", inputs.l.trim())
                ParamChip("M", inputs.m.trim())
                ParamChip("F", inputs.f.trim())
                ParamChip("S", inputs.s.trim())
                ParamChip("N", inputs.n.trim())
                ParamChip("N'", JesdCalculator.formatNPrime(calc.nPrime))
                if (mapping != null) {
                    Pill("HD = " + mapping.hd, if (mapping.hd == 1) MAmberBg else MGreenSoft,
                        if (mapping.hd == 1) MAmberText else MGreen)
                    if (mapping.tailBits > 0) Pill("T = " + mapping.tailBits, TailBg, TailFg)
                }
            }
        }
    }
}

@Composable
private fun MappingTable(mapping: FrameMappingResult.ValidMapping) {
    var selected by remember(mapping) { mutableStateOf<MappingOctet?>(null) }
    // One shared horizontal scroll state keeps the octet header and every lane row in sync,
    // while the lane-label column stays pinned on the left.
    val hScroll = rememberScrollState()

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, MGrid, RoundedCornerShape(12.dp))
            ) {
                // Header row
                Row(Modifier.fillMaxWidth().height(HeaderHeight)) {
                    Box(Modifier.width(LaneColWidth).fillMaxHeight().background(MHeaderBg), contentAlignment = Alignment.Center) {
                        Text("Lane", fontSize = 11.sp, color = MTextMuted, fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
                        repeat(mapping.f) { o ->
                            Box(
                                Modifier.width(CellWidth).fillMaxHeight().background(MHeaderBg)
                                    .border(0.5.dp, MGrid),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Octet " + o, fontSize = 12.sp, color = MTextMain, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                mapping.lanes.forEach { lane ->
                    HorizontalDivider(color = MGrid)
                    Row(Modifier.fillMaxWidth().height(RowHeight)) {
                        Box(
                            Modifier.width(LaneColWidth).fillMaxHeight().background(MHeaderBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("L" + lane.lane, fontSize = 13.sp, color = MTextMain, fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
                            lane.octets.forEach { oct ->
                                OctetCellView(oct, Modifier.width(CellWidth).fillMaxHeight()) { selected = oct }
                            }
                        }
                    }
                }
            }
            Text("Tap a cell to see its bit-by-bit breakdown. Scroll sideways for more octets.",
                color = MTextMuted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }

    selected?.let { oct -> OctetDetailDialog(oct) { selected = null } }
}

@Composable
private fun OctetCellView(oct: MappingOctet, modifier: Modifier, onClick: () -> Unit) {
    // Segments side by side, MSB on the left, each slice as wide as its share of the 8 bits.
    Row(
        modifier
            .border(0.5.dp, MGrid)
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(if (oct.segments.size > 1) 2.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        oct.segments.forEach { seg ->
            val (bg, fg) = if (seg.isTail) TailBg to TailFg else convColors(seg.converterIndex)
            val narrow = seg.bitCount <= 2
            Column(
                Modifier.weight(seg.bitCount.coerceAtLeast(1).toFloat()).fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp)).background(bg)
                    .padding(horizontal = if (narrow) 1.dp else 3.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (!narrow) {
                    Text(
                        if (seg.isTail) "T" else seg.chipTitle, color = fg,
                        fontSize = if (seg.bitCount <= 3) 10.sp else 12.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                Text(
                    seg.rangeText, color = fg,
                    fontSize = if (narrow) 9.sp else if (seg.bitCount <= 3) 10.sp else 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun OctetDetailDialog(oct: MappingOctet, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        title = { Text("Lane " + oct.lane + " · Octet " + oct.octet, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                oct.bits.forEach { b ->
                    val (bg, fg) = if (b.isTail) TailBg to TailFg else convColors(b.converterIndex)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Bit " + b.octetBit, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(52.dp))
                        Text(b.label, color = fg, fontSize = 13.sp)
                        if (b.octetBit == 7 || b.octetBit == 0) {
                            Spacer(Modifier.weight(1f))
                            Text(if (b.octetBit == 7) "MSB" else "LSB", color = fg, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = MGreen) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(mapping: FrameMappingResult.ValidMapping) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Legend", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MTextMain)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until mapping.m) {
                    val (bg, fg) = convColors(c)
                    Pill("M" + c, bg, fg)
                }
                if (mapping.tailBits > 0) Pill("T = Tail bits", TailBg, TailFg)
            }
            Text(
                "Each slice shows converter M, sample S and the bit range [MSB:LSB] of that sample carried in the octet. " +
                    "Segments run left to right (MSB → LSB) within each octet and across octets in a lane, like a serial bitstream." +
                    if (mapping.hd == 1) " HD = 1: at least one sample crosses a lane boundary." else "",
                color = MTextMuted, fontSize = 12.sp, lineHeight = 16.sp
            )
        }
    }
}

/** Dedicated Mapping page: header with Back, title and Save image, then the mapping content. */
@Composable
fun JesdMappingPage(
    inputs: JesdInputs,
    mode: JesdMode,
    calc: JesdResult,
    stale: Boolean,
    onBack: () -> Unit,
    onShareImage: (FrameMappingResult.ValidMapping) -> Unit,
) {
    val mapping = if (calc is JesdResult.Ok) JesdFrameMapper.map(inputs) as? FrameMappingResult.ValidMapping else null
    Column(Modifier.fillMaxSize().background(Color(0xFFF7F8F6)).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onBack).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MTextMain,
                    modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(4.dp))
                Text("Back", color = MTextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Text("Frame Mapping", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = MTextMain,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            val enabled = mapping != null
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (enabled) MGreenSoft else Color(0xFFE9ECE9))
                    .clickable(enabled = enabled) { mapping?.let(onShareImage) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, tint = if (enabled) MGreen else MTextMuted,
                    modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", color = if (enabled) MGreen else MTextMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        HorizontalDivider(color = Color(0xFFE1E4E1))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            JesdMappingTab(inputs = inputs, mode = mode, calc = calc, stale = stale)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Grid/table glyph for the "JESD Frame Mapping" button. */
@Composable
fun TableIcon(color: Color) {
    Box(
        Modifier.size(18.dp).border(1.6.dp, color, RoundedCornerShape(3.dp))
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f).background(color.copy(alpha = 0.35f)))
            Box(Modifier.fillMaxWidth().height(1.4.dp).background(color))
            Box(Modifier.fillMaxWidth().weight(1f))
            Box(Modifier.fillMaxWidth().height(1.4.dp).background(color))
            Box(Modifier.fillMaxWidth().weight(1f))
        }
        Row(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(1.4.dp).fillMaxHeight().background(color))
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(1.4.dp).fillMaxHeight().background(color))
            Spacer(Modifier.weight(1f))
        }
    }
}
