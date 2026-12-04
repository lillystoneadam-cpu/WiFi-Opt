package com.westhockey.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Every team in every division, built by reading each division's table, for "find my team". */
object TeamIndex {
    data class Entry(val team: String, val url: String?, val division: Division, val position: Int)
    data class State(val entries: List<Entry> = emptyList(), val loaded: Int = 0, val total: Int = 0, val running: Boolean = false) {
        val done get() = total > 0 && loaded >= total && !running
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    suspend fun build(repo: Repository, divisions: List<Division>) = coroutineScope {
        if (_state.value.running) return@coroutineScope
        _state.value = State(total = divisions.size, running = true)
        val gate = Semaphore(4)
        val found = java.util.Collections.synchronizedList(mutableListOf<Entry>())
        divisions.map { d ->
            async {
                gate.withPermit {
                    val rows = runCatching { repo.table(d).data }.getOrNull().orEmpty()
                        .ifEmpty { runCatching { Parsers.tableFromResults(repo.fixtures(d, allowRender = false).data) }.getOrNull().orEmpty() }
                    found += rows.map { Entry(it.team, it.teamUrl, d, it.position) }
                    _state.value = _state.value.copy(entries = found.toList(), loaded = _state.value.loaded + 1)
                }
            }
        }.awaitAll()
        _state.value = _state.value.copy(entries = found.sortedBy { it.team }, running = false)
    }

    fun search(query: String): List<Entry> {
        val q = Names.key(query)
        if (q.length < 2) return emptyList()
        return _state.value.entries.filter { Names.key(it.team).contains(q) }
            .sortedWith(compareBy({ !Names.key(it.team).startsWith(q) }, { it.team }))
    }
}
