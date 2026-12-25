package com.navin.jesdcalculator

import android.net.Uri
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFFF7F8F6)
private val CardWhite = Color(0xFFFFFFFF)
private val ResultsBg = Color(0xFFF1F3F1)
private val Green = Color(0xFF1B7A3E)
private val GreenSoft = Color(0xFFE3F3E8)
private val FieldBg = Color(0xFFF3F4F2)
private val FieldBorder = Color(0xFFDDE1DD)
private val TextMain = Color(0xFF1A1C1A)
private val TextMuted = Color(0xFF6B716C)
private val AmberBg = Color(0xFFFFF4D6)
private val AmberText = Color(0xFF7A5300)
private val ErrorBg = Color(0xFFFDECEA)
private val ErrorText = Color(0xFFB3261E)
private val ErrorStrong = Color(0xFFC1121F)
private val ErrorCardBg = Color(0xFFFDE2DF)
private val ErrorBody = Color(0xFF5C0A10)

class MainActivity : ComponentActivity() {
    /** JSON file URI received from "Open with" / "Share", waiting to be imported. */
    private val pendingJsonUri = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only consume the launch intent on a fresh start, not after rotation / recreation.
        if (savedInstanceState == null) pendingJsonUri.value = IncomingJsonImport.uriFromIntent(intent)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Green, background = Bg, surface = CardWhite, onBackground = TextMain
                )
            ) {
                JesdScreen(
                    incomingJsonUri = pendingJsonUri.value,
                    onIncomingJsonHandled = { pendingJsonUri.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        IncomingJsonImport.uriFromIntent(intent)?.let { pendingJsonUri.value = it }
    }
}

@Composable
fun JesdScreen(
    incomingJsonUri: Uri? = null,
    onIncomingJsonHandled: () -> Unit = {},
) {
    // Draft = what the user is editing. Applied = what was last computed.
    var dL by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.l) }
    var dM by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.m) }
    var dF by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.f) }
    var dS by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.s) }
    var dNp by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.nPrime) }
    var dFs by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.fs) }
    var dMode by rememberSaveable { mutableStateOf(JesdMode.JESD204C_64B66B.name) }

    var aL by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.l) }
    var aM by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.m) }
    var aF by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.f) }
    var aS by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.s) }
    var aNp by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.nPrime) }
    var aFs by rememberSaveable { mutableStateOf(JesdInputs.DEFAULT.fs) }
    var aMode by rememberSaveable { mutableStateOf(JesdMode.JESD204C_64B66B.name) }

    val draftMode = JesdMode.valueOf(dMode)
    val appliedMode = JesdMode.valueOf(aMode)
    val stale = dL != aL || dM != aM || dF != aF || dS != aS || dNp != aNp || dFs != aFs || dMode != aMode
    // Trimmed comparison so editing a field and changing it back disables Recompute again.
    val hasPendingChanges = hasPendingChanges(
        JesdInputs(dL, dM, dF, dS, dNp, dFs), draftMode, JesdInputs(aL, aM, aF, aS, aNp, aFs), appliedMode
    )
    val result = JesdCalculator.calculate(JesdInputs(aL, aM, aF, aS, aNp, aFs), appliedMode)

    fun recompute() { aL = dL; aM = dM; aF = dF; aS = dS; aNp = dNp; aFs = dFs; aMode = dMode }
    var showMapping by rememberSaveable { mutableStateOf(false) }
    // ---- Saved configs ----
    val context = LocalContext.current
    val store = remember { JesdConfigStore(context) }
    var savedConfigs by remember { mutableStateOf(sorted(store.loadAll())) }
    var showSaved by rememberSaveable { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var sheetStatus by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<SavedJesdConfig?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val draftInputs = JesdInputs(dL, dM, dF, dS, dNp, dFs)
    val draftResult = JesdCalculator.calculate(draftInputs, draftMode)
    // Save is possible if the current inputs are valid, or (if untouched) the shown results are valid.
    val canSave = draftResult is JesdResult.Ok || (!stale && result is JesdResult.Ok)

    fun startSave() {
        if (draftResult is JesdResult.Ok) {
            recompute() // saved inputs and results always match what is shown
            showSaveDialog = true
        } else if (!stale && result is JesdResult.Ok) {
            showSaveDialog = true
        } else {
            scope.launch { snackbarHostState.showSnackbar("Fix the inputs before saving.") }
        }
    }

    // ---- Share ----
    var shareTarget by remember { mutableStateOf<ShareSnapshot?>(null) }

    fun startShareCurrent() {
        val snap = if (draftResult is JesdResult.Ok) {
            recompute() // shared inputs and results always match what is shown
            ShareSnapshot.fromCurrent(draftInputs, draftMode)
        } else if (!stale) {
            ShareSnapshot.fromCurrent(JesdInputs(aL, aM, aF, aS, aNp, aFs), appliedMode)
        } else null
        if (snap != null) shareTarget = snap
        else scope.launch { snackbarHostState.showSnackbar("Fix the inputs before sharing.") }
    }

    fun doShare(format: ShareFormat, snap: ShareSnapshot) {
        shareTarget = null
        try {
            when (format) {
                ShareFormat.JPEG -> JesdShareHelper.shareJpeg(context, snap)
                ShareFormat.JSON -> JesdShareHelper.shareJson(context, snap)
            }
        } catch (e: Exception) {
            scope.launch { snackbarHostState.showSnackbar("Share failed: " + (e.message ?: "unknown error")) }
        }
    }

    // ---- JSON opened from another app ("Open with" / Share) ----
    LaunchedEffect(incomingJsonUri) {
        val uri = incomingJsonUri ?: return@LaunchedEffect
        val outcome = try {
            IncomingJsonImport.import(store, IncomingJsonImport.readUri(context, uri))
        } catch (e: Exception) {
            IncomingImportOutcome.Failed(
                if (e is IllegalArgumentException && e.message != null) e.message!! else "Could not read this file."
            )
        }
        onIncomingJsonHandled()
        snackbarHostState.currentSnackbarData?.dismiss()
        when (outcome) {
            is IncomingImportOutcome.Loaded -> {
                val c = outcome.config
                savedConfigs = outcome.allConfigs
                dL = c.inputs.l; dM = c.inputs.m; dF = c.inputs.f; dS = c.inputs.s; dNp = c.inputs.nPrime; dFs = c.inputs.fs
                dMode = c.mode.name
                recompute()
                showSaved = false
                snackbarHostState.showSnackbar(outcome.message)
            }
            is IncomingImportOutcome.Failed -> snackbarHostState.showSnackbar(outcome.message)
        }
    }

    fun loadConfig(c: SavedJesdConfig) {
        dL = c.inputs.l; dM = c.inputs.m; dF = c.inputs.f; dS = c.inputs.s; dNp = c.inputs.nPrime; dFs = c.inputs.fs
        dMode = c.mode.name
        recompute()
        showSaved = false
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("Loaded " + c.name)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            sheetStatus = try {
                context.contentResolver.openOutputStream(uri, "wt")?.use {
                    it.write(store.exportToJson(savedConfigs).toByteArray(Charsets.UTF_8))
                } ?: error("Could not open the file")
                "Exported " + savedConfigs.size + " config(s)."
            } catch (e: Exception) {
                "Export failed: " + (e.message ?: "could not write the file")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            sheetStatus = try {
                val text = context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: error("Could not open the file")
                when (val r = store.importFromJson(text)) {
                    is JesdConfigStore.ImportResult.Error -> "Import failed: " + r.message
                    is JesdConfigStore.ImportResult.Ok -> {
                        savedConfigs = sorted(store.loadAll())
                        "Imported " + r.imported + " config(s) (" + r.added + " new, " + r.updated + " updated)" +
                            (if (r.skipped > 0) ", skipped " + r.skipped + " invalid" else "") + "."
                    }
                }
            } catch (e: Exception) {
                "Import failed: " + (e.message ?: "could not read the file")
            }
        }
    }

    fun reset() {
        val d = JesdInputs.DEFAULT
        dL = d.l; dM = d.m; dF = d.f; dS = d.s; dNp = d.nPrime; dFs = d.fs
        dMode = JesdMode.JESD204C_64B66B.name
        recompute()
    }

    BackHandler(enabled = showMapping) { showMapping = false }

    if (showMapping) {
        Scaffold(
            containerColor = Bg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            modifier = Modifier.fillMaxSize()
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                JesdMappingPage(
                    inputs = JesdInputs(aL, aM, aF, aS, aNp, aFs),
                    mode = appliedMode,
                    calc = result,
                    stale = stale,
                    onBack = { showMapping = false },
                    onShareImage = { mp ->
                        try {
                            JesdMappingImageHelper.shareJpeg(context, mp, appliedMode)
                        } catch (e: Exception) {
                            scope.launch { snackbarHostState.showSnackbar("Share failed: " + (e.message ?: "unknown error")) }
                        }
                    },
                )
            }
        }
        return
    }

    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.fillMaxSize()
    ) { scaffoldPadding ->
      Surface(color = Bg, modifier = Modifier.fillMaxSize().padding(scaffoldPadding)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "JESD204 (204B / 204C) LMFSN' lane-rate calculator. Results update when you press Recompute.",
                color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp)
            )
            // Card 1 — LMFSN parameters
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("LMFSN' parameters", fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                            color = TextMain, modifier = Modifier.weight(1f))
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(GreenSoft)
                                .clickable { sheetStatus = null; showSaved = true }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text("Saved (" + savedConfigs.size + ")", color = Green, fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Text("Standard / encoding", color = TextMuted, fontSize = 12.sp)
                    ModeSelector(draftMode) { dMode = it.name }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillInput("L – Lanes", dL, { dL = it }, KeyboardType.Number, Modifier.weight(1f))
                        PillInput("M – Converters", dM, { dM = it }, KeyboardType.Number, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillInput("F – Octets/frame/lane", dF, { dF = it }, KeyboardType.Number, Modifier.weight(1f))
                        PillInput("S – Samples/frame", dS, { dS = it }, KeyboardType.Number, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NPrimeDropdown(dNp, { dNp = it }, Modifier.weight(1f))
                        PillInput("Fs – Sampling (MSPS)", dFs, { dFs = it }, KeyboardType.Decimal, Modifier.weight(1f))
                    }

                    Button(
                        onClick = { recompute() },
                        enabled = hasPendingChanges,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF141414), contentColor = Color.White,
                            disabledContainerColor = Color(0xFFE0E2E0), disabledContentColor = Color(0xFF7A8085),
                        ),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        CalculatorIcon(LocalContentColor.current)
                        Spacer(Modifier.width(10.dp))
                        Text("Recompute", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Section — Calculated results
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Calculated results", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
                    modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (canSave) GreenSoft else FieldBg)
                        .clickable(enabled = canSave) { startShareCurrent() }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, tint = if (canSave) Green else TextMuted,
                        modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", color = if (canSave) Green else TextMuted, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold)
                }
            }
            if (result is JesdResult.Error) {
                // Hard error: no results are generated, so show a loud error card instead of the results.
                InvalidConfigCard(result)
            } else {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = ResultsBg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(appliedMode.badge, color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        val ok = result as JesdResult.Ok
                        ValidConfigBadge()
                        Column {
                            Text("LANE RATE", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.2.sp)
                            Text(
                                JesdCalculator.formatGbps(ok.laneRate),
                                color = Green, fontSize = 34.sp, fontWeight = FontWeight.Bold
                            )
                            Text(ok.mode.encodingName + " encoding (" + ok.mode.factorText + ")",
                                color = TextMuted, fontSize = 12.sp)
                        }
                        ResultRow("Payload per lane", JesdCalculator.formatGbps(ok.payloadPerLane))
                        ResultRow("Aggregate lane rate", JesdCalculator.formatGbps(ok.aggregateLaneRate))
                        ok.warnings.forEach { Banner(it, AmberBg, AmberText) }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { reset() },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color(0xFFB9BFBA)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextMain),
                modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Reset", fontSize = 16.sp)
            }
            Button(
                onClick = { startSave() },
                enabled = canSave,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.White),
                modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Text("Save config", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            }

            val mappingEnabled = result is JesdResult.Ok
            val mappingColor = if (mappingEnabled) Green else Color(0xFF9AA09B)
            OutlinedButton(
                onClick = { showMapping = true },
                enabled = mappingEnabled,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.5.dp, mappingColor),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = Green,
                    disabledContentColor = mappingColor,
                ),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                TableIcon(mappingColor)
                Spacer(Modifier.width(10.dp))
                Text("JESD Frame Mapping", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            // Section — Formulas
            Text("Formulas", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Formula("Validation: 8 × L × F = M × S × N'")
                    Formula("F (octets per frame): 1 ≤ F ≤ 256")
                    Formula("Payload per lane (Gbps) = (8 × F × Fs) / (S × 1000)")
                    Formula("Lane rate (Gbps, " + appliedMode.encodingName + ") = Payload per lane × (" + appliedMode.factorText + ")")
                    Formula("Aggregate lane rate (Gbps) = L × Lane rate")
                    Spacer(Modifier.height(2.dp))
                    Text("Encoding: 64b/66b → 66 / 64 · 8b/10b → 10 / 8 (JESD204C 8b/10b and JESD204B)",
                        color = TextMuted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
      }
    }

    if (showSaveDialog) {
        val saveMode = JesdMode.valueOf(aMode)
        val saveInputs = JesdInputs(aL, aM, aF, aS, aNp, aFs)
        val saveResult = JesdCalculator.calculate(saveInputs, saveMode)
        if (saveResult is JesdResult.Ok) {
            SaveConfigDialog(
                mode = saveMode, inputs = saveInputs, result = saveResult,
                onDismiss = { showSaveDialog = false },
                onSave = { name ->
                    val entry = SavedJesdConfig.from(saveMode, saveInputs, saveResult, name)
                    savedConfigs = store.save(entry)
                    showSaveDialog = false
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar("Saved \"" + entry.name + "\"")
                    }
                }
            )
        } else {
            showSaveDialog = false
        }
    }

    if (showSaved) {
        SavedConfigsSheet(
            configs = savedConfigs,
            statusMessage = sheetStatus,
            onDismiss = { showSaved = false },
            onLoad = { loadConfig(it) },
            onDelete = { pendingDelete = it },
            onShare = { shareTarget = ShareSnapshot.fromSaved(it) },
            onExport = {
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                exportLauncher.launch("jesd-configs-" + stamp + ".json")
            },
            onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        )
    }

    shareTarget?.let { snap ->
        ShareFormatDialog(
            snapshot = snap,
            onDismiss = { shareTarget = null },
            onChoose = { fmt -> doShare(fmt, snap) },
        )
    }

    pendingDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete config?") },
            text = { Text("\"" + c.name + "\" will be removed from saved configs.") },
            confirmButton = {
                TextButton(onClick = {
                    savedConfigs = store.delete(c.id)
                    pendingDelete = null
                    sheetStatus = "Deleted \"" + c.name + "\"."
                }) { Text("Delete", color = ErrorText) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = TextMain) } }
        )
    }
}

@Composable
private fun ModeSelector(selected: JesdMode, onSelect: (JesdMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(FieldBg).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        JesdMode.entries.forEach { mode ->
            val on = mode == selected
            val parts = mode.label.split(" ")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50))
                    .background(if (on) Green else Color.Transparent)
                    .clickable { onSelect(mode) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(parts[0], color = if (on) Color.White else TextMain, fontSize = 12.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    Text(parts.getOrElse(1) { "" }, color = if (on) Color.White else TextMuted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PillInput(
    label: String, value: String, onChange: (String) -> Unit, keyboard: KeyboardType, modifier: Modifier = Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = TextMuted, fontSize = 12.sp, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = { new -> onChange(new.filter { it.isDigit() || it == '.' || it == ',' }.take(12)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            textStyle = TextStyle(color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(Green),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(50)).background(FieldBg)
                        .border(1.dp, FieldBorder, RoundedCornerShape(50)).padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterStart
                ) { inner() }
            }
        )
    }
}

/** Read-only N' selector: the user picks one of 8, 12, 16, 24, 32. Styled like the pill inputs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NPrimeDropdown(value: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val options = JesdCalculator.N_PRIME_OPTIONS
    // A loaded/imported config may hold an N' outside the list; show it as-is (marked) instead of hiding it.
    val current = value.trim()
    val shown = current.ifEmpty { "Select" }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("N' – Bits/sample", color = TextMuted, fontSize = 12.sp, maxLines = 1)
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth().height(50.dp)
                    .clip(RoundedCornerShape(50)).background(FieldBg)
                    .border(1.dp, if (expanded) Green else FieldBorder, RoundedCornerShape(50))
                    .padding(start = 18.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(shown, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, modifier = Modifier.weight(1f))
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            }
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = CardWhite,
            ) {
                if (current.isNotEmpty() && current !in options) {
                    DropdownMenuItem(
                        text = { Text("$current (loaded)", color = TextMuted, fontSize = 15.sp) },
                        onClick = { expanded = false },
                    )
                }
                options.forEach { opt ->
                    val selected = opt == current
                    DropdownMenuItem(
                        text = {
                            Text(opt, color = if (selected) Green else TextMain, fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                        },
                        trailingIcon = if (selected) ({ Text("✓", color = Green, fontWeight = FontWeight.Bold) }) else null,
                        onClick = {
                            expanded = false
                            if (opt != current) onSelect(opt)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InvalidConfigCard(error: JesdResult.Error) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = ErrorCardBg),
        border = BorderStroke(2.5.dp, ErrorStrong),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(ErrorStrong),
                    contentAlignment = Alignment.Center
                ) {
                    Text("!", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("NO RESULTS GENERATED", color = ErrorStrong, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Text(error.title, color = ErrorStrong, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                        lineHeight = 24.sp)
                }
            }
            HorizontalDivider(color = ErrorStrong.copy(alpha = 0.35f))
            error.messages.forEach { msg ->
                Row(Modifier.fillMaxWidth()) {
                    Text("•", color = ErrorStrong, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 8.dp))
                    Text(msg, color = ErrorBody, fontSize = 14.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium)
                }
            }
            Text("Change the parameters above and press Recompute.", color = ErrorBody, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ValidConfigBadge() {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(GreenSoft).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("✓", color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Text("Config valid · 8·L·F = M·S·N'", color = Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Banner(text: String, bg: Color, fg: Color) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(text, color = fg, fontSize = 13.sp)
    }
}

@Composable
private fun Formula(text: String) {
    Text(text, color = TextMain, fontSize = 14.sp, lineHeight = 20.sp,
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
}

/** Small calculator glyph drawn without the extended icon set. */
@Composable
private fun CalculatorIcon(color: Color = Color.White) {
    Box(
        Modifier.size(20.dp).border(1.8.dp, color, RoundedCornerShape(4.dp)).padding(3.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(color, RoundedCornerShape(1.dp)))
            repeat(2) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    repeat(3) { Box(Modifier.size(3.dp).background(color, RoundedCornerShape(1.dp))) }
                }
            }
        }
    }
}
