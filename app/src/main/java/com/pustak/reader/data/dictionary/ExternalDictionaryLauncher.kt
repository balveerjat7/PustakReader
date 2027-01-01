package com.pustak.reader.data.dictionary

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import java.net.URLEncoder

data class ExternalAppOption(
    val label: String,
    val packageName: String,
    val action: String
)

object ExternalDictionaryLauncher {

    private const val ACTION_COLORDICT_SEARCH = "colordict.intent.action.SEARCH"
    private const val EXTRA_COLORDICT_QUERY = "EXTRA_QUERY"
    private const val EXTRA_COLORDICT_FULLSCREEN = "EXTRA_FULLSCREEN"

    /**
     * Queries installed external dictionary and text-processing apps
     * (GoldenDict, ColorDict, QuickDic, WordWeb, Google Translate, etc.).
     */
    fun getInstalledDictionaryApps(context: Context): List<ExternalAppOption> {
        val pm = context.packageManager
        val results = mutableListOf<ExternalAppOption>()
        val seenPackages = mutableSetOf<String>()

        val colorDictIntent = Intent(ACTION_COLORDICT_SEARCH)
        pm.queryIntentActivities(colorDictIntent, PackageManager.MATCH_DEFAULT_ONLY).forEach { info ->
            val pkg = info.activityInfo.packageName
            if (pkg != context.packageName && seenPackages.add(pkg)) {
                results.add(
                    ExternalAppOption(
                        label = info.loadLabel(pm).toString(),
                        packageName = pkg,
                        action = ACTION_COLORDICT_SEARCH
                    )
                )
            }
        }

        val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
        }
        pm.queryIntentActivities(processTextIntent, PackageManager.MATCH_DEFAULT_ONLY).forEach { info ->
            val pkg = info.activityInfo.packageName
            if (pkg != context.packageName && seenPackages.add(pkg)) {
                results.add(
                    ExternalAppOption(
                        label = info.loadLabel(pm).toString(),
                        packageName = pkg,
                        action = Intent.ACTION_PROCESS_TEXT
                    )
                )
            }
        }

        return results
    }

    fun launchExternalApp(context: Context, option: ExternalAppOption, word: String) {
        val query = word.trim()
        if (query.isEmpty()) return
        val intent = when (option.action) {
            ACTION_COLORDICT_SEARCH -> Intent(ACTION_COLORDICT_SEARCH).apply {
                setPackage(option.packageName)
                putExtra(EXTRA_COLORDICT_QUERY, query)
                putExtra(EXTRA_COLORDICT_FULLSCREEN, false)
            }
            else -> Intent(Intent.ACTION_PROCESS_TEXT).apply {
                setPackage(option.packageName)
                type = "text/plain"
                putExtra(Intent.EXTRA_PROCESS_TEXT, query)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            }
        }
        startSafely(context, intent, "Could not open ${option.label}")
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

        // 2. Try Android PROCESS_TEXT chooser (QuickDic, WordWeb, Google Translate, etc.)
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
            startSafely(context, searchIntent, "Install GoldenDict, ColorDict, or QuickDic for external lookups.")
        }
    }

    /**
     * Opens Google Translate (if installed) or Android system Translate/Web fallback.
     */
    fun openExternalTranslator(context: Context, text: String, targetLangCode: String = "hi") {
        val query = text.trim()
        if (query.isEmpty()) return

        val pm = context.packageManager

        // 1. Direct Google Translate intent if installed
        val gTranslate = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage("com.google.android.apps.translate")
            putExtra(Intent.EXTRA_TEXT, query)
        }
        if (gTranslate.resolveActivity(pm) != null) {
            startSafely(context, gTranslate, "Could not open Google Translate")
            return
        }

        // 2. Generic Android ACTION_TRANSLATE
        val translateIntent = Intent(Intent.ACTION_TRANSLATE).apply {
            putExtra(Intent.EXTRA_TEXT, query)
        }
        if (translateIntent.resolveActivity(pm) != null) {
            startSafely(context, translateIntent, "Could not open translator")
            return
        }

        // 3. Web Google Translate fallback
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
