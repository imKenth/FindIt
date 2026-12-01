package com.findit.app.presentation.report

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.findit.app.data.repository.ItemRepository
import com.findit.app.domain.matching.ItemMatch
import com.findit.app.domain.matching.ItemMatcher
import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemCategory
import com.findit.app.domain.model.ItemDates
import com.findit.app.domain.model.ItemStatus
import com.findit.app.domain.model.ItemType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class ReportViewModel(private val repository: ItemRepository) : ViewModel() {

    private val _reportState = MutableStateFlow<ReportState>(ReportState.Idle)
    val reportState = _reportState.asStateFlow()

    private val matchQuery = MutableStateFlow(MatchQuery())
    private val candidateState = MutableStateFlow<CandidateState>(CandidateState.NotLoaded)
    private var candidateJob: Job? = null
    private var loadedCandidateType: ItemType? = null

    /**
     * Matching is debounced and calculated on [Dispatchers.Default]. Candidate
     * reports are fetched once per report type, so typing does not create more
     * Firestore reads.
     */
    @OptIn(FlowPreview::class)
    val matchState: StateFlow<MatchUiState> = combine(
        candidateState,
        matchQuery.debounce(MATCH_DEBOUNCE_MS)
    ) { candidates, query ->
        candidates to query
    }
        .map { (candidates, query) -> buildMatchState(candidates, query) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MatchUiState.Idle
        )

    fun updateMatchQuery(
        name: String,
        category: String,
        location: String,
        date: String,
        description: String,
        type: ItemType,
        dateMillis: Long? = null,
        excludeReportedById: String? = null
    ) {
        val query = MatchQuery(
            name = name,
            category = ItemCategory.entries.firstOrNull {
                it.name.equals(category.replace(" ", "_"), ignoreCase = true)
            } ?: ItemCategory.OTHER,
            location = location,
            date = date,
            dateMillis = dateMillis ?: ItemDates.parseToEpochMillis(date),
            description = description,
            type = type,
            excludeReportedById = excludeReportedById
        )
        matchQuery.value = query

        // Do not spend a Firestore read until the user has entered enough text
        // for matching to be useful.
        if (query.hasMeaningfulInput()) {
            ensureCandidatesLoaded(type)
        }
    }

    fun retryMatches() {
        loadedCandidateType = null
        candidateState.value = CandidateState.NotLoaded
        if (matchQuery.value.hasMeaningfulInput()) {
            ensureCandidatesLoaded(matchQuery.value.type)
        }
    }

    fun reportItem(
        name: String,
        category: String,
        location: String,
        date: String,
        time: String?,
        description: String,
        type: ItemType,
        reportedBy: String,
        reportedById: String,
        imageUri: Uri? = null,
        dateMillis: Long? = null
    ) {
        viewModelScope.launch {
            _reportState.value = ReportState.Loading
            try {
                val itemId = UUID.randomUUID().toString()
                val imageUrl = imageUri?.let { repository.uploadItemImage(itemId, it) }.orEmpty()
                val effectiveDateMillis = dateMillis ?: ItemDates.parseToEpochMillis(date)
                val effectiveDate = ItemDates.formatDate(effectiveDateMillis) ?: date
                val item = Item(
                    id = itemId,
                    name = name,
                    category = try {
                        ItemCategory.valueOf(category.uppercase().replace(" ", "_"))
                    } catch (_: Exception) {
                        ItemCategory.OTHER
                    },
                    status = if (type == ItemType.LOST) ItemStatus.LOST else ItemStatus.FOUND,
                    location = location,
                    date = effectiveDate,
                    dateMillis = effectiveDateMillis,
                    time = time,
                    description = description,
                    imageUrl = imageUrl,
                    reportedBy = reportedBy,
                    reportedById = reportedById,
                    type = type
                )
                repository.reportItem(item)
                _reportState.value = ReportState.Success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _reportState.value = ReportState.Error(e.message ?: "Failed to submit report")
            }
        }
    }

    fun resetState() {
        _reportState.value = ReportState.Idle
    }

    private fun buildMatchState(candidates: CandidateState, query: MatchQuery): MatchUiState {
        if (!query.hasMeaningfulInput()) return MatchUiState.Idle

        return when (candidates) {
            CandidateState.NotLoaded, CandidateState.Loading -> MatchUiState.Loading
            is CandidateState.Error -> MatchUiState.Error(candidates.message)
            is CandidateState.Loaded -> {
                val matches = ItemMatcher.findMatches(
                    name = query.name,
                    category = query.category,
                    location = query.location,
                    date = query.date,
                    dateMillis = query.dateMillis,
                    description = query.description,
                    type = query.type,
                    candidates = candidates.items,
                    excludeReportedById = query.excludeReportedById,
                    limit = MAX_MATCHES
                )
                if (matches.isEmpty()) MatchUiState.Empty else MatchUiState.Results(matches)
            }
        }
    }

    private fun ensureCandidatesLoaded(type: ItemType) {
        val targetType = if (type == ItemType.LOST) ItemType.FOUND else ItemType.LOST
        // A failed load stays failed until the user taps Retry, so typing does
        // not trigger repeated Firestore reads while offline.
        if (loadedCandidateType == targetType) return

        loadedCandidateType = targetType
        candidateJob?.cancel()
        candidateJob = viewModelScope.launch {
            candidateState.value = CandidateState.Loading
            try {
                val items = repository.getMatchCandidates(targetType, MAX_CANDIDATES)
                candidateState.value = CandidateState.Loaded(items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                candidateState.value = CandidateState.Error(
                    e.message ?: "Could not load possible matches."
                )
            }
        }
    }

    private data class MatchQuery(
        val name: String = "",
        val category: ItemCategory = ItemCategory.OTHER,
        val location: String = "",
        val date: String = "",
        val dateMillis: Long? = null,
        val description: String = "",
        val type: ItemType = ItemType.LOST,
        val excludeReportedById: String? = null
    ) {
        fun hasMeaningfulInput(): Boolean =
            name.trim().length >= 2 || description.trim().length >= 3
    }

    private sealed class CandidateState {
        object NotLoaded : CandidateState()
        object Loading : CandidateState()
        data class Loaded(val items: List<Item>) : CandidateState()
        data class Error(val message: String) : CandidateState()
    }

    private companion object {
        const val MATCH_DEBOUNCE_MS = 300L
        const val MAX_CANDIDATES = 200L
        const val MAX_MATCHES = 10
    }
}

sealed class ReportState {
    object Idle : ReportState()
    object Loading : ReportState()
    object Success : ReportState()
    data class Error(val message: String) : ReportState()
}

sealed class MatchUiState {
    object Idle : MatchUiState()
    object Loading : MatchUiState()
    object Empty : MatchUiState()
    data class Results(val matches: List<ItemMatch>) : MatchUiState()
    data class Error(val message: String) : MatchUiState()
}
