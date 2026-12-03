package com.utube.feature.settings.signin

import com.utube.core.extractor.ExtractorException
import com.utube.core.testing.FakeAccountRepository
import com.utube.core.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class YouTubeSignInViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val accounts = FakeAccountRepository()
    private val viewModel = YouTubeSignInViewModel(accounts)

    @Test
    fun pagesBeforeSignIn_areIgnored() {
        viewModel.onCookies(null)
        viewModel.onCookies("PREF=f6=40; YSC=abc")

        assertEquals(SignInState.Browsing, viewModel.state.value)
        assertTrue(accounts.signedInCookies.isEmpty())
    }

    @Test
    fun signedInCookies_areSavedOnce() {
        viewModel.onCookies("SID=1; SAPISID=2")
        viewModel.onCookies("SID=1; SAPISID=3")

        assertEquals(SignInState.Done, viewModel.state.value)
        assertEquals(listOf("SID=1; SAPISID=2"), accounts.signedInCookies)
    }

    @Test
    fun failure_canBeRetried() {
        accounts.signInResult = ExtractorException.Network("offline")

        viewModel.onCookies("SAPISID=2")
        assertTrue((viewModel.state.value as SignInState.Failed).error is ExtractorException.Network)

        viewModel.retry()
        assertEquals(SignInState.Browsing, viewModel.state.value)
    }
}
