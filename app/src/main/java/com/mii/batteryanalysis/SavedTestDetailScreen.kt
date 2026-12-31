package com.mii.batteryanalysis

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mii.batteryanalysis.model.BatteryReading
import com.mii.batteryanalysis.model.BatteryTest
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.sqrt

private val ArchiveNavy = Color(0xFF0B2545)
private val ArchiveBlue = Color(0xFF134074)
private val ArchiveGreen = Color(0xFF2E9E5B)
private val ArchiveBg = Color(0xFFF4F7FB)

@Composable
fun SavedTestDetailScreen(
    test: BatteryTest,
    onBack: () -> Unit,
    onContinueTesting: () -> Unit
) {
    val context = LocalContext.current
    var exportMessage by remember { mutableStateOf<String?>(null) }
    val measured = remember(test) { test.readings.filter { it.vMeas != null } }
    val errors = remember(measured) { measured.map { abs(it.vMeas!! - it.vPred) } }
    val mae = errors.takeIf { it.isNotEmpty() }?.average()
    val rmse = errors.takeIf { it.isNotEmpty() }?.let { sqrt(it.map { e -> e * e }.average()) }
    val maxError = errors.maxOrNull()

    val chartPoints = remember(test) {
        test.readings.mapNotNull { r ->
            r.vMeas?.let { measuredVoltage ->
                BatteryReadingPoint(
                    currentA = r.current,
                    measuredVoltageV = measuredVoltage,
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
    }
    val last = test.readings.lastOrNull()

    Column(Modifier.fillMaxSize().background(ArchiveBg)) {
        Row(
            Modifier.fillMaxWidth().background(ArchiveNavy).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "رجوع", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(test.testName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("${test.dateText} • ${test.batteryType}", color = Color.White.copy(alpha = .8f), fontSize = 11.sp)
            }
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ArchiveCard("بيانات مجموعة الاختبار") {
                Text("رقم المجموعة: ${test.batteryNumber}")
                Text("اسم البطارية: ${test.batteryName}")
                Text("المرحلة: ${test.stageNumber}  •  السعة: ${fmt(test.capacityAh, 1)} Ah")
                Text("إجمالي القراءات: ${test.readings.size}", color = ArchiveGreen, fontWeight = FontWeight.Bold)
            }

            ArchiveCard("مؤشرات الدقة والتحسن") {
                if (mae == null) {
                    Text("لا توجد قراءات تحتوي على جهد مقاس لحساب مؤشرات الخطأ.", color = Color.Gray)
                } else {
                    MetricLine("MAE", "${fmt(mae * 1000.0, 2)} mV")
                    MetricLine("RMSE", "${fmt((rmse ?: 0.0) * 1000.0, 2)} mV")
                    MetricLine("أكبر خطأ", "${fmt((maxError ?: 0.0) * 1000.0, 2)} mV")
                    val ohmErrors = measured.mapNotNull { r -> r.vMeas?.let { abs(it - (r.v0 + r.current * r.r0)) } }
                    val ohmMae = ohmErrors.takeIf { it.isNotEmpty() }?.average()
                    if (ohmMae != null && ohmMae > 0.0) {
                        val improvement = (ohmMae - mae) / ohmMae * 100.0
                        MetricLine("التحسن مقابل Ohm", "${fmt(improvement, 2)} %", ArchiveGreen)
                    } else {
                        Text("مقارنة التحسن غير متاحة لهذه المجموعة.", color = Color.Gray, fontSize = 12.sp)
                    }
                }
            }

            ArchiveCard("جدول القراءات المحفوظة") {
                if (test.readings.isEmpty()) {
                    Text("لا توجد قراءات في هذه المجموعة بعد.", color = Color.Gray)
                } else {
                    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        Row(Modifier.background(ArchiveNavy)) {
                            listOf("#", "V0", "R0", "I", "T", "Vmeas", "Vpred", "ΔV", "Reff", "B(T)").forEach {
                                TableValue(it, true)
                            }
                        }
                        test.readings.forEachIndexed { index, r ->
                            Row(Modifier.background(if (index % 2 == 0) Color.White else Color(0xFFEFF3F8))) {
                                TableValue(r.index.toString())
                                TableValue(fmt(r.v0, 4))
                                TableValue(fmt(r.r0, 5))
                                TableValue(fmt(r.current, 2))
                                TableValue(fmt(r.temperatureC, 1))
                                TableValue(r.vMeas?.let { fmt(it, 4) } ?: "—")
                                TableValue(fmt(r.vPred, 4))
                                TableValue(r.deltaV?.let { fmt(it, 4) } ?: "—")
                                TableValue(fmt(r.rEff, 5))
                                TableValue(fmt(r.bAtTemp, 4))
                            }
                        }
                    }
                }
            }

            ArchiveCard("الرسوم البيانية والتحليل") {
                if (chartPoints.size < 10) {
                    Text("تظهر الرسوم بعد توفر 10 قراءات على الأقل تحتوي على الجهد المقاس. المتوفر حالياً: ${chartPoints.size}.", color = Color.Gray)
                } else {
                    MiiChartsSection(
                        readings = chartPoints,
                        summary = MiiChartSummary(
                            v0ReferenceV = last?.v0 ?: 0.0,
                            r0Ohm = last?.r0 ?: 0.0,
                            iRefA = last?.iRef ?: 0.0,
                            betaT = last?.bAtTemp ?: 0.0
                        ),
                        minReadingsToPlot = 10
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val uri = createTestPdf(context, test)
                        if (uri != null) {
                            exportMessage = "تم إنشاء PDF. افتح المعاينة ثم استخدم الطباعة من عارض PDF."
                            openDocument(context, uri, "application/pdf")
                        } else exportMessage = "تعذر إنشاء ملف PDF."
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ArchiveBlue),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Print, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp)); Text("PDF / معاينة", fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        val uri = createTestXlsx(context, test)
                        if (uri != null) {
                            exportMessage = "تم تصدير جدول القراءات بصيغة Excel."
                            openDocument(context, uri, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                        } else exportMessage = "تعذر إنشاء ملف Excel."
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ArchiveGreen),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.FileDownload, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp)); Text("تصدير Excel", fontSize = 12.sp)
                }
            }
            exportMessage?.let { Text(it, color = ArchiveGreen, fontSize = 12.sp) }

            OutlinedButton(onClick = onContinueTesting, Modifier.fillMaxWidth()) {
                Text("متابعة إضافة قراءات إلى هذه المجموعة")
            }
        }
    }
}

@Composable
private fun ArchiveCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFDCE4ED))
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = ArchiveBlue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            content()
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String, valueColor: Color = ArchiveNavy) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.DarkGray, fontSize = 13.sp)
        Text(value, color = valueColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun TableValue(value: String, header: Boolean = false) {
    Surface(color = Color.Transparent, border = BorderStroke(.5.dp, Color(0xFFCFD8E3)), modifier = Modifier.width(78.dp)) {
        Box(Modifier.padding(horizontal = 5.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(value, color = if (header) Color.White else Color(0xFF1F2937), fontSize = 10.sp,
                fontWeight = if (header) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
    }
}

private fun fmt(value: Double, decimals: Int): String = String.format(Locale.US, "%.$decimals" + "f", value)

private fun createTestPdf(context: Context, test: BatteryTest): Uri? {
    val document = PdfDocument()
    val pageWidth = 842
    val pageHeight = 595
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = android.graphics.Color.BLACK }
    val titlePaint = Paint(paint).apply { textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val headerPaint = Paint(paint).apply { textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = android.graphics.Color.WHITE }
    val headers = listOf("#", "V0", "R0", "I", "Temp", "Vmeas", "Vpred", "DeltaV", "Reff", "B(T)")
    val colWidth = 78f
    val rowsPerPage = 28
    val pageCount = maxOf(1, (test.readings.size + rowsPerPage - 1) / rowsPerPage)
    for (pageNo in 0 until pageCount) {
        val page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo + 1).create())
        val canvas = page.canvas
        canvas.drawText("MII Battery Analysis - ${test.testName}", 28f, 34f, titlePaint)
        canvas.drawText("Date: ${test.dateText}   Battery: ${test.batteryName}   Type: ${test.batteryType}   Readings: ${test.readings.size}", 28f, 56f, paint)
        val start = pageNo * rowsPerPage
        val end = minOf(test.readings.size, start + rowsPerPage)
        val tableTop = 82f
        canvas.drawRect(25f, tableTop, 25f + colWidth * headers.size, tableTop + 23f, Paint().apply { color = android.graphics.Color.rgb(11, 37, 69) })
        headers.forEachIndexed { i, h -> canvas.drawText(h, 30f + i * colWidth, tableTop + 15f, headerPaint) }
        for (idx in start until end) {
            val r = test.readings[idx]
            val values = listOf(r.index.toString(), fmt(r.v0, 4), fmt(r.r0, 5), fmt(r.current, 2), fmt(r.temperatureC, 1), r.vMeas?.let { fmt(it, 4) } ?: "-", fmt(r.vPred, 4), r.deltaV?.let { fmt(it, 4) } ?: "-", fmt(r.rEff, 5), fmt(r.bAtTemp, 4))
            val y = tableTop + 42f + (idx - start) * 16f
            if ((idx - start) % 2 == 1) canvas.drawRect(25f, y - 12f, 25f + colWidth * headers.size, y + 4f, Paint().apply { color = android.graphics.Color.rgb(239, 243, 248) })
            values.forEachIndexed { i, value -> canvas.drawText(value, 30f + i * colWidth, y, paint) }
        }
        canvas.drawText("Generated by MII Battery Analysis", 28f, pageHeight - 20f, paint)
        document.finishPage(page)
    }
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "MII_${safeFileName(test.batteryNumber)}_report.pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Downloads.RELATIVE_PATH, "Download/MII_Battery")
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
        val uri = context.contentResolver.insert(collection, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { document.writeTo(it) }
        uri
    } catch (_: Exception) { null } finally { document.close() }
}

private fun createTestXlsx(context: Context, test: BatteryTest): Uri? {
    val headers = listOf("Index", "V0_V", "R0_Ohm", "Current_A", "Temperature_C", "Vmeas_V", "Vpred_V", "DeltaV_V", "Reff_Ohm", "B_T", "Iref_A")
    val rows = mutableListOf<List<String>>()
    rows += listOf("Test", test.testName, "Date", test.dateText)
    rows += listOf("Battery", test.batteryName, "Type", test.batteryType)
    rows += listOf("Battery number", test.batteryNumber, "Capacity_Ah", fmt(test.capacityAh, 3))
    rows += headers
    test.readings.forEach { r -> rows += listOf(r.index.toString(), fmt(r.v0, 6), fmt(r.r0, 7), fmt(r.current, 4), fmt(r.temperatureC, 2), r.vMeas?.let { fmt(it, 6) } ?: "", fmt(r.vPred, 6), r.deltaV?.let { fmt(it, 6) } ?: "", fmt(r.rEff, 7), fmt(r.bAtTemp, 6), fmt(r.iRef, 4)) }
    val sheetRows = rows.mapIndexed { rowIndex, row ->
        val cells = row.mapIndexed { colIndex, value ->
            val ref = excelColumn(colIndex + 1) + (rowIndex + 1)
            val number = value.toDoubleOrNull()
            if (number != null && rowIndex >= 4) "<c r=\"$ref\"><v>$value</v></c>"
            else "<c r=\"$ref\" t=\"inlineStr\"><is><t>${xmlEscape(value)}</t></is></c>"
        }.joinToString("")
        "<row r=\"${rowIndex + 1}\">$cells</row>"
    }.joinToString("")
    val entries = linkedMapOf(
        "[Content_Types].xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>",
        "_rels/.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
        "xl/workbook.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"MII Readings\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
        "xl/worksheets/sheet1.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>$sheetRows</sheetData></worksheet>"
    )
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "MII_${safeFileName(test.batteryNumber)}_readings.xlsx")
            put(MediaStore.Downloads.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Downloads.RELATIVE_PATH, "Download/MII_Battery")
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
        val uri = context.contentResolver.insert(collection, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { output ->
            ZipOutputStream(output).use { zip ->
                entries.forEach { (name, content) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            }
        }
        uri
    } catch (_: Exception) { null }
}

private fun openDocument(context: Context, uri: Uri, mimeType: String) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try { context.startActivity(Intent.createChooser(intent, "فتح الملف / معاينته")) }
    catch (_: Exception) {
        val share = Intent(Intent.ACTION_SEND).apply { type = mimeType; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(Intent.createChooser(share, "مشاركة الملف"))
    }
}

private fun safeFileName(value: String): String = value.replace(Regex("[^A-Za-z0-9_-]"), "_")
private fun xmlEscape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
private fun excelColumn(number: Int): String {
    var n = number
    val result = StringBuilder()
    while (n > 0) { val rem = (n - 1) % 26; result.insert(0, ('A'.code + rem).toChar()); n = (n - 1) / 26 }
    return result.toString()
}
