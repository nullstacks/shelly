package com.shelly.app.ui.hosts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.Host
import com.shelly.app.data.ShellRepository
import kotlinx.coroutines.flow.*

class HostsViewModel(private val repo: ShellRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val grouped: StateFlow<Map<String, List<Host>>> = combine(repo.hosts, query) { hosts, q ->
        hosts.filter { h ->
            q.isBlank() || h.label.contains(q, true) || h.address.contains(q, true) || h.tags.any { it.contains(q, true) }
        }.groupBy { it.group }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setQuery(q: String) { query.value = q }
    fun delete(id: String) = repo.deleteHost(id)
    fun setFavorite(id: String, favorite: Boolean) = repo.setFavorite(id, favorite)
    fun duplicate(id: String): String = repo.duplicateHost(id)
}
