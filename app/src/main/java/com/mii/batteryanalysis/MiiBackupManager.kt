package com.mii.batteryanalysis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Creates and restores a portable MII backup file. */
object MiiBackupManager {
    private const val BACKUP_FORMAT = "MII_BATTERY_ANALYSIS_BACKUP"
    private const val FORMAT_VERSION = 1

    private const val TEST_PREFS = "mii_test_archive"
    private const val TESTS_KEY = "saved_tests_json"
    private const val PROFILE_PREFS = "mii_battery_profiles"
    private const val PROFILES_KEY = "profiles_json"
    private const val SETTINGS_PREFS = "mii_app_settings"
    private const val THERMAL_KEY = "thermal_correction_enabled"

    data class RestoreSummary(
        val testCount: Int,
        val readingCount: Int,
        val batteryProfileCount: Int
    )

    /** Returns the complete backup as UTF-8 JSON text. */
    fun createBackup(context: Context): String {
        val testPrefs = context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
        val profilePrefs = context.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
        val settingsPrefs = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)

        val testsRaw = testPrefs.getString(TESTS_KEY, "[]") ?: "[]"
        val profilesRaw = profilePrefs.getString(PROFILES_KEY, null)
            ?: JSONArray().put(
                JSONObject()
                    .put("id", "default-lifepo4")
                    .put("name", "LiFePO4")
                    .put("bRef25C", 0.50)
            ).put(
                JSONObject()
                    .put("id", "default-li-ion")
                    .put("name", "Li-ion")
                    .put("bRef25C", 0.35)
            ).put(
                JSONObject()
                    .put("id", "default-lead-acid")
                    .put("name", "Lead-Acid")
                    .put("bRef25C", 0.166)
            ).toString()

        // Parse before packaging so a damaged local archive is never exported as a valid backup.
        val testsArray = JSONArray(testsRaw)
        val profilesArray = JSONArray(profilesRaw)

        return JSONObject()
            .put("backupFormat", BACKUP_FORMAT)
            .put("formatVersion", FORMAT_VERSION)
            .put("appId", context.packageName)
            .put("createdAt", System.currentTimeMillis())
            .put("tests", testsArray)
            .put("batteryProfiles", profilesArray)
            .put(
                "settings",
                JSONObject().put(
                    "thermalCorrectionEnabled",
                    settingsPrefs.getBoolean(THERMAL_KEY, true)
                )
            )
            .toString(2)
    }

    /** Validates the whole file before replacing any locally stored data. */
    fun restoreBackup(context: Context, backupText: String): RestoreSummary {
        val root = JSONObject(backupText)
        require(root.optString("backupFormat") == BACKUP_FORMAT) {
            "هذا الملف ليس نسخة احتياطية صالحة لتطبيق MII."
        }
        require(root.optInt("formatVersion", -1) == FORMAT_VERSION) {
            "إصدار ملف النسخة الاحتياطية غير مدعوم."
        }
        require(root.optString("appId") == context.packageName) {
            "هذه النسخة لا تخص هذا التطبيق."
        }

        val tests = root.optJSONArray("tests")
            ?: throw IllegalArgumentException("ملف النسخة لا يحتوي على أرشيف الاختبارات.")
        val profiles = root.optJSONArray("batteryProfiles")
            ?: throw IllegalArgumentException("ملف النسخة لا يحتوي على أنواع البطاريات.")
        val settings = root.optJSONObject("settings")
            ?: throw IllegalArgumentException("ملف النسخة لا يحتوي على الإعدادات.")

        require(profiles.length() > 0) { "لا توجد أنواع بطاريات في ملف النسخة." }
        for (i in 0 until profiles.length()) {
            val profile = profiles.optJSONObject(i)
                ?: throw IllegalArgumentException("بيانات أحد أنواع البطاريات غير صالحة.")
            require(profile.optString("name").isNotBlank()) {
                "يوجد نوع بطارية بلا اسم في ملف النسخة."
            }
            val coefficient = profile.optDouble("bRef25C", Double.NaN)
            require(coefficient.isFinite() && coefficient >= 0.0) {
                "قيمة معامل المعايرة B في ملف النسخة غير صالحة."
            }
        }

        var readingCount = 0
        for (i in 0 until tests.length()) {
            val test = tests.optJSONObject(i)
                ?: throw IllegalArgumentException("بيانات أحد الاختبارات غير صالحة.")
            val readings = test.optJSONArray("readings")
                ?: throw IllegalArgumentException("أحد الاختبارات لا يحتوي على قائمة القراءات.")
            readingCount += readings.length()
        }

        val thermalEnabled = settings.optBoolean("thermalCorrectionEnabled", true)
        val profileSaved = context.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
            .edit().putString(PROFILES_KEY, profiles.toString()).commit()
        require(profileSaved) { "تعذر حفظ أنواع البطاريات على الجهاز." }

        val testsSaved = context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
            .edit().putString(TESTS_KEY, tests.toString()).commit()
        require(testsSaved) { "تعذر حفظ أرشيف الاختبارات على الجهاز." }

        val settingsSaved = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(THERMAL_KEY, thermalEnabled).commit()
        require(settingsSaved) { "تعذر حفظ إعدادات التطبيق على الجهاز." }

        return RestoreSummary(
            testCount = tests.length(),
            readingCount = readingCount,
            batteryProfileCount = profiles.length()
        )
    }
}
