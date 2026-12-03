package com.utube.feature.settings.signin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.utube.core.data.repository.AccountRepository
import com.utube.core.extractor.account.YouTubeCredentials
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SignInState {
    /** The Google sign-in page is showing. */
    data object Browsing : SignInState
    data object Saving : SignInState
    data object Done : SignInState
    data class Failed(val error: Throwable) : SignInState
}

@HiltViewModel
class YouTubeSignInViewModel @Inject constructor(
    private val accounts: AccountRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<SignInState>(SignInState.Browsing)
    val state: StateFlow<SignInState> = _state.asStateFlow()

    /**
     * Called with the `youtube.com` cookies after each page load; the first set that holds a
     * sign-in is saved. Pages before the sign-in completes are ignored.
     */
    fun onCookies(cookies: String?) {
        if (cookies == null || _state.value != SignInState.Browsing) return
        if (!YouTubeCredentials(cookies).isSignedIn) return
        _state.value = SignInState.Saving
        viewModelScope.launch {
            _state.value = try {
                accounts.signIn(cookies)
                SignInState.Done
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SignInState.Failed(e)
            }
        }
    }

    fun retry() {
        _state.value = SignInState.Browsing
    }
}
