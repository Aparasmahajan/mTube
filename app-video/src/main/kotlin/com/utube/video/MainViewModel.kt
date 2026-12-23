package com.utube.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.model.UserPreferences
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.YouTubeIds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/** Something to open from outside: a link tapped or shared to the app. */
sealed interface LinkTarget {
    data class Video(val id: String) : LinkTarget
    data class Short(val id: String) : LinkTarget
    data class Channel(val id: String) : LinkTarget
    data class Playlist(val id: String) : LinkTarget

    companion object {
        /** The YouTube link in [text], which may have other words around it, as shared text does. */
        fun parse(text: String?): LinkTarget? = text.orEmpty().split(WHITESPACE).filter { "://" in it }.firstNotNullOfOrNull { url ->
            val video = YouTubeIds.extractVideoId(url)
            when {
                video != null -> if ("/shorts/" in url) Short(video) else Video(video)
                else -> YouTubeIds.extractChannelId(url)?.let(::Channel) ?: YouTubeIds.extractPlaylistId(url)?.let(::Playlist)
            }
        }

        private val WHITESPACE = Regex("\\s+")
    }
}

@HiltViewModel
class MainViewModel @Inject constructor(
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {
    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    private val _link = MutableStateFlow<LinkTarget?>(null)

    /** Waiting to be opened, until [onLinkOpened]. */
    val link: StateFlow<LinkTarget?> = _link.asStateFlow()

    /** @return whether [text] has a link this app can open. */
    fun open(text: String?): Boolean {
        val target = LinkTarget.parse(text) ?: return false
        _link.value = target
        return true
    }

    fun onLinkOpened() {
        _link.value = null
    }
}
