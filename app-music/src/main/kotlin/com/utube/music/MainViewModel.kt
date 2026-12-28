package com.utube.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.music.MusicItem
import com.utube.core.extractor.music.MusicSearchFilter
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.toTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    preferencesRepository: UserPreferencesRepository,
    private val music: MusicExtractor,
    private val controller: MusicController,
) : ViewModel() {
    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    /** "Play X" from the voice assistant: the best match and its radio. Just "play music" goes on with the queue. */
    fun playFromSearch(query: String) {
        if (query.isBlank()) {
            val state = controller.state.value
            if (state.current != null && !state.isPlaying) controller.togglePlayPause()
            return
        }
        viewModelScope.launch {
            val song = try {
                music.search(query, MusicSearchFilter.SONGS).sections.flatMap { it.items }.filterIsInstance<MusicItem.Song>().firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null // The app is open; there's nothing to play.
            }
            song?.let { controller.startRadio(it.toTrack()) }
        }
    }
}
