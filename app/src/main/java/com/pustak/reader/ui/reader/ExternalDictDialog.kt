package com.pustak.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pustak.reader.data.dictionary.ExternalDictionaryLauncher
import com.pustak.reader.data.prefs.CustomExternalDict
import com.pustak.reader.data.prefs.ExternalDictActionType
import java.util.UUID

@Composable
fun ManageExternalDictionariesDialog(
    savedDictionaries: List<CustomExternalDict>,
    defaultDictId: String,
    onAddDictionary: (CustomExternalDict, Boolean) -> Unit,
    onRemoveDictionary: (String) -> Unit,
    onSetDefault: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val installedApps = remember { ExternalDictionaryLauncher.getInstalledDictionaryApps(context) }

    var selectedTab by remember { mutableIntStateOf(if (savedDictionaries.isEmpty()) 1 else 0) }
    var appFilter by remember { mutableStateOf("") }

    var customName by remember { mutableStateOf("") }
    var customPackage by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    var customActionType by remember { mutableStateOf(ExternalDictActionType.PROCESS_TEXT) }
    var customError by remember { mutableStateOf<String?>(null) }

    val filteredApps = remember(installedApps, appFilter) {
        if (appFilter.isBlank()) installedApps
        else installedApps.filter {
            it.label.contains(appFilter, ignoreCase = true) ||
                it.packageName.contains(appFilter, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = 620.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "External Dictionaries",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Add OALD or any dictionary app for direct lookup",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Saved (${savedDictionaries.size})") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Apps") }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Custom") }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(16.dp)
                ) {
                    when (selectedTab) {
                        // TAB 0: SAVED DICTIONARIES
                        0 -> {
                            if (savedDictionaries.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "No external dictionary added yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(onClick = { selectedTab = 1 }) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Choose from Installed Apps")
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    TextButton(onClick = { selectedTab = 2 }) {
                                        Text("Or add OALD / Custom URL")
                                    }
                                }
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.heightIn(max = 380.dp)
                                ) {
                                    items(savedDictionaries, key = { it.id }) { dict ->
                                        val isDefault = dict.id == defaultDictId ||
                                            (defaultDictId.isBlank() && dict == savedDictionaries.firstOrNull())
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isDefault) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                )
                                                .clickable { onSetDefault(dict.id) }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = { onSetDefault(dict.id) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isDefault) Icons.Default.Star else Icons.Outlined.StarBorder,
                                                    contentDescription = "Set as default",
                                                    tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(Modifier.width(6.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isDefault) "${dict.label} (Default)" else dict.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isDefault) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (dict.actionType == ExternalDictActionType.URL) {
                                                        dict.urlTemplate
                                                    } else {
                                                        "${dict.packageName} • ${dict.actionType.label}"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(onClick = { onRemoveDictionary(dict.id) }) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Remove",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // TAB 1: PICK FROM INSTALLED APPS
                        1 -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = appFilter,
                                    onValueChange = { appFilter = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = { Text("Search installed apps (e.g. OALD, GoldenDict)...") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                if (filteredApps.isEmpty()) {
                                    Text(
                                        text = "No matching apps found. Try the Custom tab to add by package name (e.g. com.oup.elt.oald10_gp) or OALD Web URL.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                } else {
                                    LazyColumn(
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.heightIn(max = 340.dp)
                                    ) {
                                        items(filteredApps, key = { it.packageName }) { app ->
                                            val alreadyAdded = savedDictionaries.any { it.packageName == app.packageName }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                                    .clickable {
                                                        onAddDictionary(
                                                            CustomExternalDict(
                                                                id = "pkg_${app.packageName}",
                                                                label = app.label,
                                                                packageName = app.packageName,
                                                                actionType = app.actionType
                                                            ),
                                                            true
                                                        )
                                                        selectedTab = 0
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = app.label,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${app.packageName} • ${app.actionType.label}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        onAddDictionary(
                                                            CustomExternalDict(
                                                                id = "pkg_${app.packageName}",
                                                                label = app.label,
                                                                packageName = app.packageName,
                                                                actionType = app.actionType
                                                            ),
                                                            true
                                                        )
                                                        selectedTab = 0
                                                    }
                                                ) {
                                                    Text(if (alreadyAdded) "Default" else "+ Add")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // TAB 2: QUICK PRESETS & CUSTOM MANUAL ENTRY
                        2 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = "Quick Presets (1-tap add)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExternalDictionaryLauncher.quickPresets.forEach { preset ->
                                        FilterChip(
                                            selected = savedDictionaries.any { it.id == preset.id },
                                            onClick = {
                                                onAddDictionary(preset, true)
                                                selectedTab = 0
                                            },
                                            label = { Text(preset.label) }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(12.dp))

                                Text(
                                    text = "Add Any Custom App or URL",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = customName,
                                    onValueChange = {
                                        customName = it
                                        customError = null
                                    },
                                    label = { Text("Display Name (e.g. OALD Dictionary)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Spacer(Modifier.height(8.dp))

                                Text(
                                    text = "Lookup Mode",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ExternalDictActionType.entries.forEach { type ->
                                        FilterChip(
                                            selected = customActionType == type,
                                            onClick = { customActionType = type },
                                            label = { Text(type.label) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))

                                if (customActionType == ExternalDictActionType.URL) {
                                    OutlinedTextField(
                                        value = customUrl,
                                        onValueChange = {
                                            customUrl = it
                                            customError = null
                                        },
                                        label = { Text("URL Template with {word}") },
                                        placeholder = { Text("https://www.oxfordlearnersdictionaries.com/definition/english/{word}") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = customPackage,
                                        onValueChange = {
                                            customPackage = it
                                            customError = null
                                        },
                                        label = { Text("Android Package Name") },
                                        placeholder = { Text("com.oup.elt.oald10_gp") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }

                                if (customError != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = customError!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        val name = customName.trim()
                                        if (name.isBlank()) {
                                            customError = "Please enter a display name."
                                            return@Button
                                        }
                                        if (customActionType == ExternalDictActionType.URL) {
                                            val url = customUrl.trim()
                                            if (url.isBlank()) {
                                                customError = "Please enter a URL template."
                                                return@Button
                                            }
                                            onAddDictionary(
                                                CustomExternalDict(
                                                    id = "custom_${UUID.randomUUID()}",
                                                    label = name,
                                                    actionType = ExternalDictActionType.URL,
                                                    urlTemplate = url
                                                ),
                                                true
                                            )
                                        } else {
                                            val pkg = customPackage.trim()
                                            if (pkg.isBlank()) {
                                                customError = "Please enter an Android package name."
                                                return@Button
                                            }
                                            onAddDictionary(
                                                CustomExternalDict(
                                                    id = "pkg_$pkg",
                                                    label = name,
                                                    packageName = pkg,
                                                    actionType = customActionType
                                                ),
                                                true
                                            )
                                        }
                                        customName = ""
                                        customPackage = ""
                                        customUrl = ""
                                        selectedTab = 0
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Save & Set as Default")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
