package com.mii.batteryanalysis

import android.content.ContentValues
import android.content.Intent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.provider.MediaStore
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class BatteryReadingPoint(
    val currentA: Double,          // التيار I (سالب للتفريغ، موجب للشحن)
    val measuredVoltageV: Double,  // الجهد المقاس V_meas
    val predictedVoltageV: Double, // الجهد المتوقع V_pred من نموذج MII
    val ohmVoltageV: Double? = null,
    val tdOhmVoltageV: Double? = null,
    val readingIndex: Int = 0,
    val temperatureC: Double? = null,
    val effectiveResistanceOhm: Double? = null,
    val bAtTemp: Double? = null,
    val v0V: Double? = null,
    val r0Ohm: Double? = null,
    val iRefA: Double? = null
)

data class MiiChartSummary(
    val v0ReferenceV: Double = 52.0,
    val r0Ohm: Double = 0.011,
    val iRefA: Double = 50.0,
    val betaT: Double = 0.35
)

private val NavyPrimary = Color(0xFF0D3B66)
private val BlueBar = Color(0xFF3B73B9)
private val OrangeBar = Color(0xFFE67E22)
private val GreenBar = Color(0xFF5D9C3B)
private val DashedPink = Color(0xFFE96B84)
private val GridGray = Color(0xFFE5E7EB)

@Composable
fun MiiChartsSection(
    readings: List<BatteryReadingPoint>,
    summary: MiiChartSummary = MiiChartSummary(),
    minReadingsToPlot: Int = 10,
    modifier: Modifier = Modifier
) {
    if (readings.size < minReadingsToPlot) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, GridGray)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("الرسوم البيانية التحليلية", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = NavyPrimary)
                Spacer(Modifier.height(6.dp))
                Text("يلزم حفظ ${minReadingsToPlot} قراءات على الأقل لبدء الرسم التلقائي (الحالي: ${readings.size}).",
                    style = MaterialTheme.typography.bodyMedium, color = Color.DarkGray)
            }
        }
        return
    }

    val errorsMv = remember(readings) { readings.map { abs(it.measuredVoltageV - it.predictedVoltageV) * 1000.0 } }
    val maeMii = remember(errorsMv) { errorsMv.average() }
    val rmseMii = remember(readings) {
        kotlin.math.sqrt(readings.map { val e = it.measuredVoltageV - it.predictedVoltageV; e * e }.average()) * 1000.0
    }
    val maeOhm = remember(readings) {
        readings.mapNotNull { it.ohmVoltageV?.let { v -> abs(it.measuredVoltageV - v) * 1000.0 } }
            .takeIf { it.isNotEmpty() }?.average()
    }
    val maeTd = remember(readings) {
        readings.mapNotNull { it.tdOhmVoltageV?.let { v -> abs(it.measuredVoltageV - v) * 1000.0 } }
            .takeIf { it.isNotEmpty() }?.average()
    }
    val rmseOhm = remember(readings) {
        val values = readings.mapNotNull { r -> r.ohmVoltageV?.let { (r.measuredVoltageV - it) * 1000.0 } }
        values.takeIf { it.isNotEmpty() }?.let { kotlin.math.sqrt(it.map { e -> e * e }.average()) }
    }
    val rmseTd = remember(readings) {
        val values = readings.mapNotNull { r -> r.tdOhmVoltageV?.let { (r.measuredVoltageV - it) * 1000.0 } }
        values.takeIf { it.isNotEmpty() }?.let { kotlin.math.sqrt(it.map { e -> e * e }.average()) }
    }
    val improvementOhm = maeOhm?.takeIf { it > 0.0 }?.let { (it - maeMii) / it * 100.0 }
    val improvementTd = maeTd?.takeIf { it > 0.0 }?.let { (it - maeMii) / it * 100.0 }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SummaryMetricsCard(readings.size, maeMii, rmseMii, errorsMv.maxOrNull() ?: 0.0, improvementOhm, improvementTd)

        ExportableChartCard("1. دالة التصحيح Φ(x)", "التفريغ بالأزرق والشحن بالأحمر", "mii_phi_correction") {
            PhiCorrectionCanvas()
        }
        ExportableChartCard("2. المقاومة الفعالة مقابل التيار", "Reff (Ω) مقابل I (A) — من القراءات المحفوظة", "mii_effective_resistance") {
            EffectiveResistanceCanvas(readings)
        }
        ExportableChartCard("3. مقارنة دقة النماذج", "MAE (mV) — RMSE (mV): MII ${format2(rmseMii)}${rmseOhm?.let { " | Ohm ${format2(it)}" } ?: ""}${rmseTd?.let { " | TD-Ohm ${format2(it)}" } ?: ""}", "mii_model_accuracy") {
            MaeComparisonCanvas(ohmMae = maeOhm, tdOhmMae = maeTd, miiMae = maeMii)
        }
        ExportableChartCard("4. الجهد المقاس مقابل المتوقع", "Measured Voltage (V) مقابل Predicted Voltage (V)", "mii_measured_predicted") {
            ParityPlotCanvas(readings)
        }
        ExportableChartCard("5. الجهد مقابل رقم القراءة", "الجهد المقاس والمتوقع (V)", "mii_voltage_by_reading") {
            VoltageByReadingCanvas(readings)
        }
        ExportableChartCard("6. الخطأ المطلق مقابل التيار", "Absolute Error (mV) مقابل Current (A) — الخط المتقطع يمثل MAE", "mii_error_by_current") {
            ErrorDistributionCanvas(readings, maeMii)
        }
        ExportableChartCard("7. مقارنة أخطاء الشحن والتفريغ", "الخطأ المطلق (mV) مع فصل اتجاه التيار", "mii_charge_discharge_errors") {
            ChargeDischargeErrorCanvas(readings)
        }
        ExportableChartCard("8. معامل المعايرة المصحح مقابل الحرارة", "B(T) مقابل درجة الحرارة — من بيانات القراءات المحفوظة", "mii_beta_temperature") {
            BetaTemperatureCanvas(readings)
        }
        ExportableChartCard("9. نسبة التحسن في الدقة", "مقارنة MAE لنموذج MII مع النماذج المرجعية المتاحة", "mii_accuracy_improvement") {
            ImprovementCanvas(improvementOhm, improvementTd)
        }
    }
}

@Composable
private fun SummaryMetricsCard(count: Int, mae: Double, rmse: Double, maxError: Double, improvementOhm: Double?, improvementTd: Double?) {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F8FC)),
        border = BorderStroke(1.dp, GridGray), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ملخص دقة النموذج — $count قراءة", fontWeight = FontWeight.Bold, color = NavyPrimary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("MAE", "${format2(mae)} mV")
                MetricCell("RMSE", "${format2(rmse)} mV")
                MetricCell("أكبر خطأ", "${format2(maxError)} mV")
            }
            Text("التحسن مقابل Ohm: ${improvementOhm?.let { format2(it) + "%" } ?: "غير متاح"}    |    مقابل TD-Ohm: ${improvementTd?.let { format2(it) + "%" } ?: "غير متاح"}",
                style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        Text(value, style = MaterialTheme.typography.titleSmall, color = NavyPrimary, fontWeight = FontWeight.Bold)
    }
}

private fun format2(value: Double): String = String.format(java.util.Locale.US, "%.2f", value)

@Composable
private fun ExportableChartCard(
    title: String,
    subtitle: String,
    fileName: String,
    chartContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    var exportedMsg by remember { mutableStateOf<String?>(null) }
    var chartViewRef by remember { mutableStateOf<View?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, GridGray)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, color = NavyPrimary)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = {
                            val view = chartViewRef ?: return@OutlinedButton
                            val saved = saveViewAsPng(context, view, fileName)
                            exportedMsg = if (saved) "تم حفظ PNG في مجلد الصور" else "تعذر الحفظ"
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("PNG", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = {
                            val view = chartViewRef ?: return@OutlinedButton
                            val uri = saveViewAsPdf(context, view, fileName)
                            if (uri != null) {
                                exportedMsg = "تم إنشاء PDF وفتحه للمعاينة والطباعة"
                                openChartPdf(context, uri)
                            } else exportedMsg = "تعذر إنشاء PDF"
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("PDF", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (exportedMsg != null) {
                Spacer(Modifier.height(4.dp))
                Text(exportedMsg!!, style = MaterialTheme.typography.labelSmall, color = GreenBar)
            }

            Spacer(Modifier.height(10.dp))

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .background(Color.White),
                factory = { ctx ->
                    ComposeView(ctx).apply {
                        setContent { chartContent() }
                        chartViewRef = this
                    }
                },
                update = { view ->
                    view.setContent { chartContent() }
                    chartViewRef = view
                }
            )
        }
    }
}

@Composable
private fun MaeComparisonCanvas(ohmMae: Double?, tdOhmMae: Double?, miiMae: Double) {
    val entries = listOfNotNull(
        ohmMae?.let { Triple("Ohm", it, BlueBar) },
        tdOhmMae?.let { Triple("TD-Ohm", it, OrangeBar) },
        Triple("MII", miiMae, GreenBar)
    )
    val maxVal = max(1.0, (entries.maxOfOrNull { it.second } ?: 1.0) * 1.2)

    Column(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            val left = 34f
            val right = size.width - 8f
            val top = 12f
            val bottom = size.height - 12f
            val plotW = right - left
            val plotH = bottom - top
            for (tick in 0..4) {
                val y = bottom - plotH * tick / 4f
                drawLine(GridGray, Offset(left, y), Offset(right, y), 1f)
            }
            drawLine(Color.DarkGray, Offset(left, top), Offset(left, bottom), 2f)
            drawLine(Color.DarkGray, Offset(left, bottom), Offset(right, bottom), 2f)
            val slot = plotW / entries.size
            val barW = slot * 0.48f
            entries.forEachIndexed { i, entry ->
                val h = (entry.second / maxVal * (plotH - 4f)).toFloat().coerceAtLeast(2f)
                val x = left + i * slot + (slot - barW) / 2f
                val y = bottom - h
                drawRect(entry.third, Offset(x, y), Size(barW, h))
                drawRect(Color.DarkGray, Offset(x, y), Size(barW, h), style = Stroke(1.2f))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            entries.forEach { (label, value, color) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 5.dp)) {
                    Box(Modifier.size(8.dp).background(color, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text("$label: ${"%.2f".format(value)} mV", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ErrorDistributionCanvas(readings: List<BatteryReadingPoint>, maeMv: Double) {
    val minI = readings.minOf { it.currentA }
    val maxI = max(minI + 1.0, readings.maxOf { it.currentA })
    val errors = readings.map { abs(it.measuredVoltageV - it.predictedVoltageV) * 1000.0 }
    val maxE = max(maeMv * 1.5, (errors.maxOrNull() ?: 10.0) * 1.15)

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp)
    ) {
        drawRect(Color.Black, topLeft = Offset.Zero, size = size, style = Stroke(1.5f))
        for (g in 1..4) {
            val gy = size.height * g / 5f
            drawLine(GridGray, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
        }
        drawLine(Color.DarkGray, Offset(0f, size.height), Offset(size.width, size.height), 2f)

        val maeY = (size.height * (1.0 - (maeMv / maxE))).toFloat().coerceIn(0f, size.height)
        drawDashedLine(DashedPink, Offset(0f, maeY), Offset(size.width, maeY), strokeWidth = 4f)

        readings.forEachIndexed { idx, r ->
            val nx = ((r.currentA - minI) / (maxI - minI)).toFloat().coerceIn(0f, 1f)
            val ny = (errors[idx] / maxE).toFloat().coerceIn(0f, 1f)
            val center = Offset(nx * size.width, size.height * (1f - ny))
            drawCircle(BlueBar, radius = 8f, center = center)
            drawCircle(Color.Black, radius = 8f, center = center, style = Stroke(2f))
        }
    }
}

@Composable
private fun ParityPlotCanvas(readings: List<BatteryReadingPoint>) {
    val minV = min(readings.minOf { it.measuredVoltageV }, readings.minOf { it.predictedVoltageV })
    val maxV = max(minV + 0.05, max(readings.maxOf { it.measuredVoltageV }, readings.maxOf { it.predictedVoltageV }))

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp)
    ) {
        drawRect(Color.Black, topLeft = Offset.Zero, size = size, style = Stroke(1.5f))
        for (g in 1..4) {
            val x = size.width * g / 5f
            val y = size.height * g / 5f
            drawLine(GridGray, Offset(x, 0f), Offset(x, size.height), 1f)
            drawLine(GridGray, Offset(0f, y), Offset(size.width, y), 1f)
        }
        drawDashedLine(DashedPink, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 3f)

        readings.forEach { r ->
            val x = (((r.measuredVoltageV - minV) / (maxV - minV)) * size.width).toFloat().coerceIn(0f, size.width)
            val y = (size.height * (1.0 - ((r.predictedVoltageV - minV) / (maxV - minV)))).toFloat().coerceIn(0f, size.height)
            val center = Offset(x, y)
            drawCircle(BlueBar, radius = 8f, center = center)
            drawCircle(Color.Black, radius = 8f, center = center, style = Stroke(2f))
        }
    }
}

@Composable
private fun ChargeDischargeCanvas(readings: List<BatteryReadingPoint>, v0Reference: Double) {
    val discharge = remember(readings) { readings.filter { it.currentA < 0.0 }.sortedBy { it.currentA } }
    val charge = remember(readings) { readings.filter { it.currentA > 0.0 }.sortedBy { it.currentA } }
    val allCurrents = readings.map { it.currentA }
    val minI = min(allCurrents.minOrNull() ?: -1.0, 0.0)
    val maxI = max(allCurrents.maxOrNull() ?: 1.0, 0.0)
    val minV = min(v0Reference, readings.minOf { it.measuredVoltageV }) - 0.25
    val maxV = max(v0Reference, readings.maxOf { it.measuredVoltageV }) + 0.25
    val spanI = (maxI - minI).takeIf { it > 1e-9 } ?: 1.0
    val spanV = (maxV - minV).takeIf { it > 1e-9 } ?: 1.0

    Column(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxWidth().weight(1f).padding(10.dp)) {
            val left = 8f
            val top = 8f
            val plotW = size.width - 16f
            val plotH = size.height - 16f
            for (g in 0..4) {
                val y = top + plotH * g / 4f
                drawLine(GridGray, Offset(left, y), Offset(left + plotW, y), 1f)
            }
            val zeroX = left + ((0.0 - minI) / spanI * plotW).toFloat()
            drawLine(Color.DarkGray, Offset(zeroX, top), Offset(zeroX, top + plotH), 1.5f)
            val v0Y = top + (1.0 - (v0Reference - minV) / spanV).toFloat() * plotH
            drawDashedLine(Color.DarkGray, Offset(left, v0Y), Offset(left + plotW, v0Y), 2.5f)

            fun drawSeries(points: List<BatteryReadingPoint>, color: Color) {
                if (points.isEmpty()) return
                val path = Path()
                points.forEachIndexed { index, point ->
                    val x = left + ((point.currentA - minI) / spanI * plotW).toFloat()
                    val y = top + (1.0 - (point.measuredVoltageV - minV) / spanV).toFloat() * plotH
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(color, radius = 5.5f, center = Offset(x, y))
                }
                drawPath(path, color, style = Stroke(width = 3.5f))
            }
            drawSeries(discharge, BlueBar)
            drawSeries(charge, OrangeBar)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            LegendDot(BlueBar, "تفريغ (I < 0)")
            Spacer(Modifier.width(18.dp))
            LegendDot(OrangeBar, "شحن (I > 0)")
            Spacer(Modifier.width(18.dp))
            LegendDot(Color.DarkGray, "V0")
        }
    }
}

@Composable
private fun PhiCorrectionCanvas() {
    val discharge = (0..120).map { -3.0 + it * 6.0 / 120.0 }.map { x -> x to (if (kotlin.math.abs(x) < 1e-8) 1.0 else (1.0 - kotlin.math.exp(-x)) / x) }
    val charge = (0..120).map { -3.0 + it * 6.0 / 120.0 }.map { x -> x to (if (kotlin.math.abs(x) < 1e-8) 1.0 else (kotlin.math.exp(x) - 1.0) / x) }
    DualSeriesCanvas(discharge, charge, BlueBar, Color(0xFFC62828), -3.0, 3.0, 0.0, 2.8)
}

@Composable
private fun EffectiveResistanceCanvas(readings: List<BatteryReadingPoint>) {
    val pts = readings.mapNotNull { r -> r.effectiveResistanceOhm?.let { r.currentA to it } }
    if (pts.isEmpty()) EmptyChartMessage("لا تتوفر قيم المقاومة الفعالة لهذه القراءات")
    else ScatterSeriesCanvas(pts, BlueBar, "Reff (Ω)")
}

@Composable
private fun VoltageByReadingCanvas(readings: List<BatteryReadingPoint>) {
    val measured = readings.map { (it.readingIndex.toDouble()) to it.measuredVoltageV }
    val predicted = readings.map { (it.readingIndex.toDouble()) to it.predictedVoltageV }
    DualSeriesCanvas(measured, predicted, BlueBar, OrangeBar,
        min(readings.minOf { it.readingIndex }.toDouble(), 1.0), max(readings.maxOf { it.readingIndex }.toDouble(), 2.0),
        min(readings.minOf { min(it.measuredVoltageV, it.predictedVoltageV) }, readings.minOf { min(it.measuredVoltageV, it.predictedVoltageV) }) - 0.05,
        readings.maxOf { max(it.measuredVoltageV, it.predictedVoltageV) } + 0.05)
}

@Composable
private fun ChargeDischargeErrorCanvas(readings: List<BatteryReadingPoint>) {
    val discharge = readings.filter { it.currentA < 0.0 }.map { it.currentA to abs(it.measuredVoltageV - it.predictedVoltageV) * 1000.0 }
    val charge = readings.filter { it.currentA > 0.0 }.map { it.currentA to abs(it.measuredVoltageV - it.predictedVoltageV) * 1000.0 }
    DualSeriesCanvas(discharge, charge, BlueBar, OrangeBar)
}

@Composable
private fun BetaTemperatureCanvas(readings: List<BatteryReadingPoint>) {
    val points = readings.mapNotNull { r ->
        val temp = r.temperatureC
        val beta = r.bAtTemp
        if (temp != null && beta != null) temp to beta else null
    }
    if (points.isEmpty()) EmptyChartMessage("لا تتوفر بيانات درجة الحرارة ومعامل B لهذه القراءات")
    else ScatterSeriesCanvas(points, GreenBar, "B(T)")
}

@Composable
private fun ImprovementCanvas(ohm: Double?, td: Double?) {
    val values = listOfNotNull(ohm?.let { "Ohm" to it }, td?.let { "TD-Ohm" to it })
    if (values.isEmpty()) EmptyChartMessage("لا تتوفر بيانات مرجعية لحساب نسبة التحسن")
    else {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            values.forEachIndexed { index, pair ->
                val color = if (index == 0) BlueBar else OrangeBar
                Text("${pair.first}: ${format2(pair.second)}%", color = color, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(progress = (pair.second.coerceIn(0.0, 100.0) / 100.0).toFloat(), modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 5.dp), color = color)
            }
            Text("القيمة الموجبة تعني تحسناً، والسالبة تعني تراجعاً.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        }
    }
}

@Composable
private fun EmptyChartMessage(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(message, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DualSeriesCanvas(
    first: List<Pair<Double, Double>>, second: List<Pair<Double, Double>>,
    firstColor: Color, secondColor: Color,
    forcedMinX: Double? = null, forcedMaxX: Double? = null,
    forcedMinY: Double? = null, forcedMaxY: Double? = null
) {
    val all = first + second
    if (all.isEmpty()) { EmptyChartMessage("لا توجد بيانات كافية للرسم"); return }
    val minX = forcedMinX ?: min(all.minOf { it.first }, 0.0)
    val maxX = forcedMaxX ?: max(all.maxOf { it.first }, minX + 1.0)
    val minY = forcedMinY ?: min(all.minOf { it.second }, 0.0)
    val maxY = forcedMaxY ?: max(all.maxOf { it.second }, minY + 1.0)
    Canvas(Modifier.fillMaxSize().padding(12.dp)) {
        val l = 8f; val t = 8f; val w = size.width - 16f; val h = size.height - 16f
        for (i in 0..5) {
            val y = t + h * i / 5f; drawLine(GridGray, Offset(l, y), Offset(l + w, y), 1f)
            val x = l + w * i / 5f; drawLine(GridGray, Offset(x, t), Offset(x, t + h), 1f)
        }
        fun draw(points: List<Pair<Double, Double>>, color: Color) {
            if (points.isEmpty()) return
            val sorted = points.sortedBy { it.first }; val path = Path()
            sorted.forEachIndexed { i, p ->
                val x = l + ((p.first - minX) / (maxX - minX)).toFloat() * w
                val y = t + (1f - ((p.second - minY) / (maxY - minY)).toFloat()) * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                drawCircle(color, 4.5f, Offset(x, y))
            }
            drawPath(path, color, style = Stroke(3f))
        }
        draw(first, firstColor); draw(second, secondColor)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        LegendDot(firstColor, "السلسلة الأولى"); Spacer(Modifier.width(16.dp)); LegendDot(secondColor, "السلسلة الثانية")
    }
}

@Composable
private fun ScatterSeriesCanvas(points: List<Pair<Double, Double>>, color: Color, label: String) {
    if (points.isEmpty()) { EmptyChartMessage("لا توجد بيانات"); return }
    val minX = points.minOf { it.first }; val maxX = max(points.maxOf { it.first }, minX + 1e-6)
    val minY = points.minOf { it.second }; val maxY = max(points.maxOf { it.second }, minY + 1e-6)
    Canvas(Modifier.fillMaxSize().padding(12.dp)) {
        val l = 8f; val t = 8f; val w = size.width - 16f; val h = size.height - 16f
        for (i in 0..5) { val y = t + h * i / 5f; drawLine(GridGray, Offset(l, y), Offset(l+w, y), 1f); val x=l+w*i/5f; drawLine(GridGray, Offset(x,t), Offset(x,t+h),1f) }
        points.forEach { p ->
            val x = l + ((p.first-minX)/(maxX-minX)).toFloat()*w
            val y = t + (1f-((p.second-minY)/(maxY-minY)).toFloat())*h
            drawCircle(color, 6f, Offset(x,y)); drawCircle(Color.Black, 6f, Offset(x,y), style=Stroke(1.3f))
        }
    }
    Text(label, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, RoundedCornerShape(50)))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.DarkGray)
    }
}

private fun DrawScope.drawDashedLine(
    color: Color,
    start: Offset,
    end: Offset,
    strokeWidth: Float
) {
    val intervals = floatArrayOf(14f, 10f)
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = strokeWidth,
        pathEffect = PathEffect.dashPathEffect(intervals, 0f)
    )
}

private fun saveViewAsPng(context: Context, view: View, fileName: String): Boolean {
    if (view.width <= 0 || view.height <= 0) return false
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    view.draw(canvas)

    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MII_Battery")
        }
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        context.contentResolver.openOutputStream(uri)?.use { out: OutputStream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        true
    } catch (_: Exception) {
        false
    }
}


private fun saveViewAsPdf(context: Context, view: View, fileName: String): android.net.Uri? {
    if (view.width <= 0 || view.height <= 0) return null
    val scale = 2
    val bitmap = Bitmap.createBitmap(view.width * scale, view.height * scale, Bitmap.Config.ARGB_8888)
    val bitmapCanvas = android.graphics.Canvas(bitmap)
    bitmapCanvas.scale(scale.toFloat(), scale.toFloat())
    view.draw(bitmapCanvas)

    val document = PdfDocument()
    return try {
        val pageWidth = 842
        val pageHeight = 595
        val page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        val margin = 24f
        val availableWidth = pageWidth - margin * 2
        val availableHeight = pageHeight - margin * 2
        val factor = min(availableWidth / bitmap.width, availableHeight / bitmap.height)
        val drawWidth = bitmap.width * factor
        val drawHeight = bitmap.height * factor
        val left = (pageWidth - drawWidth) / 2f
        val top = (pageHeight - drawHeight) / 2f
        page.canvas.drawColor(android.graphics.Color.WHITE)
        page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(left, top, left + drawWidth, top + drawHeight), android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG))
        document.finishPage(page)

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "${fileName}.pdf")
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Downloads.RELATIVE_PATH, "Download/MII_Battery/Charts")
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
        val uri = context.contentResolver.insert(collection, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { document.writeTo(it) }
        uri
    } catch (_: Exception) {
        null
    } finally {
        document.close()
        bitmap.recycle()
    }
}

private fun openChartPdf(context: Context, uri: android.net.Uri) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "معاينة الرسم / الطباعة"))
    } catch (_: Exception) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(share, "مشاركة الرسم PDF"))
    }
}
