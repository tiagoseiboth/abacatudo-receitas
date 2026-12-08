package com.abacatudo.receitas.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectivityObserverTest {

    @Test
    fun `hasUsableInternet rejects when there is no active network`() {
        assertFalse(
            ConnectivityObserver.hasUsableInternet(
                hasActiveNetwork = false,
                hasInternetCapability = true,
                isCaptivePortal = false,
            ),
        )
    }

    @Test
    fun `hasUsableInternet accepts active network with INTERNET capability even without VALIDATED`() {
        assertTrue(
            ConnectivityObserver.hasUsableInternet(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                isCaptivePortal = false,
            ),
        )
    }

    @Test
    fun `hasUsableInternet fails open when capabilities are temporarily null on an active network`() {
        assertTrue(
            ConnectivityObserver.hasUsableInternet(
                hasActiveNetwork = true,
                hasInternetCapability = null,
                isCaptivePortal = null,
            ),
        )
    }

    @Test
    fun `hasUsableInternet rejects captive portal networks`() {
        assertFalse(
            ConnectivityObserver.hasUsableInternet(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                isCaptivePortal = true,
            ),
        )
    }

    @Test
    fun `hasUsableInternet rejects local networks without INTERNET capability`() {
        assertFalse(
            ConnectivityObserver.hasUsableInternet(
                hasActiveNetwork = true,
                hasInternetCapability = false,
                isCaptivePortal = false,
            ),
        )
    }
}
