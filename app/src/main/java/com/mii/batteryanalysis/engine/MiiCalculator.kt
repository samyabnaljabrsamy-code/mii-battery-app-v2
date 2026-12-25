package com.mii.batteryanalysis.engine

import com.mii.batteryanalysis.model.BatteryReading
import com.mii.batteryanalysis.model.ComparisonResult
import com.mii.batteryanalysis.model.ErrorMetrics
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

object MiiCalculator {

    // الثوابت الفيزيائية المعتمدة لنموذج MII
    const val EA_J_PER_MOL = 227000.0
    const val R_GAS = 8.314462618
    const val T0_CELSIUS = 25.0
    const val T0_KELVIN = T0_CELSIUS + 273.15 // 298.15 K

    // القيم الافتراضية المرجعية للبطاريات عند 25°C
    val DEFAULT_B_VALUES = mapOf(
        "LiFePO4" to 0.50,
        "Li-ion" to 0.35
    )

    data class CalculationOutput(
        val bAtTemp: Double,
        val rEff: Double,
        val vPred: Double,
        val deltaV: Double?,
        val deltaVPercent: Double?,
        val errorMessage: String? = null
    )

    /**
     * حساب التيار المرجعي Iref انطلاقاً من سعة البطارية (افتراضياً 1C)
     */
    fun calculateDefaultIRef(capacityAh: Double, cRate: Double = 1.0): Double {
        if (capacityAh <= 0.0 || cRate <= 0.0) return 0.0
        return capacityAh * cRate
    }

    /**
     * التصحيح الحراري لمعامل B باستخدام علاقة أرهينيوس
     * B(T) = B0 * exp( (Ea / R) * (1/T0 - 1/T) )
     */
    fun calculateBAtTemperature(
        b0: Double,
        temperatureC: Double,
        enableThermalCorrection: Boolean = true
    ): Double {
        if (!enableThermalCorrection) return b0
        val tKelvin = temperatureC + 273.15
        if (tKelvin <= 0.0) return b0

        val exponent = (EA_J_PER_MOL / R_GAS) * ((1.0 / T0_KELVIN) - (1.0 / tKelvin))
        val safeExponent = exponent.coerceIn(-50.0, 50.0)
        return b0 * exp(safeExponent)
    }

    /**
     * الحساب الكامل لنموذج MII مع التعامل التلقائي مع الإشارة:
     * - تيار سالب (currentI < 0): تفريغ -> Vpred = V0 - |I| * Reff
     * - تيار موجب (currentI > 0): شحن   -> Vpred = V0 + |I| * Reff
     * - صفر: Vpred = V0
     */
    fun calculate(
        v0: Double,
        r0: Double,
        currentI: Double,
        iRef: Double,
        b0: Double,
        temperatureC: Double,
        vMeas: Double? = null,
        enableThermalCorrection: Boolean = true
    ): CalculationOutput {
        if (iRef <= 0.0) {
            return CalculationOutput(
                bAtTemp = 0.0,
                rEff = 0.0,
                vPred = 0.0,
                deltaV = null,
                deltaVPercent = null,
                errorMessage = "يجب أن يكون التيار المرجعي Iref أكبر من الصفر"
            )
        }
        if (temperatureC + 273.15 <= 0.0) {
            return CalculationOutput(
                bAtTemp = 0.0,
                rEff = 0.0,
                vPred = 0.0,
                deltaV = null,
                deltaVPercent = null,
                errorMessage = "درجة الحرارة غير صالحة"
            )
        }
        if (r0 < 0.0) {
            return CalculationOutput(
                bAtTemp = 0.0,
                rEff = 0.0,
                vPred = 0.0,
                deltaV = null,
                deltaVPercent = null,
                errorMessage = "المقاومة الابتدائية R0 لا يمكن أن تكون سالبة"
            )
        }

        val bAtTemp = calculateBAtTemperature(b0, temperatureC, enableThermalCorrection)
        val absI = abs(currentI)
        val u = (bAtTemp * (absI / iRef)).coerceIn(0.0, 50.0)

        val dampingFactor = if (u < 1e-6) {
            1.0 - (u / 2.0)
        } else {
            (1.0 - exp(-u)) / u
        }

        val rEff = r0 * dampingFactor
        val vPred = when {
            currentI < 0.0 -> v0 - (absI * rEff) // تفريغ تلقائي
            currentI > 0.0 -> v0 + (absI * rEff) // شحن
            else -> v0
        }

        val deltaV = vMeas?.let { abs(it - vPred) }
        val deltaVPercent = if (deltaV != null && abs(vPred) > 1e-9) {
            (deltaV / abs(vPred)) * 100.0
        } else null

        return CalculationOutput(
            bAtTemp = bAtTemp,
            rEff = rEff,
            vPred = vPred,
            deltaV = deltaV,
            deltaVPercent = deltaVPercent
        )
    }

    /**
     * حساب مؤشرات الخطأ لمجموعة قراءات تحتوي على Vmeas
     */
    fun computeMetrics(readings: List<BatteryReading>): ErrorMetrics? {
        val errors = readings.mapNotNull { r ->
            r.vMeas?.let { abs(it - r.vPred) }
        }
        if (errors.isEmpty()) return null

        val mae = errors.average()
        val rmse = sqrt(errors.map { it * it }.average())
        val maxError = errors.maxOrNull() ?: 0.0
        val minError = errors.minOrNull() ?: 0.0

        return ErrorMetrics(
            mae = mae,
            rmse = rmse,
            maxError = maxError,
            minError = minError,
            count = errors.size
        )
    }

    /**
     * مقارنة مجموعتين وحساب نسبة التحسن بناءً على MAE
     */
    fun compareGroups(before: List<BatteryReading>, after: List<BatteryReading>): ComparisonResult? {
        val mBefore = computeMetrics(before) ?: return null
        val mAfter = computeMetrics(after) ?: return null
        val improvement = if (mBefore.mae > 1e-9) {
            ((mBefore.mae - mAfter.mae) / mBefore.mae) * 100.0
        } else 0.0

        return ComparisonResult(before = mBefore, after = mAfter, improvementPercent = improvement)
    }
}
