package com.glassedit.app.processing.utility

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedRecipePreset(
    val id: String,
    val name: String,
    val photocopyMode: String = "ORIGINAL",
    val targetSizeKb: Int = 0,
    val watermarkText: String = "",
    val autoTrimBorders: Boolean = false,
)

/**
 * Lightweight SharedPreferences store for one-tap repeatable offline editing recipes.
 */
object RecipeStore {
    private const val PREF_NAME = "croply_recipes"
    private const val KEY_LIST = "recipes_json"

    fun loadAll(context: Context): List<SavedRecipePreset> {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LIST, null) ?: return defaultRecipes()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<SavedRecipePreset>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    SavedRecipePreset(
                        id = o.optString("id", "r_$i"),
                        name = o.optString("name", "Recipe ${i + 1}"),
                        photocopyMode = o.optString("mode", "ORIGINAL"),
                        targetSizeKb = o.optInt("kb", 0),
                        watermarkText = o.optString("wm", ""),
                        autoTrimBorders = o.optBoolean("trim", false),
                    )
                )
            }
            if (list.isEmpty()) defaultRecipes() else list
        } catch (_: Throwable) {
            defaultRecipes()
        }
    }

    fun saveAll(context: Context, recipes: List<SavedRecipePreset>) {
        val arr = JSONArray()
        recipes.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("mode", r.photocopyMode)
                    .put("kb", r.targetSizeKb)
                    .put("wm", r.watermarkText)
                    .put("trim", r.autoTrimBorders)
            )
        }
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    private fun defaultRecipes(): List<SavedRecipePreset> = listOf(
        SavedRecipePreset("ecitizen_200", "Portal Upload (200 KB)", "ORIGINAL", 200, "", true),
        SavedRecipePreset("photocopy_bw", "Crisp B&W Photocopy", "BW_PHOTOCOPY", 300, "", true),
        SavedRecipePreset("id_copy_wm", "ID Copy + Watermark", "MAGIC_COLOR", 500, "FOR VERIFICATION ONLY", false),
    )
}
