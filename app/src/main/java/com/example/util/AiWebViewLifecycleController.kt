package com.example.util

/**
 * Abstraction over Android WebView lifecycle/visibility hooks so tab-switching
 * pause/resume behavior can be unit-tested on JVM without inflating Android Views.
 */
interface AiWebViewTarget {
    fun setVisible(visible: Boolean)
    fun onResume()
    fun onPause()
    fun resumeTimers()
    fun pauseTimers()
    fun flushCookies()
    fun saveCurrentUrl()
}

/**
 * Coordinates WebView visibility, JS timers, and cookie persistence across
 * Referee tab switches ("اللعبة" vs "الأسئلة") and host lifecycle events.
 */
class AiWebViewLifecycleController(
    private val target: AiWebViewTarget
) {
    var isTabVisible: Boolean = false
        private set

    var isResumed: Boolean = false
        private set

    fun onTabVisibilityChanged(visible: Boolean) {
        isTabVisible = visible
        target.setVisible(visible)
        if (visible) {
            isResumed = true
            target.onResume()
            target.resumeTimers()
        } else {
            target.saveCurrentUrl()
            target.flushCookies()
            pauseIfActive()
        }
    }

    fun onHostResume() {
        if (isTabVisible) {
            isResumed = true
            target.setVisible(true)
            target.onResume()
            target.resumeTimers()
        }
    }

    fun onHostPauseOrStop() {
        target.saveCurrentUrl()
        target.flushCookies()
        pauseIfActive()
    }

    private fun pauseIfActive() {
        isResumed = false
        target.onPause()
        target.pauseTimers()
    }
}
