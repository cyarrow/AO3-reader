package io.github.cyarrow.ao3reader.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.ao3.WorkSummary

/** Works loaded page by page from AO3 (search results, history, bookmarks). */
data class PagedWorks(
    val works: List<WorkSummary> = emptyList(),
    val page: Int = 0,
    val hasNext: Boolean = false,
    val loading: Boolean = false,
    val error: Throwable? = null,
) {
    /** AO3's lists shift while paging, so the same work can come back on the next page: keep it once. */
    fun plus(more: List<WorkSummary>, page: Int, hasNext: Boolean) =
        PagedWorks((works + more).distinctBy { it.id }, page, hasNext)
}

/** Infinite list of works with loading, error/retry, empty and end states. */
@Composable
fun PagedWorkList(
    state: PagedWorks,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenWork: (Long) -> Unit,
    emptyText: String,
    modifier: Modifier = Modifier,
    endText: String? = null,
    listState: LazyListState = rememberLazyListState(),
    header: LazyListScope.() -> Unit = {},
) {
    val nearEnd by remember(listState) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.page) {
        if (nearEnd && state.error == null && state.works.isNotEmpty()) onLoadMore()
    }
    LazyColumn(state = listState, modifier = modifier.fillMaxSize()) {
        header()
        items(state.works, key = { it.id }) { work ->
            WorkCard(work) { onOpenWork(work.id) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        item {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                when {
                    state.loading -> CircularProgressIndicator()
                    state.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(errorMessage(state.error), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                    }
                    state.works.isEmpty() -> Text(emptyText, textAlign = TextAlign.Center)
                    !state.hasNext && endText != null -> Text(endText, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}
