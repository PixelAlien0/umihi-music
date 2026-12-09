package ca.ilianokokoro.umihi.music.ui.screens.search


import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.data.datasources.local.SearchHistoryDao
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import ca.ilianokokoro.umihi.music.data.repositories.DownloadRepository
import ca.ilianokokoro.umihi.music.data.repositories.SongRepository
import ca.ilianokokoro.umihi.music.models.SearchHistoryEntry
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.enums.SearchFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class SearchViewModel(
    application: Application,
    private val datastoreRepository: DatastoreRepository,
    val songRepository: SongRepository,
    private val downloadRepository: DownloadRepository,
    private val searchHistoryDao: SearchHistoryDao,
) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(SearchState())
    val uiState = _uiState.asStateFlow()

    private var autocompleteJob: Job? = null
    private var searchJob: Job? = null

    init {
        observeLoginState()
        observeSearchHistory()
    }

    private fun observeSearchHistory() {
        viewModelScope.launch {
            searchHistoryDao.observeRecent().collect { entries ->
                _uiState.update { state ->
                    state.copy(searchHistory = entries.map { it.query })
                }
            }
        }
    }

    private fun observeLoginState() {
        viewModelScope.launch {
            datastoreRepository.cookies.collect { cookies ->
                _uiState.update { it.copy(isLoggedIn = cookies.isNotEmpty()) }
            }
        }
    }


    fun selectFilter(filter: SearchFilter) {
        if (_uiState.value.selectedFilter == filter) return
        _uiState.update { it.copy(selectedFilter = filter) }
        if (_uiState.value.search.isNotBlank()) {
            search()
        }
    }

    fun deleteHistoryItem(query: String) {
        viewModelScope.launch {
            searchHistoryDao.delete(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            searchHistoryDao.clearAll()
        }
    }

    fun search() {
        searchJob?.cancel()
        val query = _uiState.value.search.trim()
        val filter = _uiState.value.selectedFilter
        if (query.isBlank()) {
            _uiState.update { state ->
                state.copy(
                    screenState = ScreenState.Success()
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            runCatching {
                searchHistoryDao.upsert(
                    SearchHistoryEntry(
                        query = query,
                        searchedAt = System.currentTimeMillis(),
                    )
                )
            }

            if (filter.returnsPlaylists) {
                songRepository.searchPlaylists(query, filter).collect { apiResult ->
                    _uiState.update { state ->
                        state.copy(
                            screenState = when (apiResult) {
                                ApiResult.Loading -> ScreenState.Loading
                                is ApiResult.Error -> ScreenState.Error(apiResult.exception)
                                is ApiResult.Success -> ScreenState.Success(
                                    playlistResults = apiResult.data
                                )
                            }
                        )
                    }
                }
            } else {
                songRepository.search(query, filter).collect { apiResult ->
                    _uiState.update { state ->
                        state.copy(
                            screenState = when (apiResult) {
                                ApiResult.Loading -> ScreenState.Loading
                                is ApiResult.Error -> ScreenState.Error(apiResult.exception)
                                is ApiResult.Success -> ScreenState.Success(
                                    results = apiResult.data
                                )
                            }
                        )
                    }
                }
            }
        }
    }


    fun downloadSong(song: Song) {
        viewModelScope.launch {
            val settings = datastoreRepository.getSettings()
            downloadRepository.downloadSong(song, settings.downloadOnMetered)
        }
    }
    fun deleteSongDownload(song: Song) {
        if (!song.downloaded) {
            return
        }
        viewModelScope.launch {
            downloadRepository.deleteSong(song)
        }
    }


    fun onSearchFieldChange(newValue: String) {
        _uiState.update {
            it.copy(search = newValue)
        }

        autocompleteJob?.cancel()
        if (newValue.isBlank()) {
            _uiState.update {
                it.copy(suggestions = emptyList())
            }
            return
        }

        autocompleteJob = viewModelScope.launch {
            delay(250.milliseconds)
            songRepository.searchAutocomplete(newValue).collect { apiResult ->
                _uiState.update { state ->
                    state.copy(
                        suggestions = when (apiResult) {
                            is ApiResult.Success -> apiResult.data
                            is ApiResult.Error -> emptyList()
                            ApiResult.Loading -> state.suggestions
                        }
                    )
                }
            }
        }
    }


    companion object {
        fun Factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = application.appContainer
                SearchViewModel(
                    application = application,
                    datastoreRepository = container.datastoreRepository,
                    songRepository = container.songRepository,
                    downloadRepository = container.downloadRepository,
                    searchHistoryDao = container.database.searchHistoryDao(),
                )
            }
        }
    }
}