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

data class CustomBookServer(
    val id: String,
    val name: String,
    val feedUrl: String,
    val searchUrlTemplate: String = ""
)

enum class LearnerLevel(val label: String) {
    BEGINNER("Beginner"),
    INTERMEDIATE("Intermediate"),
    ADVANCED("Advanced")
}

data class ReaderSettings(
    val themeMode: ReaderThemeMode = ReaderThemeMode.SEPIA,
    val fontSizeSp: Float = 18f,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val lineSpacingMultiplier: Float = 1.55f,
    val horizontalPaddingDp: Int = 20,
    val targetLanguageCode: String = "hi",
    val targetLanguageName: String = "Hindi",
    val externalDictionaries: List<CustomExternalDict> = emptyList(),
    val defaultExternalDictId: String = "",
    val customBookServers: List<CustomBookServer> = emptyList(),
    val dailyGoalMinutes: Int = 20,
    val lastScannedFolderUri: String = "",
    val useWebViewEpubRenderer: Boolean = true,
    val bionicReadingEnabled: Boolean = false,
    val readingRulerEnabled: Boolean = false,
    val inlineHindiHintsEnabled: Boolean = false,
    val learnerLevel: LearnerLevel = LearnerLevel.BEGINNER,
    val volumeButtonsTurnPage: Boolean = true,
    val ttsRate: Float = 0.9f,
    val tapToRevealHindiHints: Boolean = true,
    val paragraphHindiEnabled: Boolean = false,
    val savedWordsUnderlineEnabled: Boolean = true,
    val customFontPath: String = "",
    val customFontName: String = ""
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
        val CUSTOM_BOOK_SERVERS_JSON = stringPreferencesKey("custom_book_servers_json")
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val LAST_SCANNED_FOLDER_URI = stringPreferencesKey("last_scanned_folder_uri")
        val USE_WEBVIEW_EPUB = androidx.datastore.preferences.core.booleanPreferencesKey("use_webview_epub")
        val BIONIC_READING = androidx.datastore.preferences.core.booleanPreferencesKey("bionic_reading")
        val READING_RULER = androidx.datastore.preferences.core.booleanPreferencesKey("reading_ruler")
        val INLINE_HINDI_HINTS = androidx.datastore.preferences.core.booleanPreferencesKey("inline_hindi_hints")
        val LEARNER_LEVEL = stringPreferencesKey("learner_level")
        val VOLUME_TURN_PAGE = androidx.datastore.preferences.core.booleanPreferencesKey("volume_turn_page")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TAP_TO_REVEAL_HINDI = androidx.datastore.preferences.core.booleanPreferencesKey("tap_to_reveal_hindi")
        val PARAGRAPH_HINDI = androidx.datastore.preferences.core.booleanPreferencesKey("paragraph_hindi")
        val SAVED_WORDS_UNDERLINE = androidx.datastore.preferences.core.booleanPreferencesKey("saved_words_underline")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_font_path")
        val CUSTOM_FONT_NAME = stringPreferencesKey("custom_font_name")
    }

    val settingsFlow: Flow<ReaderSettings> = context.readerDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ReaderThemeMode.valueOf(it) }.getOrNull()
        } ?: ReaderThemeMode.SEPIA
        val font = prefs[Keys.FONT_FAMILY]?.let {
            runCatching { ReaderFontFamily.valueOf(it) }.getOrNull()
        } ?: ReaderFontFamily.SERIF
        val level = prefs[Keys.LEARNER_LEVEL]?.let {
            runCatching { LearnerLevel.valueOf(it) }.getOrNull()
        } ?: LearnerLevel.BEGINNER

        val externalDicts = decodeExternalDicts(prefs[Keys.EXTERNAL_DICTS_JSON])
        val customServers = decodeBookServers(prefs[Keys.CUSTOM_BOOK_SERVERS_JSON])

        ReaderSettings(
            themeMode = theme,
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 18f).coerceIn(12f, 34f),
            fontFamily = font,
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.55f).coerceIn(1.2f, 2.2f),
            horizontalPaddingDp = (prefs[Keys.HORIZONTAL_PADDING] ?: 20).coerceIn(10, 44),
            targetLanguageCode = prefs[Keys.TARGET_LANG_CODE] ?: "hi",
            targetLanguageName = prefs[Keys.TARGET_LANG_NAME] ?: "Hindi",
            externalDictionaries = externalDicts,
            defaultExternalDictId = prefs[Keys.DEFAULT_EXTERNAL_DICT_ID].orEmpty(),
            customBookServers = customServers,
            dailyGoalMinutes = (prefs[Keys.DAILY_GOAL_MINUTES] ?: 20).coerceIn(5, 240),
            lastScannedFolderUri = prefs[Keys.LAST_SCANNED_FOLDER_URI].orEmpty(),
            useWebViewEpubRenderer = prefs[Keys.USE_WEBVIEW_EPUB] ?: true,
            bionicReadingEnabled = prefs[Keys.BIONIC_READING] ?: false,
            readingRulerEnabled = prefs[Keys.READING_RULER] ?: false,
            inlineHindiHintsEnabled = prefs[Keys.INLINE_HINDI_HINTS] ?: false,
            learnerLevel = level,
            volumeButtonsTurnPage = prefs[Keys.VOLUME_TURN_PAGE] ?: true,
            ttsRate = (prefs[Keys.TTS_RATE] ?: 0.9f).coerceIn(0.6f, 1.5f),
            tapToRevealHindiHints = prefs[Keys.TAP_TO_REVEAL_HINDI] ?: true,
            paragraphHindiEnabled = prefs[Keys.PARAGRAPH_HINDI] ?: false,
            savedWordsUnderlineEnabled = prefs[Keys.SAVED_WORDS_UNDERLINE] ?: true,
            customFontPath = prefs[Keys.CUSTOM_FONT_PATH].orEmpty(),
            customFontName = prefs[Keys.CUSTOM_FONT_NAME].orEmpty()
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

    suspend fun setDailyGoalMinutes(minutes: Int) {
        context.readerDataStore.edit { it[Keys.DAILY_GOAL_MINUTES] = minutes.coerceIn(5, 240) }
    }

    suspend fun setLastScannedFolderUri(uri: String) {
        context.readerDataStore.edit { it[Keys.LAST_SCANNED_FOLDER_URI] = uri }
    }

    suspend fun setUseWebViewEpubRenderer(useWebView: Boolean) {
        context.readerDataStore.edit { it[Keys.USE_WEBVIEW_EPUB] = useWebView }
    }

    suspend fun setBionicReading(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.BIONIC_READING] = enabled }
    }

    suspend fun setReadingRuler(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.READING_RULER] = enabled }
    }

    suspend fun setInlineHindiHints(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.INLINE_HINDI_HINTS] = enabled }
    }

    suspend fun setLearnerLevel(level: LearnerLevel) {
        context.readerDataStore.edit { it[Keys.LEARNER_LEVEL] = level.name }
    }

    suspend fun setVolumeButtonsTurnPage(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.VOLUME_TURN_PAGE] = enabled }
    }

    suspend fun setTtsRate(rate: Float) {
        context.readerDataStore.edit { it[Keys.TTS_RATE] = rate.coerceIn(0.6f, 1.5f) }
    }

    suspend fun setTapToRevealHindiHints(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.TAP_TO_REVEAL_HINDI] = enabled }
    }

    suspend fun setParagraphHindi(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.PARAGRAPH_HINDI] = enabled }
    }

    suspend fun setSavedWordsUnderline(enabled: Boolean) {
        context.readerDataStore.edit { it[Keys.SAVED_WORDS_UNDERLINE] = enabled }
    }

    suspend fun setCustomFont(path: String, name: String) {
        context.readerDataStore.edit {
            it[Keys.CUSTOM_FONT_PATH] = path
            it[Keys.CUSTOM_FONT_NAME] = name
        }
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

    suspend fun addCustomBookServer(server: CustomBookServer) {
        context.readerDataStore.edit { prefs ->
            val current = decodeBookServers(prefs[Keys.CUSTOM_BOOK_SERVERS_JSON]).toMutableList()
            current.removeAll { it.id == server.id || it.feedUrl.equals(server.feedUrl, ignoreCase = true) }
            current.add(server)
            prefs[Keys.CUSTOM_BOOK_SERVERS_JSON] = encodeBookServers(current)
        }
    }

    suspend fun removeCustomBookServer(serverId: String) {
        context.readerDataStore.edit { prefs ->
            val current = decodeBookServers(prefs[Keys.CUSTOM_BOOK_SERVERS_JSON])
                .filterNot { it.id == serverId }
            prefs[Keys.CUSTOM_BOOK_SERVERS_JSON] = encodeBookServers(current)
        }
    }

    private fun encodeBookServers(list: List<CustomBookServer>): String {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("feedUrl", s.feedUrl)
                    put("searchUrlTemplate", s.searchUrlTemplate)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeBookServers(json: String?): List<CustomBookServer> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val feedUrl = obj.optString("feedUrl").trim()
                    if (feedUrl.isNotBlank()) {
                        add(
                            CustomBookServer(
                                id = obj.optString("id").ifBlank { feedUrl.hashCode().toString() },
                                name = obj.optString("name").ifBlank { "Custom Server" },
                                feedUrl = feedUrl,
                                searchUrlTemplate = obj.optString("searchUrlTemplate").trim()
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
