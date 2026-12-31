package com.mii.batteryanalysis

import android.content.Context
import com.mii.batteryanalysis.model.BatteryProfile
import org.json.JSONArray
import org.json.JSONObject

/** Persistent local storage for battery profiles and their calibration coefficients. */
object BatteryProfileStorage {
    private const val PREFS_NAME = "mii_battery_profiles"
    private const val KEY_PROFILES = "profiles_json"

    private fun defaultProfiles(): List<BatteryProfile> = listOf(
        BatteryProfile(name = "LiFePO4", bRef25C = 0.50),
        BatteryProfile(name = "Li-ion", bRef25C = 0.35),
        BatteryProfile(name = "Lead-Acid", bRef25C = 0.166)
    )

    fun load(context: Context): List<BatteryProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROFILES, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultProfiles()
            save(context, defaults)
            return defaults
        }

        return try {
            val array = JSONArray(raw)
            val loaded = mutableListOf<BatteryProfile>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                val coefficient = item.optDouble("bRef25C", Double.NaN)
                if (name.isNotEmpty() && coefficient.isFinite() && coefficient >= 0.0) {
                    loaded += BatteryProfile(
                        id = item.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                        name = name,
                        bRef25C = coefficient
                    )
                }
            }
            if (loaded.isEmpty()) defaultProfiles() else loaded
        } catch (_: Exception) {
            defaultProfiles()
        }
    }

    fun save(context: Context, profiles: List<BatteryProfile>): Boolean {
        return try {
            val array = JSONArray()
            profiles.forEach { profile ->
                array.put(JSONObject().apply {
                    put("id", profile.id)
                    put("name", profile.name)
                    put("bRef25C", profile.bRef25C)
                })
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PROFILES, array.toString())
                .commit()
        } catch (_: Exception) {
            false
        }
    }
}
