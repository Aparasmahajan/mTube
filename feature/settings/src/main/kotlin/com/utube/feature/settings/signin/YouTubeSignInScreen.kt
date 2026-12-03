package com.utube.feature.settings.signin

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utube.core.ui.component.ErrorState
import com.utube.feature.settings.R

/**
 * Google's own sign-in page in a WebView. Once it lands back on youtube.com signed in, the
 * session cookies are handed to the view model and the WebView's cookies and storage are wiped,
 * so the only copy is the encrypted one the app keeps.
 */
@Composable
internal fun YouTubeSignInScreen(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: YouTubeSignInViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(state) { if (state == SignInState.Done) currentOnDone() }

    Box(modifier.fillMaxSize()) {
        when (val current = state) {
            is SignInState.Failed -> ErrorState(current.error, onRetry = viewModel::retry)
            SignInState.Browsing -> SignInWebView(onCookies = viewModel::onCookies)
            SignInState.Saving, SignInState.Done -> Saving()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SignInWebView(onCookies: (String?) -> Unit) {
    val currentOnCookies by rememberUpdatedState(onCookies)
    AndroidView(
        factory = { context ->
            val cookies = CookieManager.getInstance()
            cookies.setAcceptCookie(true)
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // Google turns away sign-ins from embedded browsers that announce themselves as
                // WebViews ("; wv"); without the marker it shows its normal mobile sign-in.
                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                cookies.setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        val host = url?.let { Uri.parse(it).host }.orEmpty()
                        if (host == "youtube.com" || host.endsWith(".youtube.com")) {
                            currentOnCookies(cookies.getCookie(YOUTUBE_URL))
                        }
                    }
                }
                // Start from an empty cookie jar so an earlier session can't leak into this one.
                cookies.removeAllCookies { loadUrl(SIGN_IN_URL) }
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.clearHistory()
            webView.clearCache(true)
            webView.destroy()
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun Saving() {
    Surface(Modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(24.dp),
        ) {
            CircularProgressIndicator()
            Text(
                stringResource(R.string.feature_settings_signin_saving),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

private const val YOUTUBE_URL = "https://www.youtube.com"

/** Google's sign-in for YouTube, returning to youtube.com afterwards. */
private const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true" +
    "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3Dhttps%253A%252F%252Fm.youtube.com%252F"
