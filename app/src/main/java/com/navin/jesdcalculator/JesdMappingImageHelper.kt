package com.navin.jesdcalculator

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Pure-Kotlin naming and layout math for the shared mapping JPEG (unit-testable on the JVM). */
object MappingImageLayout {
    const val LANE_COL_W = 110
    const val MIN_OCTET_COL_W = 220
    const val MAX_OCTET_COL_W = 240
    const val PAD = 40
    const val HEADER_H = 120
    const val SUMMARY_H = 110
    const val TABLE_HEADER_H = 64
    /** Height of the single horizontal slice row inside each cell. */
    const val SEGMENT_H = 76
    const val CELL_PAD = 10
    /** Uniform, compact row height: segments sit side by side, so rows never grow with splits. */
    const val ROW_H = SEGMENT_H + CELL_PAD * 2
    const val SLICE_GAP = 3
    const val LEGEND_TITLE_H = 50
    const val LEGEND_CHIP_H = 52
    const val LEGEND_CHIP_W = 120
    const val FOOTER_H = 70
    const val MAX_DIMENSION = 8192
    const val MAX_PIXELS = 32_000_000L
    fun fileName(epochMs: Long): String =
        "jesd-mapping-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(epochMs)) + ".jpg"

    /**
     * Widths of side-by-side slices inside one octet, proportional to bit count
     * (bitCount / 8 of the inner width), laid out left (MSB) to right (LSB).
     */
    fun segmentWidths(bitCounts: List<Int>, innerWidth: Float): List<Float> =
        bitCounts.map { it.coerceAtLeast(0) / 8f * innerWidth }

    data class Layout(
        val width: Int,
        val height: Int,
        val octetColW: Int,
        val rowHeights: List<Int>,
        val legendRows: Int,
        /** Downscale factor (<= 1) applied when drawing, so huge tables stay within bitmap limits. */
        val scale: Float,
    ) {
        val pixelWidth: Int get() = max(1, (width * scale).toInt())
        val pixelHeight: Int get() = max(1, (height * scale).toInt())
    }


    /**
     * Computes the logical canvas size for an L x F table.
     * [segmentsPerRow] = max number of stacked segments in any cell of that lane row.
     */
    fun compute(l: Int, f: Int, m: Int, hasTail: Boolean): Layout {
        val lanes = max(1, l)
        val octets = max(1, f)
        // Wider columns for few octets so small tables still look generous; never below the minimum.
        val colW = if (octets <= 4) MAX_OCTET_COL_W else MIN_OCTET_COL_W
        val width = PAD * 2 + LANE_COL_W + octets * colW
        val rows = List(lanes) { ROW_H }
        val legendItems = max(1, m) + if (hasTail) 1 else 0
        val perRow = max(1, (width - PAD * 2) / LEGEND_CHIP_W)
        val legendRows = ceil(legendItems.toDouble() / perRow).toInt()
        val height = PAD + HEADER_H + SUMMARY_H + TABLE_HEADER_H + rows.sum() +
            30 + LEGEND_TITLE_H + legendRows * LEGEND_CHIP_H + FOOTER_H + PAD
        var scale = 1f
        if (width > MAX_DIMENSION) scale = min(scale, MAX_DIMENSION.toFloat() / width)
        if (height > MAX_DIMENSION) scale = min(scale, MAX_DIMENSION.toFloat() / height)
        val px = width.toLong() * height.toLong()
        if (px > MAX_PIXELS) scale = min(scale, Math.sqrt(MAX_PIXELS.toDouble() / px).toFloat())
        return Layout(width, height, colW, rows, legendRows, scale)
    }

    fun compute(mapping: FrameMappingResult.ValidMapping): Layout = compute(
        mapping.l, mapping.f, mapping.m, mapping.tailBits > 0)
}

/** Renders the full mapping table to a bitmap and shares it as a JPEG through the existing FileProvider. */
object JesdMappingImageHelper {
    private val bg = Color.parseColor("#F7F8F6")
    private val white = Color.WHITE
    private val grid = Color.parseColor("#D5DAD6")
    private val headerBg = Color.parseColor("#EEF1EE")
    private val green = Color.parseColor("#1B7A3E")
    private val greenSoft = Color.parseColor("#E3F3E8")
    private val textMain = Color.parseColor("#1A1C1A")
    private val textMuted = Color.parseColor("#6B716C")
    private val amberBg = Color.parseColor("#FFF4D6")
    private val amberText = Color.parseColor("#7A5300")
    private val tailBg = Color.parseColor("#E6E8EA")
    private val tailFg = Color.parseColor("#5A6066")
    private val chipBg = Color.parseColor("#F3F4F2")

    private val palette = listOf(
        "#DCEBFF" to "#0B4A9E", "#DDF3E4" to "#1B6B38", "#FFE8CC" to "#8A4B00", "#F0E1FA" to "#6A2C91",
        "#FFE0E6" to "#A3264A", "#D8F3F5" to "#0C6670", "#FFF4C2" to "#7A5B00", "#E4E7FF" to "#33399E",
        "#E8F5C8" to "#4C6B00", "#FBE0D2" to "#8C3A12",
    ).map { Color.parseColor(it.first) to Color.parseColor(it.second) }

    private fun colors(seg: OctetSegment) = if (seg.isTail) tailBg to tailFg else palette[seg.converterIndex % palette.size]
    private fun convColors(i: Int) = palette[i % palette.size]

    private fun paint(color: Int, size: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            textAlign = align
        }

    private fun fit(text: String, p: Paint, maxW: Float): String {
        if (p.measureText(text) <= maxW) return text
        var t = text
        while (t.isNotEmpty() && p.measureText("$t…") > maxW) t = t.dropLast(1)
        return if (t.isEmpty()) "" else "$t…"
    }

    private fun baseline(cy: Float, p: Paint) = cy - (p.ascent() + p.descent()) / 2f

    private fun pill(c: Canvas, text: String, right: Float, cy: Float, bgc: Int, fgc: Int, size: Float = 30f): Float {
        val p = paint(fgc, size, bold = true)
        val w = p.measureText(text) + 44f
        val h = size + 26f
        val r = RectF(right - w, cy - h / 2f, right, cy + h / 2f)
        c.drawRoundRect(r, h / 2f, h / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgc })
        c.drawText(text, r.centerX(), baseline(cy, p), Paint(p).apply { textAlign = Paint.Align.CENTER })
        return w
    }

    fun render(mapping: FrameMappingResult.ValidMapping, mode: JesdMode, epochMs: Long = System.currentTimeMillis()): Bitmap {
        val lay = MappingImageLayout.compute(mapping)
        val bmp = Bitmap.createBitmap(lay.pixelWidth, lay.pixelHeight, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bg)
        c.scale(lay.scale, lay.scale)
        val pad = MappingImageLayout.PAD.toFloat()
        val w = lay.width.toFloat()
        var y = pad

        // Header
        val titleP = paint(textMain, 60f, bold = true)
        c.drawText("JESD Frame Mapping", pad, baseline(y + MappingImageLayout.HEADER_H / 2f, titleP), titleP)
        pill(c, mode.badge, w - pad, y + MappingImageLayout.HEADER_H / 2f, greenSoft, green, 32f)
        y += MappingImageLayout.HEADER_H

        // Summary strip
        val strip = RectF(pad, y, w - pad, y + MappingImageLayout.SUMMARY_H - 20f)
        c.drawRoundRect(strip, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white })
        c.drawRoundRect(strip, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = grid; style = Paint.Style.STROKE; strokeWidth = 2f })
        var x = pad + 28f
        val cyS = strip.centerY()
        val params = listOf("L" to mapping.l, "M" to mapping.m, "F" to mapping.f, "S" to mapping.s, "N" to mapping.n, "N'" to mapping.nPrime)
        val labP = paint(textMuted, 30f)
        val valP = paint(textMain, 34f, bold = true)
        for ((k, v) in params) {
            val text = "$k $v"
            val cw = labP.measureText("$k ") + valP.measureText("$v") + 40f
            val r = RectF(x, cyS - 30f, x + cw, cyS + 30f)
            c.drawRoundRect(r, 30f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = chipBg })
            c.drawText("$k ", r.left + 20f, baseline(cyS, labP), labP)
            c.drawText("$v", r.left + 20f + labP.measureText("$k "), baseline(cyS, valP), valP)
            x += cw + 12f
        }
        var rx = w - pad - 28f
        if (mapping.tailBits > 0) {
            rx -= pill(c, "T = " + mapping.tailBits, rx, cyS, tailBg, tailFg) + 12f
        }
        pill(c, "HD = " + mapping.hd, rx, cyS, if (mapping.hd == 1) amberBg else greenSoft, if (mapping.hd == 1) amberText else green)
        y += MappingImageLayout.SUMMARY_H

        // Table
        val laneW = MappingImageLayout.LANE_COL_W.toFloat()
        val colW = lay.octetColW.toFloat()
        val tableLeft = pad
        val tableRight = pad + laneW + mapping.f * colW
        val gridPaint = Paint().apply { color = grid; strokeWidth = 2f }
        val headP = paint(textMain, 30f, bold = true, align = Paint.Align.CENTER)
        val tableTop = y
        c.drawRect(tableLeft, y, tableRight, y + MappingImageLayout.TABLE_HEADER_H, Paint().apply { color = headerBg })
        c.drawText("Lane", tableLeft + laneW / 2f, baseline(y + MappingImageLayout.TABLE_HEADER_H / 2f, headP), headP)
        for (o in 0 until mapping.f) {
            val cx = tableLeft + laneW + o * colW + colW / 2f
            c.drawText("Octet " + o, cx, baseline(y + MappingImageLayout.TABLE_HEADER_H / 2f, headP), headP)
        }
        y += MappingImageLayout.TABLE_HEADER_H

        val laneP = paint(textMain, 34f, bold = true, align = Paint.Align.CENTER)
        mapping.lanes.forEachIndexed { li, lane ->
            val rh = lay.rowHeights[li].toFloat()
            c.drawRect(tableLeft, y, tableLeft + laneW, y + rh, Paint().apply { color = headerBg })
            c.drawText("L" + lane.lane, tableLeft + laneW / 2f, baseline(y + rh / 2f, laneP), laneP)
            lane.octets.forEachIndexed { oi, oct ->
                val cl = tableLeft + laneW + oi * colW
                val inner = colW - 2 * MappingImageLayout.CELL_PAD
                val widths = MappingImageLayout.segmentWidths(oct.segments.map { it.bitCount }, inner)
                val top = y + MappingImageLayout.CELL_PAD
                val bottom = y + rh - MappingImageLayout.CELL_PAD
                var sx = cl + MappingImageLayout.CELL_PAD
                oct.segments.forEachIndexed { si, seg ->
                    val (bgc, fgc) = colors(seg)
                    val sw = widths[si]
                    val gap = if (oct.segments.size > 1) MappingImageLayout.SLICE_GAP / 2f else 0f
                    val r = RectF(sx + gap, top, sx + sw - gap, bottom)
                    c.drawRoundRect(r, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgc })
                    // Shrink text for narrow slices (1-2 bits) and clip to the slice so nothing spills over.
                    val scale = when {
                        seg.bitCount >= 4 -> 1f
                        seg.bitCount == 3 -> 0.85f
                        seg.bitCount == 2 -> 0.7f
                        else -> 0.6f
                    }
                    val title = if (seg.isTail) "T" else seg.chipTitle
                    val range = seg.rangeText
                    c.save()
                    c.clipRect(r)
                    if (sw * scale >= 34f || seg.bitCount >= 3) {
                        val t1 = paint(fgc, 28f * scale, bold = true, align = Paint.Align.CENTER)
                        val t2 = paint(fgc, 26f * scale, align = Paint.Align.CENTER)
                        c.drawText(fit(title, t1, r.width() - 4f), r.centerX(), baseline(r.centerY() - 15f, t1), t1)
                        c.drawText(fit(range, t2, r.width() - 4f), r.centerX(), baseline(r.centerY() + 16f, t2), t2)
                    } else {
                        // Very narrow slice: show just the bit range, rotated vertically.
                        val t2 = paint(fgc, 20f, bold = true, align = Paint.Align.CENTER)
                        c.save()
                        c.rotate(-90f, r.centerX(), r.centerY())
                        c.drawText(range, r.centerX(), baseline(r.centerY(), t2), t2)
                        c.restore()
                    }
                    c.restore()
                    sx += sw
                }
            }
            y += rh
        }
        // grid lines
        var gy = tableTop
        c.drawLine(tableLeft, gy, tableRight, gy, gridPaint)
        gy += MappingImageLayout.TABLE_HEADER_H
        c.drawLine(tableLeft, gy, tableRight, gy, gridPaint)
        for (rh in lay.rowHeights) { gy += rh; c.drawLine(tableLeft, gy, tableRight, gy, gridPaint) }
        val tableBottom = y
        c.drawLine(tableLeft, tableTop, tableLeft, tableBottom, gridPaint)
        c.drawLine(tableLeft + laneW, tableTop, tableLeft + laneW, tableBottom, gridPaint)
        for (o in 1..mapping.f) {
            val gx = tableLeft + laneW + o * colW
            c.drawLine(gx, tableTop, gx, tableBottom, gridPaint)
        }
        y += 30f

        // Legend
        val legTitle = paint(textMain, 34f, bold = true)
        c.drawText("Legend", pad, y - legTitle.ascent(), legTitle)
        y += MappingImageLayout.LEGEND_TITLE_H
        val items = (0 until mapping.m).map { "M" + it to convColors(it) } +
            (if (mapping.tailBits > 0) listOf("T = Tail bits" to (tailBg to tailFg)) else emptyList())
        val chipW = MappingImageLayout.LEGEND_CHIP_W.toFloat()
        val perRow = max(1, ((w - 2 * pad) / chipW).toInt())
        items.forEachIndexed { i, (label, col) ->
            val row = i / perRow
            val colIdx = i % perRow
            val lx = pad + colIdx * chipW
            val lcy = y + row * MappingImageLayout.LEGEND_CHIP_H + MappingImageLayout.LEGEND_CHIP_H / 2f
            val p = paint(col.second, 28f, bold = true, align = Paint.Align.CENTER)
            val cw = max(80f, p.measureText(label) + 36f)
            val r = RectF(lx, lcy - 22f, lx + cw, lcy + 22f)
            c.drawRoundRect(r, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col.first })
            c.drawText(label, r.centerX(), baseline(lcy, p), p)
        }
        y += lay.legendRows * MappingImageLayout.LEGEND_CHIP_H

        // Footer
        val footP = paint(textMuted, 28f)
        val fy = baseline(y + MappingImageLayout.FOOTER_H / 2f, footP)
        c.drawText("JESD204 (204B / 204C) · MSB-first packing", pad, fy, footP)
        val dateP = paint(textMuted, 28f, align = Paint.Align.RIGHT)
        c.drawText(SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(epochMs)), w - pad, fy, dateP)
        return bmp
    }

    /** Writes the mapping as JPEG (quality 92) to cacheDir/shared and opens the share sheet. */
    fun shareJpeg(context: Context, mapping: FrameMappingResult.ValidMapping, mode: JesdMode,
                  epochMs: Long = System.currentTimeMillis()) {
        val dir = File(context.cacheDir, "shared")
        dir.mkdirs()
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { f -> if (now - f.lastModified() > 24L * 60 * 60 * 1000) f.delete() }
        val file = File(dir, MappingImageLayout.fileName(epochMs))
        val bmp = render(mapping, mode, epochMs)
        try {
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } finally {
            bmp.recycle()
        }
        val subject = "JESD Frame Mapping · " + mode.badge + " · L" + mapping.l + " M" + mapping.m +
            " F" + mapping.f + " S" + mapping.s + " N" + mapping.n
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TITLE, subject)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share mapping image").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
