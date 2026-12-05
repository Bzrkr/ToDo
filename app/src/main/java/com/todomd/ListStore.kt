package com.todomd

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

data class CustomList(
    val id: String,
    val name: String,
    val icon: String,
    val badgeColorHex: String,
    val iconBgHex: String,
    val folder: String
) {
    fun badgeColor(): Int = runCatching { Color.parseColor(badgeColorHex) }.getOrDefault(Pal.BLUE)
    fun iconBgColor(): Int = runCatching { Color.parseColor(iconBgHex) }.getOrDefault(Pal.CARD)
}

/**
 * Хранилище папок («Работа», «Дом», «Хобби» и др.) и пользовательских списков («МОИ СПИСКИ»).
 */
class ListStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "saveddo_lists_v1"
        private const val KEY_FOLDERS = "folders_json"
        private const val KEY_LISTS = "lists_json"
        const val FOLDER_ALL = "Все"

        val COLOR_PRESETS: List<Pair<String, String>> = listOf(
            "#7A6232" to "#463D25", // warm amber/gold
            "#1FA85B" to "#223E36", // emerald green
            "#B5A61C" to "#414325", // olive yellow
            "#75788A" to "#353644", // cool slate
            "#C026D3" to "#442648", // orchid purple
            "#4B6BFF" to "#243054", // royal blue
            "#F58216" to "#4A321F", // tangerine orange
            "#F43F63" to "#4B2430"  // rose pink
        )

        val ICON_PRESETS: List<String> = listOf(
            "💡", "🚀", "💊", "🥐", "🏋️", "📚", "🎯", "🛒", "✈️", "🎵", "💼", "🏡"
        )

        private fun defaultFolders(): List<String> = listOf("Работа", "Дом", "Хобби")

        private fun defaultLists(): List<CustomList> = listOf(
            CustomList("ideas", "Идеи", "💡", "#7A6232", "#463D25", "Работа"),
            CustomList("launch", "Запуск приложения", "🚀", "#1FA85B", "#223E36", "Работа"),
            CustomList("medicine", "Медицина", "💊", "#B5A61C", "#414325", "Дом"),
            CustomList("recipes", "Рецепты", "🥐", "#75788A", "#353644", "Хобби"),
            CustomList("workouts", "Тренировки", "🏋️", "#C026D3", "#442648", "Хобби")
        )
    }

    fun getFolders(): List<String> {
        val raw = prefs.getString(KEY_FOLDERS, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultFolders()
            saveFolders(defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty() && s != FOLDER_ALL && s !in result) result.add(s)
            }
            if (result.isEmpty()) defaultFolders() else result
        }.getOrElse { defaultFolders() }
    }

    fun addFolder(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || clean.equals(FOLDER_ALL, ignoreCase = true)) return false
        val current = getFolders().toMutableList()
        if (current.any { it.equals(clean, ignoreCase = true) }) return false
        current.add(clean)
        saveFolders(current)
        return true
    }

    fun deleteFolder(name: String) {
        val current = getFolders().filterNot { it == name }
        saveFolders(current)
        val fallback = current.firstOrNull() ?: "Работа"
        val updatedLists = getLists().map {
            if (it.folder == name) it.copy(folder = fallback) else it
        }
        saveLists(updatedLists)
    }

    private fun saveFolders(folders: List<String>) {
        val arr = JSONArray()
        folders.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FOLDERS, arr.toString()).apply()
    }

    fun getLists(): List<CustomList> {
        val raw = prefs.getString(KEY_LISTS, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultLists()
            saveLists(defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<CustomList>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id")
                val name = obj.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    result.add(
                        CustomList(
                            id = id,
                            name = name,
                            icon = obj.optString("icon", "💡"),
                            badgeColorHex = obj.optString("badgeColorHex", "#4B6BFF"),
                            iconBgHex = obj.optString("iconBgHex", "#243054"),
                            folder = obj.optString("folder", "Работа")
                        )
                    )
                }
            }
            result
        }.getOrElse { defaultLists() }
    }

    fun findList(id: String?): CustomList? {
        if (id.isNullOrBlank()) return null
        return getLists().firstOrNull { it.id == id }
    }

    fun addList(
        name: String,
        icon: String,
        colorPresetIndex: Int,
        folder: String
    ): CustomList {
        val preset = COLOR_PRESETS[colorPresetIndex.coerceIn(0, COLOR_PRESETS.lastIndex)]
        val item = CustomList(
            id = "list_" + System.currentTimeMillis() + "_" + (100..999).random(),
            name = name.trim(),
            icon = icon.ifBlank { "💡" },
            badgeColorHex = preset.first,
            iconBgHex = preset.second,
            folder = folder.ifBlank { getFolders().firstOrNull() ?: "Работа" }
        )
        val current = getLists().toMutableList()
        current.add(item)
        saveLists(current)
        return item
    }

    fun updateList(updated: CustomList) {
        val current = getLists().map { if (it.id == updated.id) updated else it }
        saveLists(current)
    }

    fun deleteList(id: String) {
        val current = getLists().filterNot { it.id == id }
        saveLists(current)
    }

    private fun saveLists(lists: List<CustomList>) {
        val arr = JSONArray()
        for (l in lists) {
            arr.put(
                JSONObject().apply {
                    put("id", l.id)
                    put("name", l.name)
                    put("icon", l.icon)
                    put("badgeColorHex", l.badgeColorHex)
                    put("iconBgHex", l.iconBgHex)
                    put("folder", l.folder)
                }
            )
        }
        prefs.edit().putString(KEY_LISTS, arr.toString()).apply()
    }
}
