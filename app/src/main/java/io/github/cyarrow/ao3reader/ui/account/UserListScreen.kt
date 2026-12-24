package io.github.cyarrow.ao3reader.ui.account

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cyarrow.ao3reader.AppContainer
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.account.AccountManager.ListKind
import io.github.cyarrow.ao3reader.ui.common.PagedWorkList
import io.github.cyarrow.ao3reader.ui.common.PagedWorks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class UserListViewModel(private val container: AppContainer, private val kind: ListKind) : ViewModel() {
    private val _state = MutableStateFlow(PagedWorks(loading = true))
    val state = _state.asStateFlow()

    init { load(1) }

    fun loadMore() {
        val s = _state.value
        if (s.loading || !s.hasNext) return
        load(s.page + 1)
    }

    fun retry() = load(_state.value.page + 1)

    private fun load(page: Int) {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val result = container.account.list(kind, page)
                result.works.forEach { container.summaries[it.id] = it }
                _state.update { it.plus(result.works, page, result.hasNext) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserListScreen(container: AppContainer, kind: ListKind, onBack: () -> Unit, onOpenWork: (Long) -> Unit) {
    val vm: UserListViewModel = viewModel(key = "list-$kind") { UserListViewModel(container, kind) }
    val state by vm.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(kind.titleRes())) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        PagedWorkList(
            state, onLoadMore = vm::loadMore, onRetry = vm::retry, onOpenWork = onOpenWork,
            emptyText = stringResource(R.string.list_empty), modifier = Modifier.padding(padding),
        )
    }
}

fun ListKind.titleRes() = when (this) {
    ListKind.History -> R.string.account_history
    ListKind.MarkedForLater -> R.string.account_marked_for_later
    ListKind.Bookmarks -> R.string.account_bookmarks
}
