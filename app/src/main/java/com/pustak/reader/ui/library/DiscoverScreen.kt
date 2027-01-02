package com.pustak.reader.ui.library

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pustak.reader.data.book.BookDownloadManager
import com.pustak.reader.data.book.BookImporter
import com.pustak.reader.data.book.ClassicBookItem
import com.pustak.reader.data.book.DiscoverBookItem
import com.pustak.reader.data.book.DiscoverListDef
import com.pustak.reader.data.book.DownloadSourceOption
import com.pustak.reader.data.book.DownloadStatus
import com.pustak.reader.data.book.DownloadTask
import com.pustak.reader.data.book.FreeCatalogSource
import com.pustak.reader.data.book.GutenbergRepository
import com.pustak.reader.data.book.OpenLibraryDiscoverRepository
import kotlin.math.abs

private data class FreeTopicOption(
    val label: String,
    val topic: String = "",
    val yearStart: Int? = null,
    val yearEnd: Int? = null
)

private val FREE_EPUB_TOPICS = listOf(
    FreeTopicOption("Most Popular"),
    FreeTopicOption("19th Century", yearStart = 1800, yearEnd = 1899),
    FreeTopicOption("20th Century", yearStart = 1900, yearEnd = 1999),
    FreeTopicOption("Short Stories", topic = "short stories"),
    FreeTopicOption("Children & Fables", topic = "children"),
    FreeTopicOption("Fairy Tales", topic = "fairy tales"),
    FreeTopicOption("Adventure", topic = "adventure"),
    FreeTopicOption("Mystery", topic = "mystery"),
    FreeTopicOption("Detective", topic = "detective"),
    FreeTopicOption("Romance", topic = "romance"),
    FreeTopicOption("Sci-Fi", topic = "science fiction"),
    FreeTopicOption("Fantasy", topic = "fantasy"),
    FreeTopicOption("Horror", topic = "horror"),
    FreeTopicOption("Humor", topic = "humor"),
    FreeTopicOption("Drama & Plays", topic = "drama"),
    FreeTopicOption("Poetry", topic = "poetry"),
    FreeTopicOption("Mythology", topic = "mythology"),
    FreeTopicOption("Philosophy", topic = "philosophy"),
    FreeTopicOption("Biography", topic = "biography"),
    FreeTopicOption("History", topic = "history"),
    FreeTopicOption("Travel", topic = "travel"),
    FreeTopicOption("Science", topic = "science")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    bookImporter: BookImporter,
    initialTab: Int = 0,
    onOpenBookById: (Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloadTasks by BookDownloadManager.tasks.collectAsState()
    val tasksById = remember(downloadTasks) { downloadTasks.associateBy { it.id } }
    val activeDownloadCount = remember(downloadTasks) { downloadTasks.count { it.isRunning } }

    var showDownloadsSheet by remember { mutableStateOf(false) }

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) } // 0=Lists, 1=Genres, 2=Free
    var searchQuery by remember { mutableStateOf("") }
    var activeSearchTerm by remember { mutableStateOf("") }
    var freeOnlyFilter by remember { mutableStateOf(false) }

    var openedRankedList by remember { mutableStateOf<DiscoverListDef?>(null) }
    var openedGenreList by remember { mutableStateOf<DiscoverListDef?>(null) }
    var selectedFreeSource by remember { mutableStateOf(FreeCatalogSource.ARCHIVE_FREE) }
    var openedFreeTopic by remember { mutableStateOf<FreeTopicOption?>(null) }
    val selectedFreeTopic: FreeTopicOption = openedFreeTopic ?: FREE_EPUB_TOPICS.first()
    var freeSearchQuery by remember { mutableStateOf("") }

    var discoverItems by remember { mutableStateOf<List<DiscoverBookItem>>(emptyList()) }
    var isLoadingDiscover by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var hasMorePages by remember { mutableStateOf(false) }
    var discoverError by remember { mutableStateOf<String?>(null) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var freeItems by remember { mutableStateOf<List<ClassicBookItem>>(emptyList()) }
    var archiveFreeItems by remember { mutableStateOf<List<DiscoverBookItem>>(emptyList()) }
    var isLoadingFree by remember { mutableStateOf(false) }
    var isLoadingMoreFree by remember { mutableStateOf(false) }
    var freePage by remember { mutableIntStateOf(1) }
    var freeHasMore by remember { mutableStateOf(false) }
    var freeError by remember { mutableStateOf<String?>(null) }
    var discoverYearFrom by remember { mutableStateOf("") }
    var discoverYearTo by remember { mutableStateOf("") }
    var freeYearFrom by remember { mutableStateOf("") }
    var freeYearTo by remember { mutableStateOf("") }

    var selectedBookDetail by remember { mutableStateOf<DiscoverBookItem?>(null) }

    val openedListDef: DiscoverListDef? = if (selectedTab == 0) openedRankedList else if (selectedTab == 1) openedGenreList else null
    val isViewingBooks = selectedTab < 2 && (activeSearchTerm.isNotBlank() || openedListDef != null)

    fun parseYear(text: String): Int? = text.trim().takeIf { it.length == 4 }?.toIntOrNull()?.takeIf { it in 0..3000 }
    val discoverYearStart = parseYear(discoverYearFrom)
    val discoverYearEnd = parseYear(discoverYearTo)
    val freeYearStart = parseYear(freeYearFrom)
    val freeYearEnd = parseYear(freeYearTo)

    val isViewingFreeBooks = selectedTab == 2 && (
        selectedFreeSource == FreeCatalogSource.STANDARD_EBOOKS ||
            openedFreeTopic != null ||
            freeSearchQuery.isNotBlank() ||
            freeYearStart != null ||
            freeYearEnd != null
        )

    BackHandler(enabled = isViewingBooks || (isViewingFreeBooks && selectedFreeSource != FreeCatalogSource.STANDARD_EBOOKS)) {
        if (selectedTab == 2) {
            if (freeSearchQuery.isNotBlank()) {
                freeSearchQuery = ""
            } else if (freeYearFrom.isNotBlank() || freeYearTo.isNotBlank()) {
                freeYearFrom = ""
                freeYearTo = ""
            } else {
                openedFreeTopic = null
            }
            archiveFreeItems = emptyList()
            freeItems = emptyList()
            freeError = null
            freePage = 1
            freeHasMore = false
        } else {
            if (activeSearchTerm.isNotBlank()) {
                searchQuery = ""
                activeSearchTerm = ""
            } else if (selectedTab == 0) {
                openedRankedList = null
            } else if (selectedTab == 1) {
                openedGenreList = null
            }
            discoverItems = emptyList()
            discoverError = null
            currentPage = 1
            hasMorePages = false
        }
    }

    val visibleDiscoverItems = remember(discoverItems, freeOnlyFilter) {
        if (freeOnlyFilter) discoverItems.filter { it.isPublicDomain || !it.iaIdentifier.isNullOrBlank() } else discoverItems
    }

    LaunchedEffect(selectedTab, openedListDef?.id, activeSearchTerm, refreshNonce, discoverYearStart, discoverYearEnd, freeOnlyFilter) {
        if (selectedTab >= 2) return@LaunchedEffect
        val listDef = openedListDef
        if (activeSearchTerm.isBlank() && listDef == null) {
            discoverItems = emptyList()
            discoverError = null
            currentPage = 1
            hasMorePages = false
            return@LaunchedEffect
        }
        isLoadingDiscover = true
        isLoadingMore = false
        discoverError = null
        currentPage = 1
        hasMorePages = false
        val force = refreshNonce > 0
        val result = if (activeSearchTerm.isNotBlank()) {
            OpenLibraryDiscoverRepository.searchBooks(
                query = activeSearchTerm,
                page = 1,
                yearStart = discoverYearStart,
                yearEnd = discoverYearEnd,
                publicDomainOnly = freeOnlyFilter
            )
        } else {
            OpenLibraryDiscoverRepository.fetchList(
                context = context,
                listDef = listDef!!,
                page = 1,
                freeOnly = freeOnlyFilter,
                yearStart = discoverYearStart,
                yearEnd = discoverYearEnd,
                forceRefresh = force
            )
        }
        result
            .onSuccess { items ->
                discoverItems = items
                hasMorePages = items.size >= (if (freeOnlyFilter) 8 else OpenLibraryDiscoverRepository.PAGE_SIZE / 2)
            }
            .onFailure { discoverError = it.message ?: "Could not load catalog. Check internet connection." }
        isLoadingDiscover = false
    }

    fun loadMoreDiscoverBooks() {
        if (isLoadingDiscover || isLoadingMore || !hasMorePages) return
        val listDef = openedListDef
        if (activeSearchTerm.isBlank() && listDef == null) return
        isLoadingMore = true
        scope.launch {
            var nextPage = currentPage + 1
            var attempts = 0
            val maxAttempts = 3
            var canContinue = hasMorePages
            val seen = discoverItems.mapTo(HashSet()) { it.workKey.ifBlank { "${it.title}_${it.author}" } }
            val accumulated = mutableListOf<DiscoverBookItem>()
            val minPageSize = if (freeOnlyFilter) 8 else OpenLibraryDiscoverRepository.PAGE_SIZE / 2

            while (attempts < maxAttempts && canContinue && accumulated.isEmpty()) {
                attempts++
                val result = if (activeSearchTerm.isNotBlank()) {
                    OpenLibraryDiscoverRepository.searchBooks(
                        query = activeSearchTerm,
                        page = nextPage,
                        yearStart = discoverYearStart,
                        yearEnd = discoverYearEnd,
                        publicDomainOnly = freeOnlyFilter
                    )
                } else {
                    OpenLibraryDiscoverRepository.fetchList(
                        context = context,
                        listDef = listDef!!,
                        page = nextPage,
                        freeOnly = freeOnlyFilter,
                        yearStart = discoverYearStart,
                        yearEnd = discoverYearEnd
                    )
                }
                if (result.isFailure) {
                    val err = result.exceptionOrNull()
                    Toast.makeText(context, err?.message ?: "Could not load more books", Toast.LENGTH_SHORT).show()
                    break
                }
                val more = result.getOrThrow()
                val fresh = more.filter { seen.add(it.workKey.ifBlank { "${it.title}_${it.author}" }) }
                if (fresh.isNotEmpty()) {
                    accumulated.addAll(fresh)
                }
                currentPage = nextPage
                nextPage++
                canContinue = more.size >= minPageSize
            }

            if (accumulated.isNotEmpty()) {
                discoverItems = discoverItems + accumulated
            }
            hasMorePages = canContinue
            isLoadingMore = false
        }
    }

    LaunchedEffect(selectedTab, selectedFreeSource, openedFreeTopic, freeSearchQuery, refreshNonce, freeYearStart, freeYearEnd) {
        if (selectedTab != 2) return@LaunchedEffect
        if (!isViewingFreeBooks) {
            archiveFreeItems = emptyList()
            freeItems = emptyList()
            freeError = null
            freePage = 1
            freeHasMore = false
            return@LaunchedEffect
        }
        isLoadingFree = true
        isLoadingMoreFree = false
        freeError = null
        freePage = 1
        freeHasMore = false
        val force = refreshNonce > 0
        val effectiveYearStart = freeYearStart ?: selectedFreeTopic.yearStart
        val effectiveYearEnd = freeYearEnd ?: selectedFreeTopic.yearEnd
        when (selectedFreeSource) {
            FreeCatalogSource.ARCHIVE_FREE -> {
                val result = OpenLibraryDiscoverRepository.fetchPublicDomainBooks(
                    context = context,
                    query = freeSearchQuery,
                    topic = selectedFreeTopic.topic,
                    yearStart = effectiveYearStart,
                    yearEnd = effectiveYearEnd,
                    page = 1,
                    forceRefresh = force
                )
                result
                    .onSuccess {
                        archiveFreeItems = it
                        freeHasMore = it.size >= (OpenLibraryDiscoverRepository.PAGE_SIZE / 2)
                    }
                    .onFailure { freeError = it.message ?: "Could not load public-domain catalog." }
            }
            FreeCatalogSource.STANDARD_EBOOKS -> {
                GutenbergRepository.fetchStandardEbooks(
                    query = freeSearchQuery,
                    context = context,
                    forceRefresh = force
                )
                    .onSuccess {
                        freeItems = it
                        freeHasMore = false
                    }
                    .onFailure { freeError = it.message ?: "Could not load Standard Ebooks catalog." }
            }
            FreeCatalogSource.GUTENBERG -> {
                GutenbergRepository.searchClassics(
                    query = freeSearchQuery,
                    topic = selectedFreeTopic.topic,
                    authorYearStart = effectiveYearStart,
                    authorYearEnd = effectiveYearEnd,
                    context = context,
                    forceRefresh = force
                )
                    .onSuccess {
                        freeItems = it
                        freeHasMore = false
                    }
                    .onFailure { freeError = it.message ?: "Could not load Project Gutenberg catalog." }
            }
        }
        isLoadingFree = false
    }

    fun loadMoreFreeBooks() {
        if (isLoadingFree || isLoadingMoreFree || !freeHasMore) return
        val nextPage = freePage + 1
        isLoadingMoreFree = true
        scope.launch {
            val effectiveYearStart = freeYearStart ?: selectedFreeTopic.yearStart
            val effectiveYearEnd = freeYearEnd ?: selectedFreeTopic.yearEnd
            if (selectedFreeSource == FreeCatalogSource.ARCHIVE_FREE) {
                OpenLibraryDiscoverRepository.fetchPublicDomainBooks(
                    context = context,
                    query = freeSearchQuery,
                    topic = selectedFreeTopic.topic,
                    yearStart = effectiveYearStart,
                    yearEnd = effectiveYearEnd,
                    page = nextPage
                ).onSuccess { more ->
                    val seen = archiveFreeItems.mapTo(HashSet()) { it.workKey.ifBlank { "${it.title}_${it.author}" } }
                    val fresh = more.filter { seen.add(it.workKey.ifBlank { "${it.title}_${it.author}" }) }
                    if (fresh.isNotEmpty()) {
                        archiveFreeItems = archiveFreeItems + fresh
                        freePage = nextPage
                    }
                    freeHasMore = more.size >= (OpenLibraryDiscoverRepository.PAGE_SIZE / 2)
                }.onFailure {
                    Toast.makeText(context, it.message ?: "Could not load more books", Toast.LENGTH_SHORT).show()
                }
            }
            isLoadingMoreFree = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Discover & Lists",
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Serif
                        )
                        Text(
                            text = "Live from Open Library & Project Gutenberg",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showDownloadsSheet = true }) {
                        if (activeDownloadCount > 0) {
                            BadgedBox(
                                badge = { Badge { Text(activeDownloadCount.toString()) } }
                            ) {
                                Icon(Icons.Default.Downloading, contentDescription = "Downloads")
                            }
                        } else {
                            Icon(Icons.Default.Download, contentDescription = "Downloads")
                        }
                    }
                    IconButton(onClick = { refreshNonce++ }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh live lists")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Compact live banner when any download is active
            if (activeDownloadCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDownloadsSheet = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Downloading $activeDownloadCount book${if (activeDownloadCount > 1) "s" else ""}… Tap to view",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = "Queue",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = {
                        selectedTab = 0
                        activeSearchTerm = ""
                    },
                    text = { Text("Lists", maxLines = 1, softWrap = false) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        activeSearchTerm = ""
                    },
                    text = { Text("Genres", maxLines = 1, softWrap = false) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Free", maxLines = 1, softWrap = false) }
                )
            }

            if (selectedTab < 2) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        if (it.isBlank()) activeSearchTerm = ""
                    },
                    placeholder = { Text("Search any book or author live…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    activeSearchTerm = ""
                                }
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { activeSearchTerm = searchQuery.trim() }
                    ),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = discoverYearFrom,
                        onValueChange = { discoverYearFrom = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year from") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = discoverYearTo,
                        onValueChange = { discoverYearTo = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year to") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    if (discoverYearFrom.isNotBlank() || discoverYearTo.isNotBlank()) {
                        TextButton(onClick = { discoverYearFrom = ""; discoverYearTo = "" }) { Text("Clear") }
                    }
                }

                val defs = if (selectedTab == 0) {
                    OpenLibraryDiscoverRepository.RANKED_LISTS
                } else {
                    OpenLibraryDiscoverRepository.GENRE_LISTS
                }

                if (!isViewingBooks) {
                    // Vertical Lists / Genres directory (tap any row to open its full book catalog)
                    Text(
                        text = if (selectedTab == 0) {
                            "${defs.size} curated live lists · Tap any list to browse books"
                        } else {
                            "${defs.size} genres · Tap any genre to browse books"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(defs, key = { it.id }) { def ->
                            DiscoverCategoryCard(
                                def = def,
                                onClick = {
                                    activeSearchTerm = ""
                                    freeOnlyFilter = false
                                    if (selectedTab == 0) openedRankedList = def else openedGenreList = def
                                }
                            )
                        }
                    }
                } else {
                    // Opened List / Genre / Search header + paginated books
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (activeSearchTerm.isNotBlank()) {
                                    searchQuery = ""
                                    activeSearchTerm = ""
                                } else if (selectedTab == 0) {
                                    openedRankedList = null
                                } else {
                                    openedGenreList = null
                                }
                                discoverItems = emptyList()
                                discoverError = null
                                currentPage = 1
                                hasMorePages = false
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to lists")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeSearchTerm.isNotBlank()) {
                                    "Search: \"$activeSearchTerm\""
                                } else openedListDef?.title.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val countNote = if (freeOnlyFilter) {
                                "${visibleDiscoverItems.size} free public-domain books"
                            } else if (discoverItems.isNotEmpty()) {
                                "${discoverItems.size}${if (hasMorePages) "+" else ""} books loaded · Green = free"
                            } else {
                                openedListDef?.subtitle ?: "Live results from Open Library"
                            }
                            Text(
                                text = countNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilterChip(
                            selected = freeOnlyFilter,
                            onClick = { freeOnlyFilter = !freeOnlyFilter },
                            label = { Text("Free", maxLines = 1, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF2E7D32).copy(alpha = 0.16f),
                                selectedLabelColor = Color(0xFF1B5E20)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = freeOnlyFilter,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                selectedBorderColor = Color(0xFF2E7D32).copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }

                    when {
                        isLoadingDiscover -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator()
                                    Text(
                                        text = "Loading books…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        discoverError != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = discoverError!!,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = { refreshNonce++ }) {
                                                Text("Retry")
                                            }
                                            OutlinedButton(onClick = { selectedTab = 2 }) {
                                                Text("Browse Free")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        visibleDiscoverItems.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (freeOnlyFilter) {
                                            "No public-domain books loaded yet on this page. Tap Load More or open the Free tab."
                                        } else {
                                            "No books found for this list right now."
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (freeOnlyFilter) {
                                            OutlinedButton(onClick = { freeOnlyFilter = false }) {
                                                Text("Show All")
                                            }
                                        } else {
                                            Button(onClick = { selectedTab = 2 }) {
                                                Text("Open Free Tab")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            val listState = rememberLazyListState()
                            LaunchedEffect(listState, visibleDiscoverItems.size, hasMorePages, isLoadingMore, isLoadingDiscover, activeSearchTerm, discoverYearStart, discoverYearEnd, freeOnlyFilter, openedListDef?.id) {
                                snapshotFlow {
                                    val info = listState.layoutInfo
                                    val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    val total = info.totalItemsCount
                                    last to total
                                }.collect { (last, total) ->
                                    if (total > 0 && last >= total - 5 && hasMorePages && !isLoadingMore && !isLoadingDiscover) {
                                        loadMoreDiscoverBooks()
                                    }
                                }
                            }
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(visibleDiscoverItems, key = { it.workKey.ifBlank { "${it.title}_${it.author}" } }) { item ->
                                    DiscoverBookRow(
                                        item = item,
                                        onClick = { selectedBookDetail = item }
                                    )
                                }
                                if (isLoadingMore) {
                                    item(key = "load_more_footer") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                                Text(
                                                    "Loading more books…",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (selectedTab == 2) {
                // Free Downloadable EPUBs (Project Gutenberg OPDS + Gutendex + Standard Ebooks OPDS)
                OutlinedTextField(
                    value = freeSearchQuery,
                    onValueChange = { freeSearchQuery = it },
                    placeholder = {
                        Text(
                            if (selectedFreeSource == FreeCatalogSource.STANDARD_EBOOKS) {
                                "Filter Standard Ebooks…"
                            } else {
                                "Search free downloadable EPUBs…"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (freeSearchQuery.isNotBlank()) {
                            IconButton(onClick = { freeSearchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )

                // Source switcher row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FreeCatalogSource.entries.forEach { src ->
                        val active = selectedFreeSource == src
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedFreeSource = src
                                freeSearchQuery = ""
                            },
                            label = {
                                Text(
                                    src.label,
                                    maxLines = 1,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = active,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        )
                    }
                }

                if (selectedFreeSource != FreeCatalogSource.STANDARD_EBOOKS) Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = freeYearFrom,
                        onValueChange = { freeYearFrom = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year from") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = freeYearTo,
                        onValueChange = { freeYearTo = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year to") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    if (freeYearFrom.isNotBlank() || freeYearTo.isNotBlank()) {
                        TextButton(onClick = { freeYearFrom = ""; freeYearTo = "" }) { Text("Clear") }
                    }
                }

                if (!isViewingFreeBooks) {
                    Text(
                        text = "${FREE_EPUB_TOPICS.size} free public-domain categories · Tap to browse",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(FREE_EPUB_TOPICS, key = { it.label }) { opt ->
                            val subtitle = when {
                                opt.yearStart != null && opt.yearEnd != null -> "Public-domain books from ${opt.yearStart}–${opt.yearEnd}"
                                opt.topic.isNotBlank() -> "Free downloadable ${opt.topic} books"
                                else -> "Most popular free downloadable classics"
                            }
                            DiscoverCategoryCard(
                                def = DiscoverListDef(
                                    id = "free_${opt.label}",
                                    title = opt.label,
                                    subtitle = subtitle,
                                    group = com.pustak.reader.data.book.DiscoverListGroup.GENRES,
                                    endpointPath = ""
                                ),
                                onClick = {
                                    freeSearchQuery = ""
                                    openedFreeTopic = opt
                                }
                            )
                        }
                    }
                } else {
                    if (selectedFreeSource != FreeCatalogSource.STANDARD_EBOOKS) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (freeSearchQuery.isNotBlank()) {
                                        freeSearchQuery = ""
                                    } else if (freeYearFrom.isNotBlank() || freeYearTo.isNotBlank()) {
                                        freeYearFrom = ""
                                        freeYearTo = ""
                                    } else {
                                        openedFreeTopic = null
                                    }
                                    archiveFreeItems = emptyList()
                                    freeItems = emptyList()
                                    freeError = null
                                    freePage = 1
                                    freeHasMore = false
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to free categories")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (freeSearchQuery.isNotBlank()) {
                                        "Search: \"$freeSearchQuery\""
                                    } else selectedFreeTopic.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val count = if (selectedFreeSource == FreeCatalogSource.ARCHIVE_FREE) {
                                    archiveFreeItems.size
                                } else freeItems.size
                                Text(
                                    text = if (count > 0) "$count${if (freeHasMore) "+" else ""} free books · ${selectedFreeSource.label}" else selectedFreeSource.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    val isCurrentFreeEmpty = if (selectedFreeSource == FreeCatalogSource.ARCHIVE_FREE) {
                        archiveFreeItems.isEmpty()
                    } else {
                        freeItems.isEmpty()
                    }

                    when {
                    isLoadingFree -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Loading ${selectedFreeSource.label} books…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    freeError != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = "${selectedFreeSource.label} took too long or failed to respond.",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = freeError!!,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { refreshNonce++ }) { Text("Retry") }
                                        val other = if (selectedFreeSource == FreeCatalogSource.ARCHIVE_FREE) {
                                            FreeCatalogSource.STANDARD_EBOOKS
                                        } else FreeCatalogSource.ARCHIVE_FREE
                                        OutlinedButton(onClick = { selectedFreeSource = other }) {
                                            Text("Try ${other.label}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    isCurrentFreeEmpty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No free books found here.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    selectedFreeSource == FreeCatalogSource.ARCHIVE_FREE -> {
                        val listState = rememberLazyListState()
                        LaunchedEffect(listState, archiveFreeItems.size, freeHasMore, isLoadingMoreFree, isLoadingFree, freeYearStart, freeYearEnd, selectedFreeTopic, selectedFreeSource, freeSearchQuery) {
                            snapshotFlow {
                                val info = listState.layoutInfo
                                (info.visibleItemsInfo.lastOrNull()?.index ?: 0) to info.totalItemsCount
                            }.collect { (last, total) ->
                                if (total > 0 && last >= total - 5 && freeHasMore && !isLoadingMoreFree && !isLoadingFree) {
                                    loadMoreFreeBooks()
                                }
                            }
                        }
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(archiveFreeItems, key = { it.workKey.ifBlank { "${it.title}_${it.author}" } }) { item ->
                                DiscoverBookRow(
                                    item = item,
                                    onClick = { selectedBookDetail = item }
                                )
                            }
                            if (isLoadingMoreFree) {
                                item("free_more") {
                                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(freeItems, key = { "${it.sourceLabel}_${it.id}_${it.epubUrl}" }) { item ->
                                val taskId = "${item.sourceLabel.lowercase().replace(" ", "_")}_${item.id}"
                                val task = tasksById[taskId]
                                FreeClassicDownloadCard(
                                    item = item,
                                    task = task,
                                    onDownload = {
                                        BookDownloadManager.enqueue(
                                            context = context,
                                            option = DownloadSourceOption(
                                                id = taskId,
                                                title = item.title,
                                                author = item.author,
                                                sourceLabel = item.sourceLabel,
                                                formatLabel = "EPUB",
                                                downloadUrl = item.epubUrl
                                            ),
                                            bookImporter = bookImporter
                                        )
                                        Toast.makeText(context, "Added to Downloads", Toast.LENGTH_SHORT).show()
                                    },
                                    onCancel = { BookDownloadManager.cancel(taskId) },
                                    onOpen = {
                                        task?.importedBookId?.let(onOpenBookById)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

    selectedBookDetail?.let { book ->
        DiscoverBookDetailSheet(
            book = book,
            tasksById = tasksById,
            onDownloadOption = { option ->
                BookDownloadManager.enqueue(context, option, bookImporter)
                Toast.makeText(context, "Downloading ${option.formatLabel}…", Toast.LENGTH_SHORT).show()
            },
            onCancelTask = { BookDownloadManager.cancel(it) },
            onOpenBookById = { id ->
                selectedBookDetail = null
                onOpenBookById(id)
            },
            onSearchFreeEpub = {
                selectedBookDetail = null
                freeSearchQuery = book.title
                selectedTab = 2
            },
            onDismiss = { selectedBookDetail = null }
        )
    }

    if (showDownloadsSheet) {
        DownloadsQueueSheet(
            tasks = downloadTasks,
            onCancel = { BookDownloadManager.cancel(it) },
            onPause = { BookDownloadManager.pause(it) },
            onResume = { BookDownloadManager.resume(context, it) },
            onRetry = { BookDownloadManager.retry(context, it, bookImporter) },
            onOpenBook = { id ->
                showDownloadsSheet = false
                onOpenBookById(id)
            },
            onClearFinished = { BookDownloadManager.clearFinished() },
            onDismiss = { showDownloadsSheet = false }
        )
    }
}

@Composable
private fun FreeClassicDownloadCard(
    item: ClassicBookItem,
    task: DownloadTask?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    var coverBitmap by remember(item.coverUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.coverUrl) {
        val url = item.coverUrl
        if (!url.isNullOrBlank()) {
            coverBitmap = OpenLibraryDiscoverRepository.fetchCoverBitmap(url, context)
        }
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DiscoverCoverThumb(
                    title = item.title,
                    bitmap = coverBitmap,
                    modifier = Modifier
                        .size(width = 48.dp, height = 70.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF2E7D32).copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "EPUB",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1B5E20),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = if (item.downloadCount > 0) "${item.downloadCount} dl" else item.sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                when (task?.status) {
                    DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.IMPORTING -> {
                        OutlinedButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel", fontSize = 11.sp)
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Button(
                            onClick = onOpen,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open", fontSize = 12.sp)
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownload,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (task?.status == DownloadStatus.FAILED) "Retry" else "Get", fontSize = 12.sp)
                        }
                    }
                }
            }
            if (task != null && task.isActive) {
                Spacer(Modifier.height(8.dp))
                val frac = task.progressFraction
                when {
                    frac != null && (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PAUSED) ->
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    task.status != DownloadStatus.PAUSED ->
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(3.dp))
                val statusText = when (task.status) {
                    DownloadStatus.QUEUED -> "Queued…"
                    DownloadStatus.PAUSED -> "Paused — tap Get/Resume to continue"
                    DownloadStatus.IMPORTING -> "Importing into Library…"
                    else -> {
                        val done = BookDownloadManager.formatBytes(task.downloadedBytes)
                        val total = if (task.totalBytes > 0) " / ${BookDownloadManager.formatBytes(task.totalBytes)}" else ""
                        val speed = BookDownloadManager.formatSpeed(task.speedBytesPerSec)
                        "$done$total" + if (speed.isNotBlank()) " · $speed" else ""
                    }
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (task?.status == DownloadStatus.FAILED && !task.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = task.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun DiscoverCategoryCard(
    def: DiscoverListDef,
    onClick: () -> Unit
) {
    val palette = listOf(
        Color(0xFF4A6B5D),
        Color(0xFF6B4E3D),
        Color(0xFF3E5673),
        Color(0xFF6C4A6E),
        Color(0xFF7A5B32),
        Color(0xFF2E6B62)
    )
    val accent = palette[abs(def.id.hashCode()) % palette.size]

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = def.title.firstOrNull()?.uppercase() ?: "L",
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = def.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = def.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open list",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun DiscoverBookRow(
    item: DiscoverBookItem,
    onClick: () -> Unit
) {
    val coverUrl = item.coverUrl("S")
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DiscoverCoverThumb(
                title = item.title,
                bitmap = null,
                coverUrl = coverUrl,
                modifier = Modifier
                    .size(width = 52.dp, height = 74.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.firstPublishYear != null) {
                        Text(
                            text = item.firstPublishYear.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.ratingAverage != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${"%.1f".format(item.ratingAverage)}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (item.isPublicDomain) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF2E7D32).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "Free",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1B5E20),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (item.editionCount > 0) {
                        Text(
                            text = "${item.editionCount} ed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            IconButton(onClick = onClick) {
                if (item.isPublicDomain) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download free book",
                        tint = Color(0xFF1B5E20),
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "View details",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverCoverThumb(
    title: String,
    bitmap: Bitmap?,
    coverUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val palette = listOf(Color(0xFF4A6B5D), Color(0xFF6B4E3D), Color(0xFF3E5673), Color(0xFF6C4A6E), Color(0xFF7A5B32))
    val bg = palette[abs(title.hashCode()) % palette.size]
    Box(modifier = modifier.background(bg), contentAlignment = Alignment.Center) {
        when {
            !coverUrl.isNullOrBlank() -> {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(coverUrl).crossfade(true).size(320, 480).build(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            bitmap != null -> Image(bitmap = bitmap.asImageBitmap(), contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Text(text = title.firstOrNull()?.uppercase() ?: "B", color = Color.White, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, fontSize = 20.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverBookDetailSheet(
    book: DiscoverBookItem,
    tasksById: Map<String, DownloadTask>,
    onDownloadOption: (DownloadSourceOption) -> Unit,
    onCancelTask: (String) -> Unit,
    onOpenBookById: (Long) -> Unit,
    onSearchFreeEpub: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var description by remember(book.workKey) { mutableStateOf<String?>(null) }
    var isLoadingDesc by remember(book.workKey) { mutableStateOf(true) }
    var coverBitmap by remember(book.coverId) { mutableStateOf<Bitmap?>(null) }

    var downloadOptions by remember(book.workKey, book.title) { mutableStateOf<List<DownloadSourceOption>>(emptyList()) }
    var isCheckingSources by remember(book.workKey, book.title) { mutableStateOf(true) }

    LaunchedEffect(book.workKey) {
        isLoadingDesc = true
        description = OpenLibraryDiscoverRepository.fetchWorkDescription(book.workKey)
        isLoadingDesc = false
    }
    LaunchedEffect(book.coverId) {
        val url = book.coverUrl("M")
        if (url != null) {
            coverBitmap = OpenLibraryDiscoverRepository.fetchCoverBitmap(url, context)
        }
    }
    LaunchedEffect(book.workKey, book.title) {
        isCheckingSources = true
        downloadOptions = OpenLibraryDiscoverRepository.resolveDownloadSources(book)
        isCheckingSources = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                DiscoverCoverThumb(
                    title = book.title,
                    bitmap = coverBitmap,
                    coverUrl = book.coverUrl("M"),
                    modifier = Modifier
                        .size(width = 86.dp, height = 126.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    val metaLine = buildList {
                        book.firstPublishYear?.let { add("First published $it") }
                        if (book.editionCount > 0) add("${book.editionCount} editions")
                        book.ratingAverage?.let { add("★ ${"%.1f".format(it)}") }
                    }.joinToString(" · ")
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (isLoadingDesc) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("Loading description…", style = MaterialTheme.typography.bodySmall)
                }
            } else if (!description.isNullOrBlank()) {
                Text(
                    text = description!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Direct Download Options Section
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Download Options",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    when {
                        isCheckingSources -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Checking Project Gutenberg & Internet Archive…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        downloadOptions.isEmpty() -> {
                            Text(
                                text = "No direct public-domain EPUB/PDF found automatically for this title.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> {
                            downloadOptions.forEach { opt ->
                                val task = tasksById[opt.id]
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${opt.sourceLabel} · ${opt.formatLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = opt.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        when (task?.status) {
                                            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.IMPORTING -> {
                                                OutlinedButton(
                                                    onClick = { onCancelTask(opt.id) },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                                ) {
                                                    Text("Cancel", fontSize = 11.sp)
                                                }
                                            }
                                            DownloadStatus.COMPLETED -> {
                                                Button(
                                                    onClick = { task.importedBookId?.let(onOpenBookById) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                ) {
                                                    Text("Open", fontSize = 12.sp)
                                                }
                                            }
                                            else -> {
                                                Button(
                                                    onClick = { onDownloadOption(opt) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                ) {
                                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Download", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                    if (task != null && task.isActive) {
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
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSearchFreeEpub,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Free EPUBs", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(book.openLibraryUrl()))
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Open Library", fontSize = 12.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadsQueueSheet(
    tasks: List<DownloadTask>,
    onCancel: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onOpenBook: (Long) -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Downloads (${tasks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (tasks.any { !it.isActive }) {
                    TextButton(onClick = onClearFinished) {
                        Text("Clear finished")
                    }
                }
            }

            if (tasks.isEmpty()) {
                Text(
                    text = "No downloads yet. Tap any book in Lists, Genres, or Free EPUBs to download directly into your Library.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${task.sourceLabel} · ${task.formatLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    when (task.status) {
                                        DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton(onClick = { onPause(task.id) }) { Text("Pause", fontSize = 12.sp) }
                                                TextButton(onClick = { onCancel(task.id) }) { Text("Cancel", fontSize = 12.sp) }
                                            }
                                        }
                                        DownloadStatus.IMPORTING -> {
                                            TextButton(onClick = { onCancel(task.id) }, enabled = false) { Text("Importing…") }
                                        }
                                        DownloadStatus.PAUSED -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Button(
                                                    onClick = { onResume(task.id) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                ) { Text("Resume", fontSize = 12.sp) }
                                                TextButton(onClick = { onCancel(task.id) }) { Text("Cancel", fontSize = 12.sp) }
                                            }
                                        }
                                        DownloadStatus.COMPLETED -> {
                                            Button(
                                                onClick = { task.importedBookId?.let(onOpenBook) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) { Text("Open", fontSize = 12.sp) }
                                        }
                                        DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                                            OutlinedButton(
                                                onClick = { onRetry(task.id) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) { Text("Retry", fontSize = 12.sp) }
                                        }
                                    }
                                }
                                if (task.isActive) {
                                    Spacer(Modifier.height(6.dp))
                                    val frac = task.progressFraction
                                    when {
                                        task.status == DownloadStatus.PAUSED && frac != null ->
                                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                                        frac != null && task.status == DownloadStatus.DOWNLOADING ->
                                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                                        task.status != DownloadStatus.PAUSED ->
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    val label = when (task.status) {
                                        DownloadStatus.QUEUED -> "Queued…"
                                        DownloadStatus.PAUSED -> {
                                            val done = BookDownloadManager.formatBytes(task.downloadedBytes)
                                            "Paused · $done downloaded — Resume to continue"
                                        }
                                        DownloadStatus.IMPORTING -> "Importing into Library…"
                                        else -> {
                                            val done = BookDownloadManager.formatBytes(task.downloadedBytes)
                                            val total = if (task.totalBytes > 0) " / ${BookDownloadManager.formatBytes(task.totalBytes)}" else ""
                                            val speed = BookDownloadManager.formatSpeed(task.speedBytesPerSec)
                                            "$done$total" + if (speed.isNotBlank()) " · $speed" else ""
                                        }
                                    }
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (task.status == DownloadStatus.COMPLETED) {
                                    Text(
                                        text = if (task.alreadyInLibrary) "Already in Library" else "Added to Library",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF2E7D32)
                                    )
                                } else if (!task.errorMessage.isNullOrBlank()) {
                                    Text(
                                        text = task.errorMessage,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
