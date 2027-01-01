package com.pustak.reader.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

data class ReaderSettings(
    val themeMode: ReaderThemeMode = ReaderThemeMode.SEPIA,
    val fontSizeSp: Float = 18f,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val lineSpacingMultiplier: Float = 1.55f,
    val horizontalPaddingDp: Int = 20,
    val targetLanguageCode: String = "hi",
    val targetLanguageName: String = "Hindi"
)

class ReaderPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val HORIZONTAL_PADDING = intPreferencesKey("horizontal_padding")
        val TARGET_LANG_CODE = stringPreferencesKey("target_lang_code")
        val TARGET_LANG_NAME = stringPreferencesKey("target_lang_name")
    }

    val settingsFlow: Flow<ReaderSettings> = context.readerDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ReaderThemeMode.valueOf(it) }.getOrNull()
        } ?: ReaderThemeMode.SEPIA
        val font = prefs[Keys.FONT_FAMILY]?.let {
            runCatching { ReaderFontFamily.valueOf(it) }.getOrNull()
        } ?: ReaderFontFamily.SERIF

        ReaderSettings(
            themeMode = theme,
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 18f).coerceIn(12f, 34f),
            fontFamily = font,
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.55f).coerceIn(1.2f, 2.2f),
            horizontalPaddingDp = (prefs[Keys.HORIZONTAL_PADDING] ?: 20).coerceIn(10, 44),
            targetLanguageCode = prefs[Keys.TARGET_LANG_CODE] ?: "hi",
            targetLanguageName = prefs[Keys.TARGET_LANG_NAME] ?: "Hindi"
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
}
