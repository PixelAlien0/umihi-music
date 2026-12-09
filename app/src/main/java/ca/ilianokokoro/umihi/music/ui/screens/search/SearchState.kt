package ca.ilianokokoro.umihi.music.ui.screens.search

import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.enums.SearchFilter


data class SearchState(
    val search: String = String(),
    val suggestions: List<String> = listOf(),
    val searchHistory: List<String> = emptyList(),
    val selectedFilter: SearchFilter = SearchFilter.SONGS,
    val screenState: ScreenState = ScreenState.Success(),
    val isLoggedIn: Boolean = false
)


sealed class ScreenState {
    data class Success(
        val results: List<Song> = listOf(),
        val playlistResults: List<PlaylistInfo> = listOf(),
    ) : ScreenState()

    data object Loading : ScreenState()
    data class Error(val exception: Exception) : ScreenState()
}