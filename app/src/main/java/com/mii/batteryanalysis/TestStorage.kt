package com.mii.batteryanalysis

import android.content.Context
import com.mii.batteryanalysis.model.BatteryReading
import com.mii.batteryanalysis.model.BatteryTest
import org.json.JSONArray
import org.json.JSONObject

/** Persistent local archive for complete MII test groups and their readings. */
object TestStorage {
    private const val PREFS = "mii_test_archive"
    private const val KEY_TESTS = "saved_tests_json"

    fun load(context: Context): List<BatteryTest> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TESTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val readingsJson = item.optJSONArray("readings") ?: JSONArray()
                    val readings = mutableListOf<BatteryReading>()
                    for (j in 0 until readingsJson.length()) {
                        val r = readingsJson.optJSONObject(j) ?: continue
                        readings += BatteryReading(
                            id = r.optString("id"),
                            index = r.optInt("index"),
                            v0 = r.optDouble("v0"),
                            r0 = r.optDouble("r0"),
                            current = r.optDouble("current"),
                            capacityAh = r.optDouble("capacityAh"),
                            iRef = r.optDouble("iRef"),
                            bRef25C = r.optDouble("bRef25C"),
                            temperatureC = r.optDouble("temperatureC"),
                            bAtTemp = r.optDouble("bAtTemp"),
                            rEff = r.optDouble("rEff"),
                            vPred = r.optDouble("vPred"),
                            vMeas = if (r.isNull("vMeas")) null else r.optDouble("vMeas"),
                            deltaV = if (r.isNull("deltaV")) null else r.optDouble("deltaV"),
                            isSaved = r.optBoolean("isSaved", true)
                        )
                    }
                    add(
                        BatteryTest(
                            id = item.optString("id"),
                            testName = item.optString("testName"),
                            dateText = item.optString("dateText"),
                            batteryNumber = item.optString("batteryNumber"),
                            batteryName = item.optString("batteryName"),
                            batteryType = item.optString("batteryType"),
                            stageNumber = item.optInt("stageNumber", 1),
                            capacityAh = item.optDouble("capacityAh"),
                            readings = readings
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, tests: List<BatteryTest>) {
        val array = JSONArray()
        tests.forEach { test ->
            val readings = JSONArray()
            test.readings.forEach { r ->
                readings.put(JSONObject().apply {
                    put("id", r.id)
                    put("index", r.index)
                    put("v0", r.v0)
                    put("r0", r.r0)
                    put("current", r.current)
                    put("capacityAh", r.capacityAh)
                    put("iRef", r.iRef)
                    put("bRef25C", r.bRef25C)
                    put("temperatureC", r.temperatureC)
                    put("bAtTemp", r.bAtTemp)
                    put("rEff", r.rEff)
                    put("vPred", r.vPred)
                    put("vMeas", r.vMeas ?: JSONObject.NULL)
                    put("deltaV", r.deltaV ?: JSONObject.NULL)
                    put("isSaved", r.isSaved)
                })
            }
            array.put(JSONObject().apply {
                put("id", test.id)
                put("testName", test.testName)
                put("dateText", test.dateText)
                put("batteryNumber", test.batteryNumber)
                put("batteryName", test.batteryName)
                put("batteryType", test.batteryType)
                put("stageNumber", test.stageNumber)
                put("capacityAh", test.capacityAh)
                put("readings", readings)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TESTS, array.toString()).commit()
    }
}
