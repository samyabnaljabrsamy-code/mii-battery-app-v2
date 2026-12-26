package com.mii.batteryanalysis

import android.content.ContentValues
import android.content.Context
import android.content.Intent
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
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
import java.util.Locale

private val TableHeaderBg = Color(0xFF0B2545)
private val TableAltRowBg = Color(0xFFF4F7FB)
private val TableBorder = Color(0xFFD6DEE8)

@Composable
fun TestReadingsTableDialog(
    test: BatteryTest,
    onDismiss: () -> Unit,
    onContinueTesting: () -> Unit
) {
    val context = LocalContext.current
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val csvContent = remember(test.readings.size) {
        buildReadingsCsv(test)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        containerColor = Color.White,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = test.testName,
                        fontWeight = FontWeight.Bold,
                        color = TableHeaderBg,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "${test.batteryType} • ${test.readings.size} قراءة",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val saved = saveCsvToDownloads(
                                context = context,
                                fileName = "MII_${test.batteryNumber}_readings",
                                csvText = csvContent
                            )
                            statusMessage = if (saved) {
                                "تم تنزيل CSV في Downloads/MII_Battery"
                            } else {
                                "تعذر حفظ الملف"
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تنزيل", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            shareReadingsForPrint(context, test.testName, csvContent)
                            statusMessage = "تم فتح نافذة المشاركة / الطباعة"
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("طباعة", fontSize = 12.sp)
                    }
                }

                statusMessage?.let { msg ->
                    Text(msg, color = Color(0xFF2E9E5B), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                if (test.readings.isEmpty()) {
                    Text("لا توجد قراءات محفوظة داخل هذا الاختبار بعد.", color = Color.Gray, fontSize = 13.sp)
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .horizontalScroll(rememberScrollState())
                            .verticalScroll(rememberScrollState())
                    ) {
                        Column {
                            Row(modifier = Modifier.background(TableHeaderBg)) {
                                val headers = listOf(
                                    "#", "V0 (V)", "R0 (Ω)", "I (A)", "T (°C)",
                                    "Vmeas (V)", "Vpred (V)", "ΔV (V)", "Reff (Ω)"
                                )
                                headers.forEach { h ->
                                    TableCell(text = h, textColor = Color.White, bold = true)
                                }
                            }

                            test.readings.forEachIndexed { idx, r ->
                                val bg = if (idx % 2 == 0) Color.White else TableAltRowBg
                                Row(modifier = Modifier.background(bg)) {
                                    TableCell((idx + 1).toString())
                                    TableCell(fmt(r.v0, 3))
                                    TableCell(fmt(r.r0, 4))
                                    TableCell(fmt(r.current, 2))
                                    TableCell(fmt(r.temperatureC, 1))
                                    TableCell(r.vMeas?.let { fmt(it, 3) } ?: "-")
                                    TableCell(fmt(r.vPred, 3))
                                    TableCell(r.deltaV?.let { fmt(it, 3) } ?: "-")
                                    TableCell(fmt(r.rEff, 4))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onContinueTesting) {
                Text("إضافة قراءة للاختبار")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق")
            }
        }
    )
}

@Composable
private fun TableCell(
    text: String,
    textColor: Color = Color(0xFF1F2937),
    bold: Boolean = false
) {
    Surface(
        color = Color.Transparent,
        border = BorderStroke(0.5.dp, TableBorder),
        modifier = Modifier.width(86.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = textColor,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

private fun fmt(value: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)

private fun buildReadingsCsv(test: BatteryTest): String {
    val sb = StringBuilder()
    sb.appendLine("Index,V0_V,R0_Ohm,Current_A,Temp_C,Vmeas_V,Vpred_V,DeltaV_V,Reff_Ohm")
    test.readings.forEachIndexed { idx, r ->
        sb.appendLine(
            listOf(
                (idx + 1).toString(),
                fmt(r.v0, 4),
                fmt(r.r0, 5),
                fmt(r.current, 3),
                fmt(r.temperatureC, 2),
                r.vMeas?.let { fmt(it, 4) } ?: "",
                fmt(r.vPred, 4),
                r.deltaV?.let { fmt(it, 4) } ?: "",
                fmt(r.rEff, 5)
            ).joinToString(",")
        )
    }
    return sb.toString()
}

private fun saveCsvToDownloads(context: Context, fileName: String, csvText: String): Boolean {
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "$fileName.csv")
        put(MediaStore.Downloads.MIME_TYPE, "text/csv")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/MII_Battery")
        }
    }
    val resolver = context.contentResolver
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Downloads.EXTERNAL_CONTENT_URI
    } else {
        MediaStore.Files.getContentUri("external")
    }
    val uri = resolver.insert(collection, values) ?: return false
    return try {
        resolver.openOutputStream(uri)?.use { out ->
            out.write(csvText.toByteArray(Charsets.UTF_8))
        }
        true
    } catch (_: Exception) {
        false
    }
}

private fun shareReadingsForPrint(context: Context, title: String, content: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "$title - MII Battery Readings")
        putExtra(Intent.EXTRA_TEXT, content)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "طباعة أو مشاركة الجدول").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
