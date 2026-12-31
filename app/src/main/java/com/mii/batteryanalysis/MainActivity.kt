package com.mii.batteryanalysis

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mii.batteryanalysis.engine.MiiCalculator
import com.mii.batteryanalysis.model.BatteryProfile
import com.mii.batteryanalysis.model.BatteryReading
import com.mii.batteryanalysis.model.BatteryTest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val NavyDark = Color(0xFF0B2545)
private val NavyMid = Color(0xFF134074)
private val GreenAccent = Color(0xFF2E9E5B)
private val GreenSoft = Color(0xFFE6F6EC)
private val BgLight = Color(0xFFF4F7FB)

private enum class AppScreen {
    HOME, NEW_TEST, RESULT, SAVED, SAVED_DETAIL, ANALYSIS, SETTINGS, APP_INFO
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = NavyMid,
                    secondary = GreenAccent,
                    background = BgLight,
                    surface = Color.White
                )
            ) {
                MiiBatteryApp()
            }
        }
    }
}

@Composable
fun MiiBatteryApp() {
    var currentScreen by remember { mutableStateOf(AppScreen.HOME) }
    val context = LocalContext.current
    val settingsPrefs = remember(context) {
        context.getSharedPreferences("mii_app_settings", android.content.Context.MODE_PRIVATE)
    }
    var thermalCorrectionEnabled by remember(context) {
        mutableStateOf(settingsPrefs.getBoolean("thermal_correction_enabled", true))
    }
    var backupStatus by remember(context) {
        mutableStateOf(
            settingsPrefs.getLong("last_backup_at", 0L).takeIf { it > 0L }?.let {
                "آخر نسخة احتياطية: " + SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale.getDefault()).format(Date(it))
            } ?: "لم يتم إنشاء نسخة احتياطية بعد."
        )
    }
    var pendingBackupText by remember { mutableStateOf<String?>(null) }
    var showRestoreConfirmation by remember { mutableStateOf(false) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) {
            backupStatus = "تم إلغاء إنشاء النسخة الاحتياطية."
        } else {
            try {
                val backupJson = MiiBackupManager.createBackup(context)
                val output = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("تعذر فتح ملف النسخة للحفظ.")
                output.use { it.write(backupJson.toByteArray(Charsets.UTF_8)) }
                val savedAt = System.currentTimeMillis()
                settingsPrefs.edit().putLong("last_backup_at", savedAt).apply()
                backupStatus = "تم إنشاء النسخة الاحتياطية بنجاح: " +
                    SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale.getDefault()).format(Date(savedAt))
            } catch (error: Exception) {
                backupStatus = "تعذر إنشاء النسخة الاحتياطية: ${error.localizedMessage ?: "خطأ غير معروف"}"
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("تعذر قراءة ملف النسخة الاحتياطية.")
                pendingBackupText = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
                showRestoreConfirmation = true
            } catch (error: Exception) {
                backupStatus = "تعذرت قراءة الملف: ${error.localizedMessage ?: "خطأ غير معروف"}"
            }
        }
    }
    // Load battery profiles from persistent local storage.
    val profiles = remember(context) {
        mutableStateListOf<BatteryProfile>().apply {
            addAll(BatteryProfileStorage.load(context))
        }
    }

    // Load the archive from persistent local storage instead of temporary Compose memory.
    val tests = remember(context) {
        mutableStateListOf<BatteryTest>().apply { addAll(TestStorage.load(context)) }
    }

    var activeTestIndex by remember { mutableStateOf(0) }
    var lastSavedReading by remember { mutableStateOf<BatteryReading?>(null) }
    var lastCalcOutput by remember { mutableStateOf<MiiCalculator.CalculationOutput?>(null) }

    val activeTest = tests.getOrNull(activeTestIndex) ?: BatteryTest(
        testName = "اختبار جديد",
        dateText = SimpleDateFormat("yyyy/MM/dd hh:mm a", Locale.getDefault()).format(Date()),
        batteryNumber = "001",
        batteryName = "بطارية جديدة",
        batteryType = profiles.firstOrNull()?.name ?: "LiFePO4",
        stageNumber = 1,
        capacityAh = 100.0
    )

    val createNewTest: () -> Unit = {
        val nextNum = (tests.size + 1).toString().padStart(3, '0')
        val stamp = SimpleDateFormat("yyyy/MM/dd hh:mm a", Locale.getDefault()).format(Date())
        tests.add(
            0,
            BatteryTest(
                testName = "اختبار رقم #$nextNum",
                dateText = stamp,
                batteryNumber = nextNum,
                batteryName = "بطارية جديدة",
                batteryType = profiles.firstOrNull()?.name ?: "LiFePO4",
                stageNumber = 1,
                capacityAh = 100.0
            )
        )
        activeTestIndex = 0
        TestStorage.save(context, tests.toList())
        currentScreen = AppScreen.NEW_TEST
    }

    when (currentScreen) {
        AppScreen.HOME -> HomeScreen(
            onNewTest = createNewTest,
            onSaved = { currentScreen = AppScreen.SAVED },
            onAnalysis = { currentScreen = AppScreen.ANALYSIS },
            onSettings = { currentScreen = AppScreen.SETTINGS }
        )

        AppScreen.NEW_TEST -> NewTestScreen(
            profiles = profiles,
            activeTest = activeTest,
            thermalEnabled = thermalCorrectionEnabled,
            onBack = { currentScreen = AppScreen.HOME },
            onSavedResult = { reading, output, updatedCapacity ->
                val updatedTest = activeTest.copy(
                    capacityAh = updatedCapacity.takeIf { it > 0.0 } ?: activeTest.capacityAh,
                    readings = (activeTest.readings + reading).toMutableList()
                )
                if (tests.indices.contains(activeTestIndex)) {
                    tests[activeTestIndex] = updatedTest
                } else {
                    tests.add(0, updatedTest)
                    activeTestIndex = 0
                }
                TestStorage.save(context, tests.toList())
                lastSavedReading = reading
                lastCalcOutput = output
                currentScreen = AppScreen.RESULT
            }
        )

        AppScreen.RESULT -> ResultScreen(
            reading = lastSavedReading,
            output = lastCalcOutput,
            onBack = { currentScreen = AppScreen.NEW_TEST },
            onGoAnalysis = { currentScreen = AppScreen.ANALYSIS }
        )

        AppScreen.SAVED -> SavedTestsScreen(
            tests = tests,
            onBack = { currentScreen = AppScreen.HOME },
            onOpenTest = { idx ->
                activeTestIndex = idx
                currentScreen = AppScreen.SAVED_DETAIL
            },
            onCreateTest = createNewTest
        )

        AppScreen.SAVED_DETAIL -> {
            val selected = tests.getOrNull(activeTestIndex)
            if (selected == null) {
                currentScreen = AppScreen.SAVED
            } else {
                SavedTestDetailScreen(
                    test = selected,
                    onBack = { currentScreen = AppScreen.SAVED },
                    onContinueTesting = { currentScreen = AppScreen.NEW_TEST }
                )
            }
        }

        AppScreen.ANALYSIS -> AnalysisScreen(
            readings = tests.flatMap { it.readings },
            activeTest = activeTest,
            onBack = { currentScreen = AppScreen.HOME }
        )

        AppScreen.SETTINGS -> SettingsScreen(
            profiles = profiles,
            thermalEnabled = thermalCorrectionEnabled,
            onToggleThermal = {
                thermalCorrectionEnabled = it
                settingsPrefs.edit().putBoolean("thermal_correction_enabled", it).apply()
            },
            backupStatus = backupStatus,
            onCreateBackup = {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                createBackupLauncher.launch("MII_Backup_$stamp.json")
            },
            onChooseRestore = {
                restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onSaveProfiles = { updatedProfiles ->
                if (BatteryProfileStorage.save(context, updatedProfiles)) {
                    profiles.clear()
                    profiles.addAll(updatedProfiles)
                }
            },
            onOpenAppInfo = { currentScreen = AppScreen.APP_INFO },
            onBack = { currentScreen = AppScreen.HOME }
        )

        AppScreen.APP_INFO -> AppInfoScreen(
            onBack = { currentScreen = AppScreen.SETTINGS }
        )
    }

    if (showRestoreConfirmation) {
        AlertDialog(
            onDismissRequest = {
                showRestoreConfirmation = false
                pendingBackupText = null
            },
            title = { Text("تأكيد استعادة النسخة الاحتياطية") },
            text = {
                Text("ستُستبدل الاختبارات والقراءات وأنواع البطاريات والإعدادات الحالية بالبيانات الموجودة في ملف النسخة. هل تريد المتابعة؟")
            },
            confirmButton = {
                TextButton(onClick = {
                    val backupText = pendingBackupText
                    showRestoreConfirmation = false
                    pendingBackupText = null
                    if (backupText != null) {
                        try {
                            val summary = MiiBackupManager.restoreBackup(context, backupText)
                            tests.clear()
                            tests.addAll(TestStorage.load(context))
                            profiles.clear()
                            profiles.addAll(BatteryProfileStorage.load(context))
                            thermalCorrectionEnabled = settingsPrefs.getBoolean("thermal_correction_enabled", true)
                            activeTestIndex = 0
                            lastSavedReading = null
                            lastCalcOutput = null
                            backupStatus = "تمت الاستعادة: ${summary.testCount} اختبار، ${summary.readingCount} قراءة، و${summary.batteryProfileCount} نوع بطارية."
                        } catch (error: Exception) {
                            backupStatus = "فشلت الاستعادة: ${error.localizedMessage ?: "ملف غير صالح"}"
                        }
                    }
                }) { Text("استعادة البيانات") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreConfirmation = false
                    pendingBackupText = null
                }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun TopBar(title: String, onBack: (() -> Unit)? = null, onHome: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(NavyDark, NavyMid)))
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "رجوع", tint = Color.White)
            }
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center
        )
        if (onHome != null) {
            IconButton(onClick = onHome) {
                Icon(Icons.Default.Home, contentDescription = "الرئيسية", tint = Color.White)
            }
        } else {
            Spacer(modifier = Modifier.width(48.dp))
        }
    }
}

@Composable
private fun HomeScreen(
    onNewTest: () -> Unit,
    onSaved: () -> Unit,
    onAnalysis: () -> Unit,
    onSettings: () -> Unit
) {
    val cards = listOf(
        Triple("اختبار جديد", "إدخال قراءات البطارية", Icons.Default.AddCircle) to onNewTest,
        Triple("الاختبارات المحفوظة", "عرض الاختبارات السابقة", Icons.Default.Folder) to onSaved,
        Triple("تحليل النتائج", "الخطأ والتحسن والرسوم", Icons.Default.ShowChart) to onAnalysis,
        Triple("الإعدادات", "أنواع البطاريات ومعاملات B", Icons.Default.Settings) to onSettings
    )

    Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF071F3D), Color(0xFF0B315B), Color(0xFF08264A))))) {
        Canvas(modifier = Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter)) {
            val w = size.width
            val h = size.height
            val upperWave = Path().apply {
                moveTo(0f, h * 0.38f)
                cubicTo(w * 0.22f, h * 0.05f, w * 0.38f, h * 0.75f, w * 0.62f, h * 0.42f)
                cubicTo(w * 0.78f, h * 0.18f, w * 0.88f, h * 0.25f, w, h * 0.05f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(upperWave, Color(0xFF0879D8).copy(alpha = 0.78f))
            val lowerWave = Path().apply {
                moveTo(0f, h * 0.72f)
                cubicTo(w * 0.25f, h * 0.32f, w * 0.48f, h * 0.95f, w * 0.72f, h * 0.62f)
                cubicTo(w * 0.84f, h * 0.48f, w * 0.94f, h * 0.52f, w, h * 0.38f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(lowerWave, Color(0xFF1398F2).copy(alpha = 0.48f))
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier.size(88.dp).clip(RoundedCornerShape(22.dp)).background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.BatteryChargingFull, contentDescription = "MII", tint = GreenAccent, modifier = Modifier.size(58.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("MII", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text("BATTERY ANALYSIS", color = Color(0xFFD4E8FF), fontSize = 16.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(12.dp))
            Box(modifier = Modifier.fillMaxWidth(0.88f).height(1.dp).background(Color.White.copy(alpha = 0.75f)))
            Spacer(modifier = Modifier.height(12.dp))
            Text("Rizq Yahya Fadl", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(24.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                for (rowIndex in 0..1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        for (colIndex in 0..1) {
                            val item = cards[rowIndex * 2 + colIndex]
                            val iconTint = when (rowIndex * 2 + colIndex) {
                                0 -> Color(0xFF0879E8)
                                1 -> Color(0xFFF0A51A)
                                2 -> Color(0xFF159B78)
                                else -> Color(0xFF5940C8)
                            }
                            Card(
                                modifier = Modifier.weight(1f).height(142.dp).clickable { item.second() },
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FBFF)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(item.first.third, contentDescription = null, tint = iconTint, modifier = Modifier.size(42.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(item.first.first, fontWeight = FontWeight.Bold, color = Color(0xFF102B4B), fontSize = 14.sp, textAlign = TextAlign.Center)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(item.first.second, color = Color(0xFF526985), fontSize = 11.sp, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(42.dp))
            Text("Smart Battery Analysis", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            Text("— for Better Decisions —", color = Color.White, fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun NewTestScreen(
    profiles: List<BatteryProfile>,
    activeTest: BatteryTest,
    thermalEnabled: Boolean,
    onBack: () -> Unit,
    onSavedResult: (BatteryReading, MiiCalculator.CalculationOutput, Double) -> Unit
) {
    var selectedType by remember { mutableStateOf(activeTest.batteryType.ifBlank { "LiFePO4" }) }
    var bInput by remember {
        mutableStateOf(
            (profiles.find { it.name == selectedType }?.bRef25C ?: 0.50).toString()
        )
    }
    var capacityInput by remember { mutableStateOf(activeTest.capacityAh.toString()) }
    var cRateInput by remember { mutableStateOf("1.0") }
    var v0Input by remember { mutableStateOf("3.700") }
    var r0Input by remember { mutableStateOf("0.016") }
    var currentInput by remember { mutableStateOf("-20.0") }
    var tempInput by remember { mutableStateOf("25.0") }
    var vMeasInput by remember { mutableStateOf("3.217") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var previewOutput by remember { mutableStateOf<MiiCalculator.CalculationOutput?>(null) }

    val capacityAh = capacityInput.toDoubleOrNull() ?: 0.0
    val cRate = cRateInput.toDoubleOrNull() ?: 1.0
    val iRef = MiiCalculator.calculateDefaultIRef(capacityAh, cRate)

    val currentTempC = tempInput.toDoubleOrNull() ?: 25.0
    val baseB25 = bInput.toDoubleOrNull() ?: 0.50
    val liveBetaAtTemp = MiiCalculator.computeBetaAtTemp(baseB25, currentTempC, thermalEnabled)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgLight)
            .verticalScroll(rememberScrollState())
    ) {
        TopBar(title = "اختبار جديد", onBack = onBack, onHome = onBack)

        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "معلومات البطارية") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    profiles.forEach { profile ->
                        FilterChip(
                            selected = selectedType == profile.name,
                            onClick = {
                                selectedType = profile.name
                                bInput = profile.bRef25C.toString()
                            },
                            label = { Text(profile.name) }
                        )
                    }
                }
                OutlinedTextField(
                    value = bInput,
                    onValueChange = { bInput = it },
                    label = { Text("معامل B عند 25°C") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = capacityInput,
                        onValueChange = { capacityInput = it },
                        label = { Text("السعة (Ah)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = cRateInput,
                        onValueChange = { cRateInput = it },
                        label = { Text("معامل C") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Text(
                    text = "التيار المرجعي Iref المحسوب: ${String.format(Locale.US, "%.2f", iRef)} A",
                    color = NavyMid,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }

            SectionCard(title = "بيانات الاختبار") {
                OutlinedTextField(value = v0Input, onValueChange = { v0Input = it }, label = { Text("الجهد الابتدائي V0 (V)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = r0Input, onValueChange = { r0Input = it }, label = { Text("المقاومة الابتدائية R0 (Ω)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = currentInput, onValueChange = { currentInput = it }, label = { Text("التيار I (A) — سالب للتفريغ وموجب للشحن") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = tempInput, onValueChange = { tempInput = it }, label = { Text("درجة الحرارة (°C)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text(
                    text = "معامل β(T) المحسوب تلقائياً عند ${currentTempC}°C: ${String.format(Locale.US, "%.4f", liveBetaAtTemp)}",
                    color = GreenAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                OutlinedTextField(value = vMeasInput, onValueChange = { vMeasInput = it }, label = { Text("الجهد المقاس Vmeas (V)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }

            Button(
                onClick = {
                    val v0 = v0Input.toDoubleOrNull() ?: 0.0
                    val r0 = r0Input.toDoubleOrNull() ?: 0.0
                    val i = currentInput.toDoubleOrNull() ?: 0.0
                    val t = tempInput.toDoubleOrNull() ?: 25.0
                    val b0 = bInput.toDoubleOrNull() ?: 0.50
                    val vMeas = vMeasInput.toDoubleOrNull()
                    val calc = MiiCalculator.calculate(v0, r0, i, iRef, b0, t, vMeas, thermalEnabled)
                    if (calc.errorMessage != null) {
                        errorMsg = calc.errorMessage
                        previewOutput = null
                    } else {
                        errorMsg = null
                        previewOutput = calc
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GreenAccent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("حساب الجهد المتوقع", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }

            if (errorMsg != null) {
                Text(errorMsg!!, color = Color.Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }

            previewOutput?.let { out ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = GreenSoft),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("الجهد المتوقع Vpred", color = NavyDark, fontSize = 13.sp)
                        Text(
                            text = "${String.format(Locale.US, "%.3f", out.vPred)} V",
                            color = GreenAccent,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        out.deltaV?.let { dv ->
                            Text("فرق الجهد ΔV: ${String.format(Locale.US, "%.3f", dv)} V", color = NavyDark, fontSize = 13.sp)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val v0 = v0Input.toDoubleOrNull() ?: 0.0
                            val r0 = r0Input.toDoubleOrNull() ?: 0.0
                            val i = currentInput.toDoubleOrNull() ?: 0.0
                            val t = tempInput.toDoubleOrNull() ?: 25.0
                            val b0 = bInput.toDoubleOrNull() ?: 0.50
                            val vMeas = vMeasInput.toDoubleOrNull()
                            val reading = BatteryReading(
                                index = activeTest.readings.size + 1,
                                v0 = v0,
                                r0 = r0,
                                current = i,
                                capacityAh = capacityAh,
                                iRef = iRef,
                                bRef25C = b0,
                                temperatureC = t,
                                bAtTemp = out.bAtTemp,
                                rEff = out.rEff,
                                vPred = out.vPred,
                                vMeas = vMeas,
                                deltaV = out.deltaV,
                                isSaved = true
                            )
                            onSavedResult(reading, out, capacityAh)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NavyMid)
                    ) {
                        Text("حفظ القراءة")
                    }
                    OutlinedButton(
                        onClick = { previewOutput = null; errorMsg = null },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("إعادة")
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultScreen(
    reading: BatteryReading?,
    output: MiiCalculator.CalculationOutput?,
    onBack: () -> Unit,
    onGoAnalysis: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(BgLight)) {
        TopBar(title = "نتيجة الاختبار", onBack = onBack)
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = GreenSoft), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = GreenAccent, modifier = Modifier.size(34.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("تم الحفظ بنجاح", fontWeight = FontWeight.Bold, color = NavyDark)
                        Text("في جدول الاختبارات", fontSize = 12.sp, color = Color.DarkGray)
                    }
                }
            }

            if (reading != null && output != null) {
                SectionCard(title = "مقارنة الجهد") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("الجهد المقاس", fontSize = 12.sp)
                            Text("${reading.vMeas?.let { String.format(Locale.US, "%.3f V", it) } ?: "-"}", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = NavyDark)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("الجهد المتوقع", fontSize = 12.sp)
                            Text(String.format(Locale.US, "%.3f V", reading.vPred), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = NavyMid)
                        }
                    }
                    Text(
                        text = "فرق الجهد ΔV: ${reading.deltaV?.let { String.format(Locale.US, "%.3f V", it) } ?: "-"}",
                        color = GreenAccent,
                        fontWeight = FontWeight.Bold
                    )
                }

                SectionCard(title = "معلومات سريعة") {
                    Text("درجة الحرارة: ${reading.temperatureC} °C")
                    Text("المقاومة الفعالة Reff: ${String.format(Locale.US, "%.4f", reading.rEff)} Ω")
                    Text("التيار: ${reading.current} A  |  Iref: ${String.format(Locale.US, "%.2f", reading.iRef)} A")
                }
            }

            Button(
                onClick = onGoAnalysis,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NavyDark)
            ) {
                Text("عرض الرسوم البيانية والتحليل")
            }
        }
    }
}

@Composable
private fun SavedTestsScreen(
    tests: List<BatteryTest>,
    onBack: () -> Unit,
    onOpenTest: (Int) -> Unit,
    onCreateTest: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(BgLight)) {
        TopBar(title = "الاختبارات المحفوظة", onBack = onBack)
        Button(
            onClick = onCreateTest,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GreenAccent)
        ) {
            Text("+ إضافة اختبار جديد")
        }
        if (tests.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("لا توجد اختبارات محفوظة حتى الآن. ابدأ اختباراً جديداً لحفظ قراءاتك هنا.", color = Color.Gray, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(tests.size) { index ->
                    val test = tests[index]
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenTest(index) },
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatteryStd, contentDescription = null, tint = NavyMid, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(test.testName, fontWeight = FontWeight.Bold, color = NavyDark)
                                Text("${test.dateText} • ${test.batteryType} • ${test.capacityAh.roundToInt()} Ah", fontSize = 12.sp, color = Color.Gray)
                                Text("عدد القراءات: ${test.readings.size}", fontSize = 12.sp, color = GreenAccent)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = "فتح الاختبار")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalysisScreen(
    readings: List<BatteryReading>,
    activeTest: BatteryTest,
    onBack: () -> Unit
) {
    val metrics = MiiCalculator.computeMetrics(readings)

    val chartPoints = remember(readings) {
        readings.mapNotNull { r ->
            val vMeas = r.vMeas ?: return@mapNotNull null
            BatteryReadingPoint(
                currentA = r.current,
                measuredVoltageV = vMeas,
                predictedVoltageV = r.vPred,
                ohmVoltageV = r.v0 + r.current * r.r0,
                tdOhmVoltageV = r.v0 + r.current * r.rEff,
                readingIndex = r.index,
                temperatureC = r.temperatureC,
                effectiveResistanceOhm = r.rEff,
                bAtTemp = r.bAtTemp,
                v0V = r.v0,
                r0Ohm = r.r0,
                iRefA = r.iRef
            )
        }
    }

    val latestReading = readings.lastOrNull()
    val chartSummary = remember(latestReading, activeTest) {
        MiiChartSummary(
            v0ReferenceV = latestReading?.v0 ?: 3.7,
            r0Ohm = latestReading?.r0 ?: 0.016,
            iRefA = latestReading?.iRef ?: activeTest.capacityAh.takeIf { it > 0.0 } ?: 50.0,
            betaT = latestReading?.bAtTemp ?: 0.35
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgLight)
            .verticalScroll(rememberScrollState())
    ) {
        TopBar(title = "تحليل النتائج", onBack = onBack, onHome = onBack)
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "مؤشرات الخطأ (عدد القراءات: ${metrics?.count ?: 0})") {
                if (metrics == null) {
                    Text("لا توجد قراءات محفوظة بعد لإظهار المقاييس.", color = Color.Gray)
                } else {
                    Text("MAE: ${String.format(Locale.US, "%.4f V", metrics.mae)}")
                    Text("RMSE: ${String.format(Locale.US, "%.4f V", metrics.rmse)}")
                    Text("أكبر خطأ: ${String.format(Locale.US, "%.4f V", metrics.maxError)}")
                    Text("أصغر خطأ: ${String.format(Locale.US, "%.4f V", metrics.minError)}")
                }
            }

            MiiChartsSection(
                readings = chartPoints,
                summary = chartSummary,
                minReadingsToPlot = 10
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    profiles: List<BatteryProfile>,
    thermalEnabled: Boolean,
    onToggleThermal: (Boolean) -> Unit,
    onSaveProfiles: (List<BatteryProfile>) -> Unit,
    backupStatus: String,
    onCreateBackup: () -> Unit,
    onChooseRestore: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onBack: () -> Unit
) {
    var showProfileDialog by remember { mutableStateOf(false) }
    var editingProfileId by remember { mutableStateOf<String?>(null) }
    var profileName by remember { mutableStateOf("") }
    var coefficientText by remember { mutableStateOf("") }
    var validationMessage by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(BgLight)) {
        TopBar(title = "الإعدادات", onBack = onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(title = "إدارة أنواع البطاريات ومعامل المعايرة") {
                profiles.forEach { profile ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, fontWeight = FontWeight.Bold, color = NavyDark)
                            Text("B = ${profile.bRef25C} عند 25°C", color = NavyMid, fontSize = 13.sp)
                        }
                        IconButton(onClick = {
                            editingProfileId = profile.id
                            profileName = profile.name
                            coefficientText = profile.bRef25C.toString()
                            validationMessage = null
                            showProfileDialog = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "تعديل البطارية", tint = NavyMid)
                        }
                    }
                    Divider(color = Color(0xFFE8EDF3))
                }
                Button(
                    onClick = {
                        editingProfileId = null
                        profileName = ""
                        coefficientText = ""
                        validationMessage = null
                        showProfileDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("إضافة بطارية جديدة")
                }
                Text(
                    "يُستخدم معامل B عند 25°C في الحسابات الجديدة. القراءات المحفوظة تحتفظ بمعاملها وقت إجراء القياس.",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }

            SectionCard(title = "خيارات عامة") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تفعيل التصحيح الحراري", fontWeight = FontWeight.Bold)
                        Text("طاقة التنشيط Ea = 22700 J/mol", fontSize = 12.sp, color = Color.Gray)
                    }
                    Switch(checked = thermalEnabled, onCheckedChange = onToggleThermal)
                }
            }

            SectionCard(title = "النسخ الاحتياطي واستعادة البيانات") {
                Text(
                    "احفظ نسخة من الاختبارات والقراءات وأنواع البطاريات ومعاملات المعايرة والإعدادات. يمكنك اختيار Google Drive من نافذة حفظ الملفات إذا كان متاحاً على جهازك.",
                    fontSize = 13.sp,
                    color = Color.Gray
                )
                Button(
                    onClick = onCreateBackup,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("إنشاء نسخة احتياطية")
                }
                OutlinedButton(
                    onClick = onChooseRestore,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("استعادة نسخة احتياطية")
                }
                Text(backupStatus, fontSize = 12.sp, color = NavyMid)
                Text(
                    "الاستعادة تستبدل البيانات الحالية بالبيانات الموجودة في النسخة بعد تأكيدك.",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }

            SectionCard(title = "حول التطبيق") {
                Text(
                    "معلومات عن تطبيق MII، ووصفه، وإصدار التطبيق، وبيانات الإعداد والتطوير.",
                    fontSize = 13.sp,
                    color = Color.Gray
                )
                OutlinedButton(
                    onClick = onOpenAppInfo,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Info, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("معلومات التطبيق والإصدار")
                }
            }
        }
    }

    if (showProfileDialog) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            title = { Text(if (editingProfileId == null) "إضافة بطارية" else "تعديل البطارية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("اسم البطارية أو النوع") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = coefficientText,
                        onValueChange = { coefficientText = it },
                        label = { Text("معامل المعايرة B عند 25°C") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    validationMessage?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanName = profileName.trim()
                    val coefficient = coefficientText.trim().replace(',', '.').toDoubleOrNull()
                    when {
                        cleanName.isBlank() -> validationMessage = "أدخل اسم البطارية."
                        coefficient == null || !coefficient.isFinite() || coefficient < 0.0 ->
                            validationMessage = "أدخل قيمة B صحيحة تساوي صفراً أو أكبر."
                        profiles.any { it.name.equals(cleanName, ignoreCase = true) && it.id != editingProfileId } ->
                            validationMessage = "يوجد نوع بطارية بهذا الاسم بالفعل."
                        else -> {
                            val updated = profiles.toMutableList()
                            val index = updated.indexOfFirst { it.id == editingProfileId }
                            val item = if (index >= 0) {
                                updated[index].copy(name = cleanName, bRef25C = coefficient)
                            } else {
                                BatteryProfile(name = cleanName, bRef25C = coefficient)
                            }
                            if (index >= 0) updated[index] = item else updated.add(item)
                            onSaveProfiles(updated)
                            showProfileDialog = false
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showProfileDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = NavyMid, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            content()
        }
    }
}
