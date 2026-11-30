package com.example

import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.example.core.accessibility.AccessibilitySafetyFilter
import com.example.core.device.DeviceActionVerifier
import com.example.core.device.PackageVisibilityManager
import com.example.core.device.PendingSocialAction
import com.example.core.device.SocialIntegrationManager
import com.example.core.device.SocialPlatform
import com.example.core.voice.CloudTextToSpeechEngine
import com.example.core.voice.GeminiLiveVoiceEngine
import com.example.core.voice.LiveConnectionManager
import com.example.core.voice.SpeechTextSanitizer
import com.example.domain.model.VoiceGender
import com.example.domain.model.VoicePreferences
import com.example.multimodal.video.Media3VideoEditorService
import com.example.multimodal.video.VideoIntelligenceEngine
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MousomiUpgradeFeaturesTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)

  @Test
  fun `LiveConnectionManager builds valid Bidi setup JSON with Female and Male personas`() {
    val femaleJson =
      JSONObject(
        LiveConnectionManager.buildBidiSetupPayloadJson(
          modelId = "gemini-3.8-live",
          preferences = VoicePreferences(voiceGender = VoiceGender.FEMALE, ttsPersonaId = "kore"),
          systemInstruction = "Be concise.",
        )
      )
    val femaleSetup = femaleJson.getJSONObject("setup")
    assertEquals("models/gemini-3.8-live", femaleSetup.getString("model"))
    val femaleVoice =
      femaleSetup
        .getJSONObject("generationConfig")
        .getJSONObject("speechConfig")
        .getJSONObject("voiceConfig")
        .getJSONObject("prebuiltVoiceConfig")
        .getString("voiceName")
    assertEquals("Kore", femaleVoice)

    val maleJson =
      JSONObject(
        LiveConnectionManager.buildBidiSetupPayloadJson(
          modelId = "models/gemini-3.8-live",
          preferences = VoicePreferences(voiceGender = VoiceGender.MALE, ttsPersonaId = "charon"),
          systemInstruction = "Help in Bengali.",
        )
      )
    val maleSetup = maleJson.getJSONObject("setup")
    val maleVoice =
      maleSetup
        .getJSONObject("generationConfig")
        .getJSONObject("speechConfig")
        .getJSONObject("voiceConfig")
        .getJSONObject("prebuiltVoiceConfig")
        .getString("voiceName")
    assertEquals("Charon", maleVoice)
    assertTrue(maleSetup.has("inputAudioTranscription"))
    assertTrue(maleSetup.has("outputAudioTranscription"))
  }

  @Test
  fun `GeminiLiveVoiceEngine PCM16 RMS computation returns zero on silence and positive amplitude on signal`() {
    val silent = ByteArray(640)
    assertEquals(0f, GeminiLiveVoiceEngine.computePcm16NormalizedRms(silent, silent.size), 0.0001f)

    // Alternating +/- 16384 (~0.5 normalized amplitude)
    val loud = ByteArray(64)
    for (i in 0 until loud.size step 2) {
      val sample = if ((i / 2) % 2 == 0) 16384 else -16384
      loud[i] = (sample and 0xFF).toByte()
      loud[i + 1] = ((sample shr 8) and 0xFF).toByte()
    }
    val rms = GeminiLiveVoiceEngine.computePcm16NormalizedRms(loud, loud.size)
    assertTrue(rms > 0.35f)
  }

  @Test
  fun `SpeechTextSanitizer strips Markdown formatting and emojis while preserving natural words`() {
    val dirty = "## **Hello** `Mousomi`! Check [this link](https://example.com) 🚀✨\n- First item\n- Second item"
    val clean = SpeechTextSanitizer.sanitizeForSpeech(dirty)
    assertFalse(clean.contains("**"))
    assertFalse(clean.contains("##"))
    assertFalse(clean.contains("`"))
    assertFalse(clean.contains("🚀"))
    assertTrue(clean.contains("Hello"))
    assertTrue(clean.contains("First item"))
  }

  @Test
  fun `CloudTextToSpeechEngine selects Bengali, Hindi, and English WaveNet or Neural2 voices by gender`() {
    val bnFemale =
      CloudTextToSpeechEngine.selectCloudVoice(
        "bn-IN",
        VoicePreferences(voiceGender = VoiceGender.FEMALE, ttsPersonaId = "aoede"),
      )
    assertEquals("bn-IN", bnFemale.first)
    assertEquals("bn-IN-Wavenet-A", bnFemale.second)
    assertEquals("FEMALE", bnFemale.third)

    val bnMale =
      CloudTextToSpeechEngine.selectCloudVoice(
        "bn-BD",
        VoicePreferences(voiceGender = VoiceGender.MALE, ttsPersonaId = "puck"),
      )
    assertEquals("bn-IN", bnMale.first)
    assertEquals("bn-IN-Wavenet-B", bnMale.second)
    assertEquals("MALE", bnMale.third)

    val enInFemale =
      CloudTextToSpeechEngine.selectCloudVoice(
        "en-IN",
        VoicePreferences(voiceGender = VoiceGender.FEMALE, ttsPersonaId = "aoede"),
      )
    assertEquals("en-IN-Neural2-A", enInFemale.second)

    val hiMale =
      CloudTextToSpeechEngine.selectCloudVoice(
        "hi-IN",
        VoicePreferences(voiceGender = VoiceGender.MALE, ttsPersonaId = "puck"),
      )
    assertEquals("hi-IN-Neural2-B", hiMale.second)
  }

  @Test
  fun `AccessibilitySafetyFilter and SocialIntegrationManager gate YouTube and Instagram engagement actions without blocking search`() {
    assertTrue(AccessibilitySafetyFilter.requiresExplicitConfirmation("Like video"))
    assertTrue(AccessibilitySafetyFilter.requiresExplicitConfirmation("Comment on reel"))
    assertTrue(AccessibilitySafetyFilter.requiresExplicitConfirmation("Subscribe"))
    assertTrue(AccessibilitySafetyFilter.requiresExplicitConfirmation("Follow creator"))
    assertFalse(AccessibilitySafetyFilter.requiresExplicitConfirmation("Search videos"))

    assertNotNull(SocialIntegrationManager.tryParseSocialCommand("like this video on youtube"))
    assertNotNull(SocialIntegrationManager.tryParseSocialCommand("comment nice track on instagram"))
    assertNotNull(SocialIntegrationManager.tryParseSocialCommand("subscribe to this channel on youtube"))
    assertNotNull(SocialIntegrationManager.tryParseSocialCommand("follow creator on instagram"))
    assertNull(SocialIntegrationManager.tryParseSocialCommand("search lo-fi music on youtube"))
  }

  @Test
  fun `Media3 trim clamping, LRC formatting, lyrics normalization, and M4A share MIME work cleanly`() {
    assertEquals(0L to 10_000L, Media3VideoEditorService.sanitizeTrimRange(-500L, 0L, 10_000L))
    assertEquals(2_000L to 8_000L, Media3VideoEditorService.sanitizeTrimRange(2_000L, 8_000L, 10_000L))
    assertEquals(0L to 10_000L, Media3VideoEditorService.sanitizeTrimRange(5_000L, 5_100L, 10_000L))

    assertEquals("[01:05.23]", VideoIntelligenceEngine.formatLrcTimestamp(65_234L))

    val normalized =
      VideoIntelligenceEngine.normalizeLyricsOutput(
        rawLrc = "",
        rawPlain = "First line of song\nSecond line of song",
        socialCaptionDraft = "My reel #music",
        detectedLanguage = "English",
        disclosureNote = "Extracted from audio",
        fallbackTimestampsMs = listOf(1_000L, 5_500L),
      )
    assertTrue(normalized.lrcText.contains("[00:01.00] First line of song"))
    assertTrue(normalized.lrcText.contains("[00:05.50] Second line of song"))
    assertEquals("First line of song\nSecond line of song", normalized.plainText)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val visibility = PackageVisibilityManager(context)
    val verifier = DeviceActionVerifier(context)
    val social = SocialIntegrationManager(context, visibility, verifier)

    val tempDir = File(context.filesDir, "test_media").apply { mkdirs() }
    val mp4File = File(tempDir, "clip.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val m4aFile = File(tempDir, "audio.m4a").apply { writeBytes(byteArrayOf(4, 5, 6)) }

    val mp4Intent =
      social.buildShareToPlatformIntent(
        PendingSocialAction(
          platform = SocialPlatform.INSTAGRAM,
          captionOrMessage = "Reels clip",
          mediaFilePath = mp4File.absolutePath,
          summary = "Share MP4",
        )
      )
    val mp4Target =
      IntentCompat.getParcelableExtra(mp4Intent, Intent.EXTRA_INTENT, Intent::class.java)
        ?: mp4Intent
    assertEquals("video/*", mp4Target.type)

    val m4aIntent =
      social.buildShareToPlatformIntent(
        PendingSocialAction(
          platform = SocialPlatform.INSTAGRAM,
          captionOrMessage = "Audio track",
          mediaFilePath = m4aFile.absolutePath,
          summary = "Share M4A",
        )
      )
    val m4aTarget =
      IntentCompat.getParcelableExtra(m4aIntent, Intent.EXTRA_INTENT, Intent::class.java)
        ?: m4aIntent
    assertEquals("audio/*", m4aTarget.type)
  }

  @Test
  fun `LiveConnectionManager builds valid image_jpeg realtimeInput frame chunks`() {
    val json = JSONObject(LiveConnectionManager.buildVideoFrameChunkJson("AQIDBA=="))
    val chunks = json.getJSONObject("realtimeInput").getJSONArray("mediaChunks")
    assertEquals(1, chunks.length())
    assertEquals("image/jpeg", chunks.getJSONObject(0).getString("mimeType"))
    assertEquals("AQIDBA==", chunks.getJSONObject(0).getString("data"))
  }

  @Test
  fun `DefaultModelRouter and AudioIntelligenceEngine resolve exact whitelisted Gemini 4 Hydrogen and 3_8 Flash models`() {
    val settings = com.example.domain.model.AppSettings(geminiApiKey = "AIza-test-key")
    val router = com.example.domain.router.DefaultModelRouter()

    val deepDecision =
      router.routeWithOperatingMode(
        prompt = "Solve this multi-step algorithm step by step",
        hasImages = false,
        imageCount = 0,
        requestedModelId = com.example.domain.model.VerifiedModelCatalog.MOUSOMI_AUTO_SLOT_ID,
        settings = settings,
        operatingMode = com.example.domain.model.OperatingMode.ANALYSIS_THINK,
      ).getOrThrow()
    assertEquals("gemini-3.8-flash", deepDecision.selectedModel.id)

    val taskDecision =
      router.routeWithOperatingMode(
        prompt = "Automate step plan",
        hasImages = false,
        imageCount = 0,
        requestedModelId = com.example.domain.model.VerifiedModelCatalog.MOUSOMI_AUTO_SLOT_ID,
        settings = settings,
        operatingMode = com.example.domain.model.OperatingMode.TASK_MODE,
      ).getOrThrow()
    assertEquals("gemini-4-hydrogen", taskDecision.selectedModel.id)

    val fastDecision =
      router.route(
        prompt = "Hi",
        hasImages = false,
        imageCount = 0,
        requestedModelId = com.example.domain.model.VerifiedModelCatalog.FLASH_LITE_SLOT_ID,
        settings = settings,
      ).getOrThrow()
    assertEquals("gemini-3.8-flash", fastDecision.selectedModel.id)

    val transcribeModel =
      com.example.multimodal.audio.AudioIntelligenceEngine.selectAudioTranscriptionModel(
        com.example.domain.model.VerifiedModelCatalog.createHydrogenSpec(),
        settings,
      )
    assertEquals("gemini-4-hydrogen", transcribeModel)

    val groqFallbackTranscribe =
      com.example.multimodal.audio.AudioIntelligenceEngine.selectAudioTranscriptionModel(
        com.example.domain.model.VerifiedModelCatalog.groqLlama70b,
        settings,
      )
    assertEquals("gemini-3.5-transcribe", groqFallbackTranscribe)
  }

  @Test
  fun `LiveLocationAgent builds verified geo nearby intents, navigation intents, and GPS prompt context`() {
    assertTrue(com.example.core.location.LiveLocationAgent.looksLikeLocationOrMapsRequest("Best biryani near me"))
    assertTrue(com.example.core.location.LiveLocationAgent.looksLikeLocationOrMapsRequest("Where am I right now?"))
    assertFalse(com.example.core.location.LiveLocationAgent.looksLikeLocationOrMapsRequest("Write a haiku about rain"))

    val snap =
      com.example.core.location.DeviceLocationSnapshot(
        latitude = 22.5726,
        longitude = 88.3639,
        locality = "Kolkata",
        adminArea = "West Bengal",
        formattedArea = "Kolkata, West Bengal",
        accuracyMeters = 12,
        isMapsAppInstalled = true,
      )
    val promptContext = com.example.core.location.LiveLocationAgent.formatPromptContext(snap)
    assertTrue(promptContext.contains("Kolkata, West Bengal"))
    assertTrue(promptContext.contains("22.5726"))

    val nearby =
      com.example.core.location.LiveLocationAgent.buildNearbySearchIntentStatic(
        query = "pharmacy",
        snapshot = snap,
        preferMapsPackage = true,
      )
    assertTrue(nearby.data.toString().startsWith("geo:22.57260,88.36390?q=pharmacy"))
    assertEquals(com.example.core.location.LiveLocationAgent.GOOGLE_MAPS_PACKAGE, nearby.`package`)

    val nav =
      com.example.core.location.LiveLocationAgent.buildNavigationIntentStatic(
        destination = "Howrah Station",
        preferMapsPackage = true,
      )
    assertEquals("google.navigation:q=Howrah%20Station", nav.data.toString())
  }
}
