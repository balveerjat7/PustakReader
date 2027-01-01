package com.pustak.reader.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.readerDataStore by preferencesDataStore(name = "reader_preferences")

enum class ReaderThemeMode(val label: String) {
    LIGHT("Light"),
    SEPIA("Sepia"),
    DARK("Dark"),
    AMOLED("Night")
}

enum class ReaderFontFamily(val label: String) {
    SERIF("Serif"),
    SANS("Sans"),
    MONO("Mono")
}

enum class ExternalDictActionType(val label: String) {
    PROCESS_TEXT("Process Text"),
    COLORDICT("ColorDict / GoldenDict"),
    SEARCH("App Search"),
    SEND("Share / Send Text"),
    URL("Custom URL")
}

data class CustomExternalDict(
    val id: String,
    val label: String,
    val packageName: String = "",
    val actionType: ExternalDictActionType = ExternalDictActionType.PROCESS_TEXT,
    val urlTemplate: String = ""
)

data class ReaderSettings(
    val themeMode: ReaderThemeMode = ReaderThemeMode.SEPIA,
    val fontSizeSp: Float = 18f,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val lineSpacingMultiplier: Float = 1.55f,
    val horizontalPaddingDp: Int = 20,
    val targetLanguageCode: String = "hi",
    val targetLanguageName: String = "Hindi",
    val externalDictionaries: List<CustomExternalDict> = emptyList(),
    val defaultExternalDictId: String = ""
) {
    val defaultExternalDict: CustomExternalDict?
        get() = externalDictionaries.firstOrNull { it.id == defaultExternalDictId }
            ?: externalDictionaries.firstOrNull()
}

class ReaderPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val HORIZONTAL_PADDING = intPreferencesKey("horizontal_padding")
        val TARGET_LANG_CODE = stringPreferencesKey("target_lang_code")
        val TARGET_LANG_NAME = stringPreferencesKey("target_lang_name")
        val EXTERNAL_DICTS_JSON = stringPreferencesKey("external_dicts_json")
        val DEFAULT_EXTERNAL_DICT_ID = stringPreferencesKey("default_external_dict_id")
    }

    val settingsFlow: Flow<ReaderSettings> = context.readerDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ReaderThemeMode.valueOf(it) }.getOrNull()
        } ?: ReaderThemeMode.SEPIA
        val font = prefs[Keys.FONT_FAMILY]?.let {
            runCatching { ReaderFontFamily.valueOf(it) }.getOrNull()
        } ?: ReaderFontFamily.SERIF

        val externalDicts = decodeExternalDicts(prefs[Keys.EXTERNAL_DICTS_JSON])

        ReaderSettings(
            themeMode = theme,
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 18f).coerceIn(12f, 34f),
            fontFamily = font,
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.55f).coerceIn(1.2f, 2.2f),
            horizontalPaddingDp = (prefs[Keys.HORIZONTAL_PADDING] ?: 20).coerceIn(10, 44),
            targetLanguageCode = prefs[Keys.TARGET_LANG_CODE] ?: "hi",
            targetLanguageName = prefs[Keys.TARGET_LANG_NAME] ?: "Hindi",
            externalDictionaries = externalDicts,
            defaultExternalDictId = prefs[Keys.DEFAULT_EXTERNAL_DICT_ID].orEmpty()
        )
    }

    suspend fun setThemeMode(mode: ReaderThemeMode) {
        context.readerDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setFontSize(sizeSp: Float) {
        context.readerDataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(12f, 34f) }
    }

    suspend fun setFontFamily(family: ReaderFontFamily) {
        context.readerDataStore.edit { it[Keys.FONT_FAMILY] = family.name }
    }

    suspend fun setLineSpacing(multiplier: Float) {
        context.readerDataStore.edit { it[Keys.LINE_SPACING] = multiplier.coerceIn(1.2f, 2.2f) }
    }

    suspend fun setHorizontalPadding(dp: Int) {
        context.readerDataStore.edit { it[Keys.HORIZONTAL_PADDING] = dp.coerceIn(10, 44) }
    }

    suspend fun setTargetLanguage(code: String, name: String) {
        context.readerDataStore.edit {
            it[Keys.TARGET_LANG_CODE] = code
            it[Keys.TARGET_LANG_NAME] = name
        }
    }

    suspend fun addExternalDictionary(dict: CustomExternalDict, setAsDefault: Boolean = true) {
        context.readerDataStore.edit { prefs ->
            val current = decodeExternalDicts(prefs[Keys.EXTERNAL_DICTS_JSON]).toMutableList()
            val existingIdx = current.indexOfFirst {
                it.id == dict.id ||
                    (dict.packageName.isNotBlank() && it.packageName == dict.packageName) ||
                    (dict.urlTemplate.isNotBlank() && it.urlTemplate == dict.urlTemplate)
            }
            if (existingIdx >= 0) {
                current[existingIdx] = dict
            } else {
                current.add(dict)
            }
            prefs[Keys.EXTERNAL_DICTS_JSON] = encodeExternalDicts(current)
            if (setAsDefault || prefs[Keys.DEFAULT_EXTERNAL_DICT_ID].isNullOrBlank()) {
                prefs[Keys.DEFAULT_EXTERNAL_DICT_ID] = dict.id
            }
        }
    }

    suspend fun removeExternalDictionary(id: String) {
        context.readerDataStore.edit { prefs ->
            val current = decodeExternalDicts(prefs[Keys.EXTERNAL_DICTS_JSON])
                .filterNot { it.id == id }
            prefs[Keys.EXTERNAL_DICTS_JSON] = encodeExternalDicts(current)
            if (prefs[Keys.DEFAULT_EXTERNAL_DICT_ID] == id) {
                prefs[Keys.DEFAULT_EXTERNAL_DICT_ID] = current.firstOrNull()?.id.orEmpty()
            }
        }
    }

    suspend fun setDefaultExternalDictionary(id: String) {
        context.readerDataStore.edit { it[Keys.DEFAULT_EXTERNAL_DICT_ID] = id }
    }

    private fun encodeExternalDicts(list: List<CustomExternalDict>): String {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("label", d.label)
                    put("packageName", d.packageName)
                    put("actionType", d.actionType.name)
                    put("urlTemplate", d.urlTemplate)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeExternalDicts(json: String?): List<CustomExternalDict> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val action = runCatching {
                        ExternalDictActionType.valueOf(obj.optString("actionType", ExternalDictActionType.PROCESS_TEXT.name))
                    }.getOrDefault(ExternalDictActionType.PROCESS_TEXT)
                    add(
                        CustomExternalDict(
                            id = obj.optString("id"),
                            label = obj.optString("label"),
                            packageName = obj.optString("packageName"),
                            actionType = action,
                            urlTemplate = obj.optString("urlTemplate")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
