package com.example.tradeabledemo

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tradeable.sdk.android.wrapper.FlutterBridge
import com.tradeable.sdk.ui.TradeableFlutterActivity
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// On-device video playback test, driven through the wrapper like a consumer.
// Launches the Flutter module in TEST-ONLY `videoTest` mode with the sample
// VideoEduCorner model JSON, then polls logcat for the TLW_VIDEO_PLAYING
// marker the player emits on first reaching `playing` state.
//
// Run (emulator or USB device):
//   ./gradlew :app:connectedDebugAndroidTest
//
// Requires the wrapper AAR to include the `videoTest` mode (module main.dart).
// Pass = position advances (real playback). Fail = player stuck before
// playing; pull `adb logcat | grep -i "chromium\|youtube"` for the cause.
@RunWith(AndroidJUnit4::class)
class VideoPlaybackTest {

    companion object {
        const val MODEL_JSON = "{\"video_id\": \"aammbFGGk68\"}"
        const val PLAYING_MARKER = "TLW_VIDEO_PLAYING"
        const val TIMEOUT_MS = 90_000L
        const val POLL_MS = 2_000L
        const val videoURl = "https://www.youtube.com/watch?v=PMRDjhtW7j4"
    }

    // The fullscreen activity gates on TFS init (else "SDK initialization
    // timeout"). Go through MainActivity like the real flow so TFS is
    // initialized exactly as in production before opening the video.
    @Before
    fun initializeTfsViaMainActivity() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val appContext =
                ApplicationProvider.getApplicationContext<android.content.Context>()
            val bridge = FlutterBridge.getInstance(appContext)
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            var ready = false
            while (System.currentTimeMillis() < deadline && !ready) {
                // Sleep between polls: busy-spinning starves the Flutter
                // engine + WebView init on the emulator and causes cold-start
                // (first-run) timeouts.
                Thread.sleep(POLL_MS)
                ready = bridge.isTFSInitialized(
                    FlutterBridge.ViewScope.FULLSCREEN
                )
            }
            assertTrue(
                "TFS never initialized (would show 'SDK initialization timeout'). " +
                    "Dev credentials in MainActivity may be expired.",
                ready
            )
        }
    }

    private fun logcatHas(marker: String): Boolean {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d"))
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            out.contains(marker)
        } catch (e: Exception) {
            false
        }
    }

    @Test
    fun videoReachesPlayingState() {
        // Clear stale logs so we only see this run.
        try {
            Runtime.getRuntime().exec(arrayOf("logcat", "-c")).waitFor()
        } catch (e: Exception) {
            // Non-fatal; polling still works.
        }

        val intent = Intent(
            ApplicationProvider.getApplicationContext(),
            TradeableFlutterActivity::class.java
        ).apply {
            putExtra("mode", "videoTest")
            putExtra("text", MODEL_JSON)
        }

        ActivityScenario.launch<TradeableFlutterActivity>(intent).use {
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            var seen = false
            while (System.currentTimeMillis() < deadline && !seen) {
                Thread.sleep(POLL_MS)
                seen = logcatHas(PLAYING_MARKER)
            }
            assertTrue(
                "Video never reached playing state within ${TIMEOUT_MS / 1000}s. " +
                    "Check logcat (chromium/youtube) — likely WebView or network issue on this device.",
                seen
            )
        }
    }
}
