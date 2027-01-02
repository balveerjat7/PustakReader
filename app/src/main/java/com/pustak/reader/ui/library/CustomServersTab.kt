package com.pustak.reader.ui.library

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.data.book.BookDownloadManager
import com.pustak.reader.data.book.BookImporter
import com.pustak.reader.data.book.DownloadSourceOption
import com.pustak.reader.data.book.DownloadStatus
import com.pustak.reader.data.book.DownloadTask
import com.pustak.reader.data.book.OpdsEntry
import com.pustak.reader.data.book.OpdsFeed
import com.pustak.reader.data.book.OpdsRepository
import com.pustak.reader.data.prefs.CustomBookServer
import java.net.URLEncoder
import java.util.UUID

@Composable
internal fun CustomServersTab(
    servers: List<CustomBookServer>,
    tasksById: Map<String, DownloadTask>,
    bookImporter: BookImporter,
    onAddServer: (CustomBookServer) -> Unit,
    onRemoveServer: (String) -> Unit,
    onOpenBookById: (Long) -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }

    var activeServer by remember { mutableStateOf<CustomBookServer?>(null) }
    val feedStack = remember { mutableStateListOf<String>() }
    var activeFeed by remember { mutableStateOf<OpdsFeed?>(null) }
    var isLoadingFeed by remember { mutableStateOf(false) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var serverSearchQuery by remember { mutableStateOf("") }

    val currentFeedUrl = feedStack.lastOrNull()

    LaunchedEffect(currentFeedUrl) {
        val url = currentFeedUrl ?: return@LaunchedEffect
        isLoadingFeed = true
        feedError = null
        OpdsRepository.fetchFeed(url)
            .onSuccess { activeFeed = it }
            .onFailure { feedError = it.message ?: "Failed to load OPDS feed." }
        isLoadingFeed = false
    }

    if (activeServer == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom OPDS Book Servers",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Connect Calibre, Kavita, Komga, Standard Ebooks, or your own HTTPS OPDS 1.2 feed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { showAddDialog = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add", fontSize = 12.sp)
                }
            }

            if (servers.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "No custom servers added yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Add any HTTPS OPDS 1.2 server URL to browse catalogs and download EPUB/PDF directly into your Library.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(
                            onClick = {
                                onAddServer(
                                    CustomBookServer(
                                        id = "preset_standard_ebooks",
                                        name = "Standard Ebooks",
                                        feedUrl = "https://standardebooks.org/feeds/opds"
                                    )
                                )
                                Toast.makeText(context, "Added Standard Ebooks OPDS", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Quick Add: Standard Ebooks (OPDS)")
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(servers, key = { it.id }) { server ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeServer = server
                                    activeFeed = null
                                    feedError = null
                                    serverSearchQuery = ""
                                    feedStack.clear()
                                    feedStack.add(server.feedUrl)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Dns,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = server.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = server.feedUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onRemoveServer(server.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Remove server",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        val server = activeServer!!
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (feedStack.size > 1) {
                            feedStack.removeAt(feedStack.lastIndex)
                        } else {
                            feedStack.clear()
                            activeServer = null
                            activeFeed = null
                            feedError = null
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeFeed?.title?.ifBlank { server.name } ?: server.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentFeedUrl.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (server.searchUrlTemplate.contains("{query}")) {
                OutlinedTextField(
                    value = serverSearchQuery,
                    onValueChange = { serverSearchQuery = it },
                    placeholder = { Text("Search ${server.name}…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (serverSearchQuery.isNotBlank()) {
                            IconButton(onClick = { serverSearchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            val q = URLEncoder.encode(serverSearchQuery.trim(), "UTF-8")
                            if (q.isNotBlank()) {
                                val searchUrl = server.searchUrlTemplate.replace("{query}", q)
                                feedStack.add(searchUrl)
                            }
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            when {
                isLoadingFeed -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                feedError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = feedError!!,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = {
                                    val u = currentFeedUrl
                                    if (u != null && feedStack.isNotEmpty()) {
                                        feedStack.removeAt(feedStack.lastIndex)
                                        feedStack.add(u)
                                    }
                                }
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
                activeFeed == null || activeFeed!!.entries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No catalog entries found at this URL.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(activeFeed!!.entries, key = { it.id }) { entry ->
                            OpdsEntryRow(
                                entry = entry,
                                serverName = server.name,
                                tasksById = tasksById,
                                onOpenSubFeed = { url -> feedStack.add(url) },
                                onDownload = { fmt, href ->
                                    val id = "opds_${entry.id.hashCode()}_$fmt"
                                    BookDownloadManager.enqueue(
                                        context = context,
                                        option = DownloadSourceOption(
                                            id = id,
                                            title = entry.title,
                                            author = entry.author.ifBlank { server.name },
                                            sourceLabel = server.name,
                                            formatLabel = fmt,
                                            downloadUrl = href
                                        ),
                                        bookImporter = bookImporter
                                    )
                                    Toast.makeText(context, "Added to Downloads", Toast.LENGTH_SHORT).show()
                                },
                                onCancel = { id -> BookDownloadManager.cancel(id) },
                                onOpenBook = onOpenBookById
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddBookServerDialog(
            onAdd = { server ->
                onAddServer(server)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }
}

@Composable
private fun OpdsEntryRow(
    entry: OpdsEntry,
    serverName: String,
    tasksById: Map<String, DownloadTask>,
    onOpenSubFeed: (String) -> Unit,
    onDownload: (format: String, href: String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenBook: (Long) -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (entry.isNavigation && entry.navFeedUrl != null) {
                    Modifier.clickable { onOpenSubFeed(entry.navFeedUrl) }
                } else Modifier
            )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (entry.isNavigation) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.author.isNotBlank()) {
                        Text(
                            text = entry.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.summary.isNotBlank()) {
                        Text(
                            text = entry.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (entry.isNavigation) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open catalog",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (entry.acquisitionLinks.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    entry.acquisitionLinks.forEach { link ->
                        val taskId = "opds_${entry.id.hashCode()}_${link.formatLabel}"
                        val task = tasksById[taskId]
                        when (task?.status) {
                            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.IMPORTING -> {
                                OutlinedButton(
                                    onClick = { onCancel(taskId) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Cancel ${link.formatLabel}", fontSize = 11.sp)
                                }
                            }
                            DownloadStatus.COMPLETED -> {
                                Button(
                                    onClick = { task.importedBookId?.let(onOpenBook) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Open ${link.formatLabel}", fontSize = 11.sp)
                                }
                            }
                            else -> {
                                Button(
                                    onClick = { onDownload(link.formatLabel, link.href) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(link.formatLabel, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                entry.acquisitionLinks.forEach { link ->
                    val task = tasksById["opds_${entry.id.hashCode()}_${link.formatLabel}"]
                    if (task != null && task.isActive) {
                        Spacer(Modifier.height(6.dp))
                        val frac = task.progressFraction
                        if (frac != null && task.status == DownloadStatus.DOWNLOADING) {
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddBookServerDialog(
    onAdd: (CustomBookServer) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var feedUrl by remember { mutableStateOf("") }
    var searchTemplate by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add OPDS Book Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorText = null
                    },
                    label = { Text("Server Name") },
                    placeholder = { Text("e.g. My Calibre / Kavita") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = feedUrl,
                    onValueChange = {
                        feedUrl = it
                        errorText = null
                    },
                    label = { Text("OPDS Feed URL (HTTPS)") },
                    placeholder = { Text("https://example.com/opds") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = searchTemplate,
                    onValueChange = { searchTemplate = it },
                    label = { Text("Search URL Template (Optional)") },
                    placeholder = { Text("https://example.com/opds/search?q={query}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = {
                        name = "Standard Ebooks"
                        feedUrl = "https://standardebooks.org/feeds/opds"
                        searchTemplate = ""
                        errorText = null
                    }
                ) {
                    Text("Fill preset: Standard Ebooks OPDS")
                }
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val cleanUrl = feedUrl.trim()
                    when {
                        cleanName.isBlank() -> errorText = "Enter a server name."
                        !cleanUrl.startsWith("https://", ignoreCase = true) -> {
                            errorText = "URL must start with https://"
                        }
                        else -> {
                            onAdd(
                                CustomBookServer(
                                    id = "srv_${UUID.randomUUID().toString().take(8)}",
                                    name = cleanName,
                                    feedUrl = cleanUrl,
                                    searchUrlTemplate = searchTemplate.trim()
                                )
                            )
                        }
                    }
                }
            ) {
                Text("Save Server")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
