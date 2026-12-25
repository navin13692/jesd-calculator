package com.navin.jesdcalculator

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/** Renders share images with Canvas and launches the Android share sheet through FileProvider. */
object JesdShareHelper {
    private const val WIDTH = 1080
    private const val PAD = 48f
    private const val CARD_PAD = 48f
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    private val bg = Color.parseColor("#F7F8FA")
    private val white = Color.WHITE
    private val border = Color.parseColor("#E3E6EA")
    private val shadow = Color.parseColor("#14000000")
    private val pillBg = Color.parseColor("#F3F4F2")
    private val pillBorder = Color.parseColor("#DDE1DD")
    private val green = Color.parseColor("#1B7A3E")
    private val greenSoft = Color.parseColor("#E3F3E8")
    private val textMain = Color.parseColor("#1A1C1A")
    private val textMuted = Color.parseColor("#6B716C")
    private val amberBg = Color.parseColor("#FFF4D6")
    private val amberText = Color.parseColor("#7A5300")
    private val divider = Color.parseColor("#E1E4E1")
    private val resultsBg = Color.parseColor("#F1F3F1")

    private fun paint(color: Int, size: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = align
        }

    private fun ellipsize(text: String, p: Paint, maxWidth: Float): String {
        if (p.measureText(text) <= maxWidth) return text
        var t = text
        while (t.isNotEmpty() && p.measureText("$t…") > maxWidth) t = t.dropLast(1)
        return "$t…"
    }

    private fun card(c: Canvas, r: RectF, fill: Int = white) {
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shadow }
        c.drawRoundRect(RectF(r.left, r.top + 4f, r.right, r.bottom + 6f), 48f, 48f, sh)
        c.drawRoundRect(r, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill })
        c.drawRoundRect(r, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = border; style = Paint.Style.STROKE; strokeWidth = 2f
        })
    }

    private fun baseline(centerY: Float, p: Paint) = centerY - (p.ascent() + p.descent()) / 2f

    /** Draws the styled summary card. Height grows with content (e.g. warnings). */
    fun renderBitmap(s: ShareSnapshot): Bitmap {
        val contentW = WIDTH - 2 * PAD
        val innerW = contentW - 2 * CARD_PAD

        // Layout measurements
        val headerH = 150f
        val paramsTitleH = 80f
        val pillLabelH = 44f
        val pillH = 104f
        val pillRowGap = 30f
        val paramsH = CARD_PAD + paramsTitleH + 3 * (pillLabelH + pillH) + 2 * pillRowGap + CARD_PAD
        val warnH = 84f
        val resultsH = CARD_PAD + 56f /*section label*/ + 70f /*N' row*/ + 30f + 44f /*LANE RATE label*/ +
            130f /*big value*/ + 40f + 64f + 64f + (if (s.warnings.isEmpty()) 0f else 24f + warnH * s.warnings.size) + CARD_PAD
        val footerH = 110f
        val gap = 40f
        val height = (PAD + headerH + gap + paramsH + gap + resultsH + footerH + PAD / 2).toInt()

        val bmp = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bg)

        // ---- Header ----
        var y = PAD
        val titleP = paint(textMain, 64f, bold = true)
        val badgeP = paint(green, 34f, bold = true)
        val badgeText = s.mode.badge
        val badgeW = badgeP.measureText(badgeText) + 56f
        val badgeH = 72f
        val headerMid = y + headerH / 2f
        val badgeRect = RectF(WIDTH - PAD - badgeW, headerMid - badgeH / 2f, WIDTH - PAD, headerMid + badgeH / 2f)
        c.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = greenSoft })
        c.drawText(badgeText, badgeRect.centerX(), baseline(headerMid, badgeP),
            Paint(badgeP).apply { textAlign = Paint.Align.CENTER })
        val title = ellipsize(s.title, titleP, contentW - badgeW - 32f)
        c.drawText(title, PAD, baseline(headerMid - if (s.isSavedConfig) 18f else 0f, titleP), titleP)
        if (s.isSavedConfig) {
            val sub = paint(textMuted, 34f)
            c.drawText("JESD Calculator · saved config", PAD, baseline(headerMid + 44f, sub), sub)
        }
        y += headerH + gap

        // ---- LMFSN parameters ----
        val paramsRect = RectF(PAD, y, WIDTH - PAD, y + paramsH)
        card(c, paramsRect)
        var cy = y + CARD_PAD
        c.drawText("LMFSN parameters", PAD + CARD_PAD, cy - titleP.ascent() - 8f, paint(textMain, 52f, bold = true))
        cy += paramsTitleH
        val colGap = 32f
        val colW = (innerW - colGap) / 2f
        val fields = listOf(
            "L – Lanes" to s.inputs.l, "M – Converters" to s.inputs.m,
            "F – Octets/frame/lane" to s.inputs.f, "S – Samples/frame" to s.inputs.s,
            "N – Resolution (bits)" to s.inputs.n, "Fs – Sampling (MSPS)" to s.inputs.fs,
        )
        val labelP = paint(textMuted, 32f)
        val valueP = paint(textMain, 46f, bold = true)
        for (row in 0 until 3) {
            for (col in 0 until 2) {
                val (label, value) = fields[row * 2 + col]
                val x = PAD + CARD_PAD + col * (colW + colGap)
                c.drawText(label, x + 8f, cy - labelP.ascent(), labelP)
                val pill = RectF(x, cy + pillLabelH, x + colW, cy + pillLabelH + pillH)
                c.drawRoundRect(pill, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBg })
                c.drawRoundRect(pill, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = pillBorder; style = Paint.Style.STROKE; strokeWidth = 2f
                })
                c.drawText(ellipsize(value, valueP, colW - 80f), x + 44f, baseline(pill.centerY(), valueP), valueP)
            }
            cy += pillLabelH + pillH + if (row < 2) pillRowGap else 0f
        }
        y += paramsH + gap

        // ---- Calculated results ----
        val resRect = RectF(PAD, y, WIDTH - PAD, y + resultsH)
        card(c, resRect, resultsBg)
        cy = y + CARD_PAD
        val left = PAD + CARD_PAD
        val right = WIDTH - PAD - CARD_PAD
        val sectionP = paint(textMuted, 34f, bold = true).apply { letterSpacing = 0.06f }
        c.drawText("CALCULATED RESULTS", left, cy - sectionP.ascent(), sectionP)
        cy += 56f
        val rowLabelP = paint(textMain, 42f)
        val rowValueP = paint(textMain, 46f, bold = true, align = Paint.Align.RIGHT)
        c.drawText("N' – Transmitted bits/sample", left, baseline(cy + 35f, rowLabelP), rowLabelP)
        c.drawText(JesdCalculator.formatNPrime(s.nPrime), right, baseline(cy + 35f, rowValueP), rowValueP)
        cy += 70f + 6f
        c.drawRect(left, cy, right, cy + 2f, Paint().apply { color = divider })
        cy += 24f
        val laneLabelP = paint(textMuted, 34f, bold = true).apply { letterSpacing = 0.1f }
        c.drawText("LANE RATE", left, cy - laneLabelP.ascent(), laneLabelP)
        cy += 44f
        val bigP = paint(green, 112f, bold = true)
        c.drawText(JesdCalculator.formatGbps(s.laneRateGbps), left, cy - bigP.ascent(), bigP)
        cy += 130f
        c.drawText(s.mode.encodingName + " encoding (" + s.mode.factorText + ")", left,
            cy - paint(textMuted, 32f).ascent() - 8f, paint(textMuted, 32f))
        cy += 40f
        c.drawText("Payload per lane", left, baseline(cy + 32f, rowLabelP), rowLabelP)
        c.drawText(JesdCalculator.formatGbps(s.payloadPerLaneGbps), right, baseline(cy + 32f, rowValueP), rowValueP)
        cy += 64f
        c.drawText("Aggregate lane rate", left, baseline(cy + 32f, rowLabelP), rowLabelP)
        c.drawText(JesdCalculator.formatGbps(s.aggregateLaneRateGbps), right, baseline(cy + 32f, rowValueP), rowValueP)
        cy += 64f
        if (s.warnings.isNotEmpty()) {
            cy += 24f
            val warnP = paint(amberText, 36f)
            for (w in s.warnings) {
                val wr = RectF(left, cy, right, cy + warnH - 12f)
                c.drawRoundRect(wr, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = amberBg })
                c.drawText(w, left + 32f, baseline(wr.centerY(), warnP), warnP)
                cy += warnH
            }
        }
        y += resultsH

        // ---- Footer ----
        val footP = paint(textMuted, 32f)
        val footY = baseline(y + footerH / 2f, footP)
        c.drawText("JESD204 (204B / 204C)", PAD + 8f, footY, footP)
        val dateP = paint(textMuted, 32f, align = Paint.Align.RIGHT)
        val dateText = (if (s.isSavedConfig) "Saved " + ShareSnapshot.displayTimestamp(s.config.savedAtEpochMs) + " · Shared "
            else "Generated ") + ShareSnapshot.displayTimestamp(s.timestampMs)
        c.drawText(dateText, WIDTH - PAD - 8f, footY, dateP)
        return bmp
    }

    private fun sharedDir(context: Context): File {
        val dir = File(context.cacheDir, "shared")
        dir.mkdirs()
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { f -> if (now - f.lastModified() > MAX_AGE_MS) f.delete() }
        return dir
    }

    private fun shareFile(context: Context, file: File, mime: String, subject: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TITLE, subject)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareJpeg(context: Context, s: ShareSnapshot) {
        val dir = sharedDir(context)
        val file = File(dir, ShareSnapshot.jpegFileName(s.timestampMs))
        val bmp = renderBitmap(s)
        try {
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } finally {
            bmp.recycle()
        }
        shareFile(context, file, "image/jpeg", s.subject, "Share as JPEG image")
    }

    fun shareJson(context: Context, s: ShareSnapshot) {
        val dir = sharedDir(context)
        val file = File(dir, ShareSnapshot.jsonFileName(s.timestampMs))
        file.writeText(ShareSnapshot.jsonPayload(s), Charsets.UTF_8)
        shareFile(context, file, "application/json", s.subject, "Share as JSON file")
    }
}
