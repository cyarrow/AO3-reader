package io.github.cyarrow.ao3reader.ui.shelf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cyarrow.ao3reader.AppContainer
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.ao3.Ao3Exception
import io.github.cyarrow.ao3reader.data.LibraryEntry
import io.github.cyarrow.ao3reader.ui.common.BookCover
import io.github.cyarrow.ao3reader.ui.common.Cloth
import io.github.cyarrow.ao3reader.ui.common.assignCloths
import io.github.cyarrow.ao3reader.ui.common.errorMessage
import io.github.cyarrow.ao3reader.ui.home.progressLabel
import io.github.cyarrow.ao3reader.ui.motion.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class ShelfTab(val label: Int) {
    Reading(R.string.shelf_tab_reading),
    ToRead(R.string.shelf_tab_to_read),
    Finished(R.string.shelf_tab_finished),
    Updates(R.string.shelf_tab_updates);

    fun matches(e: LibraryEntry) = when (this) {
        Reading -> e.lastReadAt > 0 && !e.isFinished
        ToRead -> e.lastReadAt == 0L
        Finished -> e.isFinished
        Updates -> e.hasUpdate
    }
}

enum class ShelfSort(val label: Int) {
    LastRead(R.string.shelf_sort_last_read),
    Added(R.string.shelf_sort_added),
    Title(R.string.shelf_sort_title),
    Progress(R.string.shelf_sort_progress);

    fun sort(list: List<LibraryEntry>): List<LibraryEntry> = when (this) {
        LastRead -> list.sortedByDescending { maxOf(it.lastReadAt, it.addedAt) }
        Added -> list.sortedByDescending { it.addedAt }
        Title -> list.sortedBy { it.title.lowercase() }
        Progress -> list.sortedByDescending { if (it.isFinished) 1f else it.fraction }
    }
}

/** Every saved work (all readable offline): status tabs, search, sort, multi-select removal. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ShelfScreen(container: AppContainer, onRead: (Long) -> Unit, onOpenWork: (Long) -> Unit) {
    val library = container.library
    val entries by library.entries.collectAsState()
    val cloths = remember(entries) { assignCloths(entries.values) }
    var tab by rememberSaveable { mutableStateOf(ShelfTab.Reading) }
    var sort by rememberSaveable { mutableStateOf(ShelfSort.LastRead) }
    var sortMenu by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var queryVariants by remember { mutableStateOf(listOf<String>()) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var confirmRemove by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var checkProgress by remember { mutableStateOf("") }
    val busy = remember { mutableStateMapOf<Long, Boolean>() }
    var error by remember { mutableStateOf<Throwable?>(null) }
    val scope = rememberCoroutineScope()
    val selecting = selected.isNotEmpty()
    // Null until the saved choice is read, so the shelf never opens in one layout and jumps to the other.
    val covers by container.settings.shelfCovers.collectAsState(null)

    // Match the query in either Chinese script.
    LaunchedEffect(query) {
        val q = query.trim()
        queryVariants = if (q.isEmpty()) emptyList() else container.converter().variants(q).map { it.lowercase() }
    }

    val all = entries.values.toList()
    fun matchesQuery(e: LibraryEntry): Boolean {
        if (queryVariants.isEmpty()) return true
        val hay = (listOf(e.title) + e.authors + e.fandoms + e.relationships).joinToString("\n").lowercase()
        return queryVariants.any { it in hay }
    }
    val counts = ShelfTab.entries.associateWith { t -> all.count { t.matches(it) && matchesQuery(it) } }
    val shown = sort.sort(all.filter { tab.matches(it) && matchesQuery(it) })

    BackHandler(enabled = selecting) { selected = emptySet() }

    fun checkAll() {
        if (checking) return
        checking = true
        error = null
        scope.launch {
            val list = all.filter { it.chapterCount > 0 && !it.savedChapters.endsWith("/" + it.savedChapters.substringBefore('/')) }
            for ((i, e) in list.withIndex()) {
                checkProgress = "${i + 1}/${list.size}"
                try {
                    val chapters = container.ao3.fetchChapterCount(e.workId)
                    library.update(e.workId) { it?.copy(remoteChapters = chapters) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    error = ex
                    if (ex is Ao3Exception.RateLimited) break
                }
            }
            checking = false
        }
    }

    fun redownload(e: LibraryEntry) {
        busy[e.workId] = true
        scope.launch {
            try {
                container.works.load(e.workId, refresh = true)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                error = ex
            }
            busy.remove(e.workId)
        }
    }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text(stringResource(R.string.shelf_selected, selected.size)) },
                    navigationIcon = {
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
                    },
                    actions = {
                        selected.singleOrNull()?.let { id ->
                            IconButton(onClick = { selected = emptySet(); onOpenWork(id) }) {
                                Icon(Icons.Outlined.Info, stringResource(R.string.home_details))
                            }
                        }
                        IconButton(onClick = { selected = if (selected.containsAll(shown.map { it.workId })) emptySet() else shown.map { it.workId }.toSet() }) {
                            Icon(Icons.Filled.SelectAll, stringResource(R.string.shelf_select_all))
                        }
                        IconButton(onClick = { confirmRemove = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.remove)) }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.shelf_title)) },
                    actions = {
                        IconButton(onClick = { scope.launch { container.settings.setShelfCovers(covers != true) } }) {
                            if (covers == true) Icon(Icons.AutoMirrored.Filled.ViewList, stringResource(R.string.shelf_view_list))
                            else Icon(Icons.Filled.GridView, stringResource(R.string.shelf_view_covers))
                        }
                        Box {
                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.shelf_sort)) }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                ShelfSort.entries.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(s.label), fontWeight = if (s == sort) FontWeight.SemiBold else FontWeight.Normal) },
                                        onClick = { sort = s; sortMenu = false },
                                    )
                                }
                            }
                        }
                        if (checking) {
                            Text(checkProgress, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(16.dp))
                        } else {
                            IconButton(onClick = ::checkAll, enabled = all.isNotEmpty()) {
                                Icon(Icons.Filled.Refresh, stringResource(R.string.shelf_check))
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.shelf_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, null) } },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp, containerColor = MaterialTheme.colorScheme.surface) {
                ShelfTab.entries.forEach { t ->
                    Tab(selected = tab == t, onClick = { tab = t; selected = emptySet() },
                        text = { Text(stringResource(t.label) + "  " + counts[t]) })
                }
            }
            error?.let {
                Text(errorMessage(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            }
            fun onClick(e: LibraryEntry) = when {
                e.workId in selected -> selected = selected - e.workId
                selecting -> selected = selected + e.workId
                else -> onRead(e.workId)
            }
            when {
                covers == null -> Unit
                shown.isEmpty() -> Text(
                    stringResource(if (query.isNotBlank()) R.string.shelf_no_match else when (tab) {
                        ShelfTab.Reading -> R.string.shelf_empty_reading
                        ShelfTab.ToRead -> R.string.shelf_empty_to_read
                        ShelfTab.Finished -> R.string.shelf_empty_finished
                        ShelfTab.Updates -> R.string.shelf_no_updates
                    }),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(32.dp),
                )
                covers == true -> LazyVerticalGrid(
                    GridCells.Adaptive(104.dp), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(shown, key = { it.workId }) { e ->
                        ShelfCover(
                            modifier = Modifier.animateItem(
                                fadeInSpec = Motion.enter(Motion.Standard),
                                placementSpec = Motion.enter(Motion.Standard),
                                fadeOutSpec = Motion.exit(Motion.Fast),
                            ),
                            e = e,
                            cloths = cloths,
                            selecting = selecting,
                            isSelected = e.workId in selected,
                            busy = busy[e.workId] == true,
                            onClick = { onClick(e) },
                            onLongClick = { selected = selected + e.workId },
                            onUpdate = { redownload(e) },
                        )
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.workId }) { e ->
                        ShelfRow(
                            modifier = Modifier.animateItem(
                                fadeInSpec = Motion.enter(Motion.Standard),
                                placementSpec = Motion.enter(Motion.Standard),
                                fadeOutSpec = Motion.exit(Motion.Fast),
                            ),
                            e = e,
                            cloths = cloths,
                            selecting = selecting,
                            isSelected = e.workId in selected,
                            busy = busy[e.workId] == true,
                            onClick = { onClick(e) },
                            onLongClick = { selected = selected + e.workId },
                            onUpdate = { redownload(e) },
                            onDetails = { onOpenWork(e.workId) },
                        )
                    }
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.shelf_remove_title, selected.size)) },
            text = { Text(stringResource(R.string.shelf_remove_desc)) },
            confirmButton = {
                TextButton(onClick = { library.removeAll(selected); selected = emptySet(); confirmRemove = false }) {
                    Text(stringResource(R.string.remove))
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Cover, title and progress. The work page is reached by selecting a single work. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfCover(
    modifier: Modifier = Modifier,
    e: LibraryEntry,
    cloths: Map<String, Cloth>,
    selecting: Boolean,
    isSelected: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUpdate: () -> Unit,
) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box {
            BookCover(e, cloths, Modifier.fillMaxWidth())
            if (selecting) {
                if (isSelected) Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.padding(6.dp)) {
                    SelectionIcon(isSelected)
                }
            }
        }
        Text(e.title, style = MaterialTheme.typography.titleMedium, fontSize = MaterialTheme.typography.bodyMedium.fontSize,
            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp))
        Text(if (e.lastReadAt > 0) progressLabel(e) else e.authors.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (busy) CircularProgressIndicator(Modifier.padding(top = 8.dp).size(22.dp), strokeWidth = 2.dp)
        else if (e.hasUpdate && !selecting) TextButton(onClick = onUpdate, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.shelf_update))
        }
    }
}

@Composable
private fun SelectionIcon(isSelected: Boolean, modifier: Modifier = Modifier) = Icon(
    if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null,
    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
    modifier = modifier.size(22.dp),
)

/** Small cover, then title, fandom, and author · chapters · progress. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfRow(
    modifier: Modifier = Modifier,
    e: LibraryEntry,
    cloths: Map<String, Cloth>,
    selecting: Boolean,
    isSelected: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUpdate: () -> Unit,
    onDetails: () -> Unit,
) {
    val bg by animateColorAsState(
        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent,
        Motion.enter(Motion.Fast), label = "selection",
    )
    Row(
        modifier.fillMaxWidth().background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            SelectionIcon(isSelected, Modifier.padding(end = 14.dp))
        }
        BookCover(e, cloths, Modifier.width(52.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            e.fandoms.firstOrNull()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val chapters = stringResource(R.string.stat_chapters, e.savedChapters.ifEmpty { e.chapterCount.toString() })
            Text(
                e.authors.joinToString(", ") + " · " + chapters + (if (e.lastReadAt > 0) " · " + progressLabel(e) else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (e.hasUpdate) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.shelf_new_chapters, e.remoteChapters), style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
        }
        if (!selecting) {
            when {
                busy -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                e.hasUpdate -> TextButton(onClick = onUpdate) { Text(stringResource(R.string.shelf_update)) }
                else -> TextButton(onClick = onDetails) { Text(stringResource(R.string.home_details)) }
            }
        }
    }
}
