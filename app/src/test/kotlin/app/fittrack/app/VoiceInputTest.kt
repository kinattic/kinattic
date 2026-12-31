package app.fittrack.app

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionSupport
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fittrack.planner.ProviderId
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.tr
import app.fittrack.ui.LocalOnlineVoice
import app.fittrack.ui.OnlineVoice
import app.fittrack.ui.VoiceInputButton
import app.fittrack.ui.VoiceInputStatus
import app.fittrack.ui.rememberVoiceInput
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.io.File

/** The microphone of the AI boxes: Android's own recognizer by default, the online service only when switched on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceInputTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private var text by mutableStateOf("")
    private var enabled by mutableStateOf(true)

    private class FakeOnline(on: Boolean, val reply: OnlineVoice.Result) : OnlineVoice {
        override val on = MutableStateFlow(on)
        override val service = "OpenRouter"
        var type: String? = null
        override suspend fun write(audio: ByteArray, mimeType: String, seconds: Double) = reply.also { type = mimeType }
    }

    private fun show(online: OnlineVoice? = null, onDevice: Boolean = true, permission: Boolean = true) {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(onDevice)
        if (permission) shadowOf(compose.activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        else shadowOf(compose.activity.application).denyPermissions(Manifest.permission.RECORD_AUDIO)
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalOnlineVoice provides online) {
                    Column {
                        val voice = rememberVoiceInput(text, { text = it }, enabled)
                        VoiceInputButton(voice)
                        VoiceInputStatus(voice)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private val recognizer get() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    private fun ui(block: () -> Unit) { compose.runOnUiThread(block); compose.waitForIdle() }
    private fun tapStart() = compose.onNodeWithContentDescription(tr("Speak instead of typing")).performClick().also { compose.waitForIdle() }
    private fun tapStop() = compose.onNodeWithContentDescription(tr("Stop voice input")).performClick().also { compose.waitForIdle() }
    private fun shown(s: String) = compose.onNodeWithText(s, substring = true).assertIsDisplayed()
    private fun heard(vararg s: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(*s)) }

    private fun languages(installed: List<String> = emptyList(), supported: List<String> = emptyList()) = ui {
        recognizer.triggerSupportResult(
            RecognitionSupport.Builder().setInstalledOnDeviceLanguages(installed).setSupportedOnDeviceLanguages(supported).build(),
        )
    }

    private fun startListening() {
        tapStart()
        languages(installed = listOf("de-DE", "en-US"))
        ui { recognizer.triggerOnReadyForSpeech(Bundle()) }
    }

    @Test fun sentencesGoAfterTheTypedText() {
        text = "Vegetarian."
        show()
        startListening()
        assertEquals("en-US", recognizer.lastRecognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        ui { recognizer.triggerOnPartialResults(heard("Three runs")) }
        shown("Three runs")
        assertEquals("Vegetarian.", text)
        // Two results before the screen redraws must both survive.
        ui { recognizer.triggerOnResults(heard("Three runs a week.")); recognizer.triggerOnResults(heard("And one ride.")) }
        assertEquals("Vegetarian. Three runs a week. And one ride.", text)
        // Then silence.
        ui { recognizer.triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) }
        compose.onNodeWithContentDescription(tr("Speak instead of typing")).assertIsDisplayed()
    }

    @Test fun stoppingKeepsTheLastWords() {
        show()
        startListening()
        ui { recognizer.triggerOnPartialResults(heard("leg day")) }
        tapStop()
        ui { recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH) }
        assertEquals("leg day", text)
    }

    @Test fun sendingTheRequestEndsTheDictation() {
        show()
        startListening()
        val r = recognizer
        ui { enabled = false }
        assertTrue(r.isDestroyed)
        compose.onNodeWithContentDescription(tr("Speak instead of typing")).assertIsDisplayed()
    }

    @Test fun silenceSaysSo() {
        show()
        startListening()
        ui { recognizer.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH) }
        shown(tr("Nothing was heard. Tap the microphone and try again."))
    }

    @Test fun aMissingLanguageIsOfferedForDownload() {
        show()
        tapStart()
        languages(installed = listOf("de-DE"), supported = listOf("en-US"))
        compose.onNodeWithText(tr("Download")).performClick()
        shown(tr("Downloading the speech language…"))
    }

    @Test fun anUnknownLanguageIsExplained() {
        show()
        tapStart()
        languages(installed = listOf("de-DE"))
        shown("does not know English")
    }

    /** Never a quiet switch to a recognizer that may send the voice away. */
    @Test fun noOfflineRecognizerIsExplained() {
        show(online = FakeOnline(false, OnlineVoice.Result.Text("x")), onDevice = false)
        tapStart()
        shown("no offline speech recognition")
        assertEquals("", text)
    }

    @Test fun permissionIsAskedForAndARefusalExplained() {
        show(permission = false)
        tapStart()
        val asked = shadowOf(compose.activity).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), asked.requestedPermissions.toList())
        ui { compose.activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(android.content.pm.PackageManager.PERMISSION_DENIED)) }
        compose.onNodeWithText(tr("Open settings")).performClick()
        val opened = generateSequence { shadowOf(compose.activity).nextStartedActivity }.map(Intent::getAction).toList()
        assertTrue("$opened", android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS in opened)
    }

    @Test fun onlineRecordingIsWrittenOutAndDeleted() {
        val online = FakeOnline(true, OnlineVoice.Result.Text("4 x 8 min at 95%"))
        show(online)
        tapStart()
        shown(tr("Recording for {0}. Tap the microphone when you are done.", "OpenRouter"))
        val file = File(compose.activity.cacheDir, "voice-note.m4a").apply { writeBytes(byteArrayOf(1)) }
        tapStop()
        compose.waitUntil(5_000) { text.isNotEmpty() }
        assertEquals("4 x 8 min at 95%", text)
        assertEquals("audio/m4a", online.type)
        assertFalse(file.exists())
    }

    @Test fun onlineFailureIsShown() {
        show(FakeOnline(true, OnlineVoice.Result.Failed("Daily limit reached")))
        tapStart()
        File(compose.activity.cacheDir, "voice-note.m4a").writeBytes(byteArrayOf(1))
        tapStop()
        compose.waitUntil(5_000) { runCatching { shown("Daily limit reached") }.isSuccess }
    }

    /** Off until switched on, only with a provider that takes recordings, and off again with its key. */
    @Test fun recordingsGoOnlyToTheProviderTheySwitchedOn() {
        val planner = (compose.activity.application as FitTrackApp).planner
        val on = { planner.onlineVoice.on.value }
        ui { planner.setProvider(ProviderId.OPENROUTER); planner.setVoiceOnline(true) }
        assertFalse("without a key", planner.settings.value.voiceOnline)
        // The state behind the switch; Robolectric has no Android Keystore to hold a real key.
        val file = compose.activity.getSharedPreferences("plugin." + PlannerController.ID, 0)
        assertFalse(file.getBoolean("voice_online", true))
        assertFalse(on())
    }
}
