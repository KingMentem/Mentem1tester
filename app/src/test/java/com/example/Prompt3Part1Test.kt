package com.example

import com.example.network.HostRoomService
import com.example.util.AiWebViewLifecycleController
import com.example.util.AiWebViewTarget
import com.example.util.ltr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Prompt3Part1Test {

    private class FakeAiWebViewTarget : AiWebViewTarget {
        val events = mutableListOf<String>()
        var isShowing: Boolean = true

        override fun setVisible(visible: Boolean) {
            isShowing = visible
            events += if (visible) "visible" else "gone"
        }

        override fun onResume() {
            events += "onResume"
        }

        override fun onPause() {
            events += "onPause"
        }

        override fun resumeTimers() {
            events += "resumeTimers"
        }

        override fun pauseTimers() {
            events += "pauseTimers"
        }

        override fun flushCookies() {
            events += "flushCookies"
        }

        override fun saveCurrentUrl() {
            events += "saveUrl"
        }
    }

    private fun resolveMainSourceDir(): File {
        val candidates = listOf(
            File("src/main/java/com/example"),
            File("app/src/main/java/com/example")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate src/main/java/com/example from ${File(".").absolutePath}")
    }

    @Test
    fun `ltr helper isolates digits and ip port without reversing`() {
        assertEquals("\u206611009\u2069", ltr("11009"))
        assertEquals("\u20664829\u2069", ltr("4829"))
        assertEquals("\u2066192.168.1.42:8989\u2069", ltr("192.168.1.42:8989"))

        val sentence = "كود: ${ltr("48291")} • سري: ${ltr("0192")}"
        assertTrue(sentence.contains("\u206648291\u2069"))
        assertTrue(sentence.contains("\u20660192\u2069"))
    }

    @Test
    fun `HostRoomService notification text wraps code in ltr isolate`() {
        val text = HostRoomService.formatNotificationText(
            roomCode = "482915",
            playerCount = 5
        )
        assertTrue(text.contains("كود: \u2066482915\u2069"))
        assertTrue(text.contains("5"))
    }

    @Test
    fun `no UI or network display string splits digits with joinToString space`() {
        val srcDir = resolveMainSourceDir()
        val offenders = srcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file ->
                val text = file.readText()
                text.contains("""joinToString(" ")""")
            }
            .map { it.name }
            .toList()

        assertEquals(
            "Found joinToString(\" \") in source files: $offenders",
            emptyList<String>(),
            offenders
        )
    }

    @Test
    fun `WebView and AndroidView are not nested inside LazyColumn`() {
        val srcDir = resolveMainSourceDir()
        val refereeScreenText = File(srcDir, "ui/screens/RefereeScreen.kt").readText()
        val refereePanelsText = File(srcDir, "ui/screens/RefereePanels.kt").readText()
        val refereeLobbyText = File(srcDir, "ui/screens/RefereeLobbyComponents.kt").readText()

        assertFalse(
            "RefereeLobbyComponents must not embed an AI browser item inside LazyColumn",
            refereeLobbyText.contains("aiBrowserItem") || refereeLobbyText.contains("GoogleAiQuestionsPane")
        )
        assertFalse(
            "RefereeScreen must not embed GoogleAiQuestionsPane inside LazyColumn",
            refereeScreenText.contains("match_ai_browser_item") || refereeScreenText.contains("lobby_ai_browser_item")
        )
        assertFalse(
            "RefereePanels AndroidView factory must not call onResume directly",
            refereePanelsText.substringAfter("AndroidView(").substringBefore("onRelease").contains("onResume()")
        )
        assertFalse(
            "RefereePanels must not use LazyColumn inside GoogleAiQuestionsPane",
            refereePanelsText.substringAfter("fun GoogleAiQuestionsPane").substringBefore("fun LiveAnalyticsHudCard").contains("LazyColumn")
        )
    }

    @Test
    fun `AiWebViewLifecycleController pauses and hides on tab switch and resumes when active`() {
        val target = FakeAiWebViewTarget()
        val controller = AiWebViewLifecycleController(target)

        // Switch to Questions tab
        controller.onTabVisibilityChanged(true)
        assertTrue(controller.isTabVisible)
        assertTrue(controller.isResumed)
        assertTrue(target.isShowing)
        assertEquals(listOf("visible", "onResume", "resumeTimers"), target.events)

        target.events.clear()

        // Switch back to Game tab
        controller.onTabVisibilityChanged(false)
        assertFalse(controller.isTabVisible)
        assertFalse(controller.isResumed)
        assertFalse(target.isShowing)
        assertEquals(
            listOf("gone", "saveUrl", "flushCookies", "onPause", "pauseTimers"),
            target.events
        )

        target.events.clear()

        // Host ON_RESUME while on Game tab must NOT resume WebView
        controller.onHostResume()
        assertFalse(controller.isResumed)
        assertTrue(target.events.isEmpty())

        // Switch back to Questions tab, then host ON_PAUSE and ON_RESUME
        controller.onTabVisibilityChanged(true)
        target.events.clear()

        controller.onHostPauseOrStop()
        assertFalse(controller.isResumed)
        assertEquals(listOf("saveUrl", "flushCookies", "onPause", "pauseTimers"), target.events)

        target.events.clear()
        controller.onHostResume()
        assertTrue(controller.isResumed)
        assertEquals(listOf("visible", "onResume", "resumeTimers"), target.events)
    }
}
