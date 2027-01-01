package com.pustak.reader.data.dictionary

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import com.pustak.reader.data.prefs.CustomExternalDict
import com.pustak.reader.data.prefs.ExternalDictActionType
import java.net.URLEncoder

data class ExternalAppOption(
    val label: String,
    val packageName: String,
    val actionType: ExternalDictActionType
)

object ExternalDictionaryLauncher {

    private const val ACTION_COLORDICT_SEARCH = "colordict.intent.action.SEARCH"
    private const val EXTRA_COLORDICT_QUERY = "EXTRA_QUERY"
    private const val EXTRA_COLORDICT_FULLSCREEN = "EXTRA_FULLSCREEN"

    /**
     * Built-in quick presets for popular dictionaries (OALD, Cambridge, Merriam-Webster, Wiktionary)
     * so users can add them with a single tap even if the Android app uses a custom package name.
     */
    val quickPresets: List<CustomExternalDict> = listOf(
        CustomExternalDict(
            id = "preset_oald_web",
            label = "OALD (Oxford Web)",
            actionType = ExternalDictActionType.URL,
            urlTemplate = "https://www.oxfordlearnersdictionaries.com/definition/english/{word}"
        ),
        CustomExternalDict(
            id = "preset_oald_app",
            label = "OALD App",
            packageName = "com.oup.elt.oald10_gp",
            actionType = ExternalDictActionType.PROCESS_TEXT
        ),
        CustomExternalDict(
            id = "preset_cambridge_web",
            label = "Cambridge Dictionary",
            actionType = ExternalDictActionType.URL,
            urlTemplate = "https://dictionary.cambridge.org/dictionary/english/{word}"
        ),
        CustomExternalDict(
            id = "preset_mw_web",
            label = "Merriam-Webster",
            actionType = ExternalDictActionType.URL,
            urlTemplate = "https://www.merriam-webster.com/dictionary/{word}"
        )
    )

    /**
     * Queries installed apps supporting ColorDict/GoldenDict, PROCESS_TEXT, ACTION_SEARCH,
     * or ACTION_SEND (text/plain) so the user can add ANY dictionary app they have installed.
     */
    fun getInstalledDictionaryApps(context: Context): List<ExternalAppOption> {
        val pm = context.packageManager
        val results = mutableListOf<ExternalAppOption>()
        val seenPackages = mutableSetOf<String>()

        fun scanIntent(intent: Intent, actionType: ExternalDictActionType) {
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).forEach { info ->
                val pkg = info.activityInfo.packageName
                if (pkg != context.packageName && seenPackages.add(pkg)) {
                    results.add(
                        ExternalAppOption(
                            label = info.loadLabel(pm).toString(),
                            packageName = pkg,
                            actionType = actionType
                        )
                    )
                }
            }
        }

        scanIntent(Intent(ACTION_COLORDICT_SEARCH), ExternalDictActionType.COLORDICT)
        scanIntent(Intent(Intent.ACTION_PROCESS_TEXT).apply { type = "text/plain" }, ExternalDictActionType.PROCESS_TEXT)
        scanIntent(Intent(Intent.ACTION_SEARCH), ExternalDictActionType.SEARCH)
        scanIntent(Intent(Intent.ACTION_SEND).apply { type = "text/plain" }, ExternalDictActionType.SEND)

        return results.sortedBy { it.label.lowercase() }
    }

    /**
     * Launches a user-added external dictionary app directly with the word.
     * If the saved intent type fails for that package, automatically tries alternate
     * text-lookup intent types so apps like OALD work out of the box.
     */
    fun launchCustomDictionary(context: Context, dict: CustomExternalDict, word: String): Boolean {
        val query = word.trim()
        if (query.isEmpty()) return false

        if (dict.actionType == ExternalDictActionType.URL) {
            val template = dict.urlTemplate.ifBlank { "https://en.wiktionary.org/wiki/{word}" }
            val encoded = URLEncoder.encode(query, "UTF-8")
            val finalUrl = if (template.contains("{word}")) {
                template.replace("{word}", encoded)
            } else {
                "$template$encoded"
            }
            return startSafely(
                context,
                Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)),
                "Could not open ${dict.label}"
            )
        }

        if (dict.packageName.isBlank()) {
            openExternalDictionary(context, query)
            return true
        }

        // Try preferred action first, then fallback actions for the same package
        val attemptOrder = listOf(
            dict.actionType,
            ExternalDictActionType.PROCESS_TEXT,
            ExternalDictActionType.COLORDICT,
            ExternalDictActionType.SEARCH,
            ExternalDictActionType.SEND
        ).distinct()

        for (actionType in attemptOrder) {
            val intent = buildPackageIntent(dict.packageName, actionType, query) ?: continue
            if (startSafely(context, intent, "")) {
                return true
            }
        }

        Toast.makeText(
            context,
            "${dict.label} (${dict.packageName}) not found or does not accept text lookup.",
            Toast.LENGTH_LONG
        ).show()
        return false
    }

    private fun buildPackageIntent(
        packageName: String,
        actionType: ExternalDictActionType,
        query: String
    ): Intent? {
        return when (actionType) {
            ExternalDictActionType.COLORDICT -> Intent(ACTION_COLORDICT_SEARCH).apply {
                setPackage(packageName)
                putExtra(EXTRA_COLORDICT_QUERY, query)
                putExtra(EXTRA_COLORDICT_FULLSCREEN, false)
            }
            ExternalDictActionType.PROCESS_TEXT -> Intent(Intent.ACTION_PROCESS_TEXT).apply {
                setPackage(packageName)
                type = "text/plain"
                putExtra(Intent.EXTRA_PROCESS_TEXT, query)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            }
            ExternalDictActionType.SEARCH -> Intent(Intent.ACTION_SEARCH).apply {
                setPackage(packageName)
                putExtra(SearchManager.QUERY, query)
            }
            ExternalDictActionType.SEND -> Intent(Intent.ACTION_SEND).apply {
                setPackage(packageName)
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, query)
            }
            ExternalDictActionType.URL -> null
        }
    }

    /**
     * Opens the best available external dictionary (ColorDict/GoldenDict protocol first,
     * then PROCESS_TEXT chooser, then web Wiktionary/dictionary fallback).
     */
    fun openExternalDictionary(context: Context, word: String) {
        val query = word.trim()
        if (query.isEmpty()) return

        val pm = context.packageManager

        // 1. Try ColorDict / GoldenDict / Dictan intent
        val colorDict = Intent(ACTION_COLORDICT_SEARCH).apply {
            putExtra(EXTRA_COLORDICT_QUERY, query)
            putExtra(EXTRA_COLORDICT_FULLSCREEN, false)
        }
        if (colorDict.resolveActivity(pm) != null) {
            startSafely(context, Intent.createChooser(colorDict, "Open in Dictionary"), "No dictionary app available")
            return
        }

        // 2. Try Android PROCESS_TEXT chooser (QuickDic, WordWeb, OALD, Google Translate, etc.)
        val processText = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, query)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        }
        if (processText.resolveActivity(pm) != null) {
            startSafely(context, Intent.createChooser(processText, "Look up \"$query\""), "No dictionary app available")
            return
        }

        // 3. Fallback to system web search / Wiktionary
        val encoded = URLEncoder.encode(query, "UTF-8")
        val browserIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://en.wiktionary.org/wiki/$encoded")
        )
        if (!startSafely(context, browserIntent, "")) {
            val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, "define $query")
            }
            startSafely(context, searchIntent, "Install GoldenDict, ColorDict, OALD, or QuickDic for external lookups.")
        }
    }

    /**
     * Opens Google Translate (if installed) or Android system Translate/Web fallback.
     */
    fun openExternalTranslator(context: Context, text: String, targetLangCode: String = "hi") {
        val query = text.trim()
        if (query.isEmpty()) return

        val pm = context.packageManager

        val gTranslate = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage("com.google.android.apps.translate")
            putExtra(Intent.EXTRA_TEXT, query)
        }
        if (gTranslate.resolveActivity(pm) != null) {
            startSafely(context, gTranslate, "Could not open Google Translate")
            return
        }

        val translateIntent = Intent(Intent.ACTION_TRANSLATE).apply {
            putExtra(Intent.EXTRA_TEXT, query)
        }
        if (translateIntent.resolveActivity(pm) != null) {
            startSafely(context, translateIntent, "Could not open translator")
            return
        }

        val encoded = URLEncoder.encode(query, "UTF-8")
        val webTranslate = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://translate.google.com/?sl=auto&tl=$targetLangCode&text=$encoded&op=translate")
        )
        startSafely(context, webTranslate, "No translator app or browser available.")
    }

    private fun startSafely(context: Context, intent: Intent, errorMessage: String): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrElse {
            if (errorMessage.isNotBlank()) {
                Toast.makeText(context, errorMessage, Toast.LENGTH_SHORT).show()
            }
            false
        }
    }
}
