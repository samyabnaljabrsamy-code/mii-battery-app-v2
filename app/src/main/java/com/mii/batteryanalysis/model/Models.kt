package com.mii.batteryanalysis.model

import java.util.UUID

/**
 * تعريف نوع البطارية ومعامل المعايرة B عند 25°C
 */
data class BatteryProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val bRef25C: Double
)

/**
 * قراءة واحدة داخل الاختبار (تحتفظ بقيمها الأصلية وقت الحفظ)
 */
data class BatteryReading(
    val id: String = UUID.randomUUID().toString(),
    val index: Int,
    val v0: Double,           // الجهد الابتدائي (V)
    val r0: Double,           // المقاومة الابتدائية (Ω)
    val current: Double,      // تيار التشغيل: سالب للتفريغ، موجب للشحن (A)
    val capacityAh: Double,   // سعة البطارية (Ah)
    val iRef: Double,         // التيار المرجعي (A)
    val bRef25C: Double,      // B0 عند 25°C وقت القياس
    val temperatureC: Double, // درجة الحرارة (°C)
    val bAtTemp: Double,      // B(T) المصحح حرارياً
    val rEff: Double,         // المقاومة الفعالة (Ω)
    val vPred: Double,        // الجهد المتوقع (V)
    val vMeas: Double?,       // الجهد المقاس (V)
    val deltaV: Double?,      // فرق الجهد المطلق |Vmeas - Vpred|
    val isSaved: Boolean = false
)

/**
 * محفظة اختبار مستقلة
 */
data class BatteryTest(
    val id: String = UUID.randomUUID().toString(),
    val testName: String,
    val dateText: String,
    val batteryNumber: String,
    val batteryName: String,
    val batteryType: String,
    val stageNumber: Int,
    val capacityAh: Double,
    val readings: MutableList<BatteryReading> = mutableListOf()
)

/**
 * ملخص مؤشرات الخطأ لتحليل مجموعة قراءات
 */
data class ErrorMetrics(
    val mae: Double,
    val rmse: Double,
    val maxError: Double,
    val minError: Double,
    val count: Int
)

/**
 * نتيجة مقارنة مجموعتين (قبل وبعد تعديل B)
 */
data class ComparisonResult(
    val before: ErrorMetrics,
    val after: ErrorMetrics,
    val improvementPercent: Double
)
