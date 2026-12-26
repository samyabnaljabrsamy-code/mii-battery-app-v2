package com.mii.batteryanalysis.engine

import com.mii.batteryanalysis.model.BatteryReading
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

object MiiCalculator {
    private const val GAS_CONSTANT_R = 8.314462618 // J/(mol*K)
    private const val REF_TEMP_K = 298.15        // 25°C بالكلفن
    const val ACTIVATION_ENERGY_EA = 22700.0     // طاقة التنشيط الصحيحة (J/mol)

    data class CalculationOutput(
        val bAtTemp: Double,
        val rEff: Double,
        val vPred: Double,
        val deltaV: Double?,
        val errorMessage: String? = null
    )

    data class Metrics(
        val count: Int,
        val mae: Double,
        val rmse: Double,
        val maxError: Double,
        val minError: Double
    )

    fun calculateDefaultIRef(capacityAh: Double, cRate: Double): Double =
        (capacityAh * cRate).coerceAtLeast(0.001)

    /**
     * علاقة أرهينيوس لحساب معامل المعايرة β(T) عند أي درجة حرارة مئوية
     */
    fun computeBetaAtTemp(
        bRef25C: Double,
        tempC: Double,
        thermalEnabled: Boolean
    ): Double {
        if (!thermalEnabled) return bRef25C
        val tempK = (tempC + 273.15).coerceAtLeast(1.0)
        val exponent = (ACTIVATION_ENERGY_EA / GAS_CONSTANT_R) * ((1.0 / REF_TEMP_K) - (1.0 / tempK))
        return bRef25C * exp(exponent.coerceIn(-20.0, 20.0))
    }

    /**
     * الحساب الرئيسي لنموذج MII (تفريغ I < 0 / شحن I > 0)
     */
    fun calculate(
        v0: Double,
        r0: Double,
        current: Double,
        iRef: Double,
        bRef25C: Double,
        tempC: Double,
        vMeas: Double?,
        thermalEnabled: Boolean
    ): CalculationOutput {
        if (v0 <= 0.0 || r0 < 0.0 || iRef <= 0.0 || bRef25C <= 0.0) {
            return CalculationOutput(
                bAtTemp = bRef25C,
                rEff = r0,
                vPred = v0,
                deltaV = null,
                errorMessage = "تأكد من إدخال قيم موجبة وصحيحة لـ V0 و R0 و Iref و B."
            )
        }

        // 1. حساب β(T) تلقائياً وفق علاقة أرهينيوس
        val bAtTemp = computeBetaAtTemp(bRef25C, tempC, thermalEnabled)

        val iAbs = abs(current)
        val x = (bAtTemp * iAbs) / iRef

        // 2. حساب معامل التعديل Phi حسب حالة الشحن أو التفريغ
        val phi = if (x < 1e-6) {
            1.0
        } else if (current < 0.0) {
            // تفريغ: (1 - e^-x) / x
            (1.0 - exp(-x)) / x
        } else {
            // شحن: (e^+x - 1) / x
            (exp(x.coerceAtMost(50.0)) - 1.0) / x
        }

        // 3. المقاومة الفعالة والجهد المتوقع
        val rEff = r0 * phi
        val vPred = if (current < 0.0) {
            v0 - (iAbs * rEff)
        } else {
            v0 + (iAbs * rEff)
        }

        val deltaV = vMeas?.let { abs(it - vPred) }

        return CalculationOutput(
            bAtTemp = bAtTemp,
            rEff = rEff,
            vPred = vPred,
            deltaV = deltaV,
            errorMessage = null
        )
    }

    fun computeMetrics(readings: List<BatteryReading>): Metrics? {
        val errors = readings.mapNotNull { r ->
            r.vMeas?.let { abs(it - r.vPred) }
        }
        if (errors.isEmpty()) return null
        val mae = errors.average()
        val rmse = sqrt(errors.map { it.pow(2) }.average())
        return Metrics(
            count = errors.size,
            mae = mae,
            rmse = rmse,
            maxError = errors.maxOrNull() ?: 0.0,
            minError = errors.minOrNull() ?: 0.0
        )
    }
}
