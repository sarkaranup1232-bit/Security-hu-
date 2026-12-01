package com.example.data.local.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.security.EncryptedPreferencesFactory
import com.example.core.security.KeystoreCryptoManager
import com.example.domain.model.AgentBudgetConfig
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionMode
import com.example.domain.model.EdgeLightConfig
import com.example.domain.model.FloatingOrbConfig
import com.example.domain.model.NotificationIntelligenceConfig
import com.example.domain.model.OperatingMode
import com.example.domain.model.PrivacyAndPerformanceConfig
import com.example.domain.model.ResponseLanguage
import com.example.domain.model.ScreenIntelligenceConfig
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.model.VoiceGender
import com.example.domain.model.VoicePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.mousomiDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "mousomi_settings")

@Singleton
class SettingsDataStore @Inject constructor(
  @ApplicationContext private val context: Context,
  private val cryptoManager: KeystoreCryptoManager,
) {
  constructor(context: Context) : this(context, KeystoreCryptoManager())

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
  }

  private val secretsHandle by lazy {
    EncryptedPreferencesFactory.create(context, "mousomi_encrypted_secrets")
  }
  private val secretsPrefs: SharedPreferences
    get() = secretsHandle.preferences

  fun isSecretsEncryptedAtRest(): Boolean = secretsHandle.isHardwareEncrypted

  private object Keys {
    val CONNECTION_MODE = stringPreferencesKey("connection_mode")
    val PROXY_BASE_URL = stringPreferencesKey("proxy_base_url")
    val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
    val GROQ_API_KEY = stringPreferencesKey("groq_api_key")
    val CLOUDFLARE_ACCOUNT_ID = stringPreferencesKey("cloudflare_account_id")
    val CLOUDFLARE_API_TOKEN = stringPreferencesKey("cloudflare_api_token")
    val STRICT_FREE_IMAGE_ONLY = booleanPreferencesKey("strict_free_image_only")
    val ALLOW_PAID_IMAGE_FALLBACK = booleanPreferencesKey("allow_paid_image_fallback")
    val OPERATING_MODE = stringPreferencesKey("operating_mode")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
    val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
    val SPEECH_RATE = floatPreferencesKey("speech_rate")
    val PITCH = floatPreferencesKey("pitch")
    val SELECTED_MODEL_OPTION = stringPreferencesKey("selected_model_option")
    val HYDROGEN_BACKING_MODEL_ID = stringPreferencesKey("hydrogen_backing_model_id")
    val GROQ_REASONING_MODEL_ID = stringPreferencesKey("groq_reasoning_model_id")
    val GROQ_HELPER_GUARD_MODEL_ID = stringPreferencesKey("groq_helper_guard_model_id")
    val IMAGE_MODEL_ID = stringPreferencesKey("image_model_id")
    val EXTERNAL_SEARCH_URL = stringPreferencesKey("external_search_url")
    val EXTERNAL_SEARCH_API_KEY = stringPreferencesKey("external_search_api_key")
    val ANALYTICS_SANDBOX_ENABLED = booleanPreferencesKey("analytics_sandbox_enabled")
    val COMPOSER_GLOW_INTENSITY = floatPreferencesKey("composer_glow_intensity")
    val VOICE_GENDER = stringPreferencesKey("voice_gender")
    val ACTIVATION_SOUND_ENABLED = booleanPreferencesKey("activation_sound_enabled")
    val PREFERRED_VOICE_NAME = stringPreferencesKey("preferred_voice_name")
    val VOICE_VOLUME = floatPreferencesKey("voice_volume")
    val AUTO_LANGUAGE_DETECTION = booleanPreferencesKey("auto_language_detection")
    val TTS_PERSONA_ID = stringPreferencesKey("tts_persona_id")
    val CLOUD_TTS_ENABLED = booleanPreferencesKey("cloud_tts_enabled")
    val GOOGLE_CLOUD_TTS_API_KEY = stringPreferencesKey("google_cloud_tts_api_key")
    val GOOGLE_WEB_CLIENT_ID = stringPreferencesKey("google_web_client_id")
    val EDGE_LIGHT_JSON = stringPreferencesKey("edge_light_json")
    val FLOATING_ORB_JSON = stringPreferencesKey("floating_orb_json")
    val SCREEN_INTEL_JSON = stringPreferencesKey("screen_intel_json")
    val AGENT_BUDGET_JSON = stringPreferencesKey("agent_budget_json")
    val NOTIFICATION_INTEL_JSON = stringPreferencesKey("notification_intel_json")
    val PRIVACY_PERF_JSON = stringPreferencesKey("privacy_perf_json")
    val SECRET_REVISION = intPreferencesKey("secret_revision")
  }

  private object SecretKeys {
    const val GEMINI_API_KEY = "gemini_api_key"
    const val GROQ_API_KEY = "groq_api_key"
    const val CLOUDFLARE_ACCOUNT_ID = "cloudflare_account_id"
    const val CLOUDFLARE_API_TOKEN = "cloudflare_api_token"
    const val GOOGLE_CLOUD_TTS_API_KEY = "google_cloud_tts_api_key"
    const val EXTERNAL_SEARCH_API_KEY = "external_search_api_key"
  }

  val settingsFlow: Flow<AppSettings> =
    context.mousomiDataStore.data.map { prefs -> mapToAppSettings(prefs) }

  suspend fun getSnapshot(): AppSettings = mapToAppSettings(context.mousomiDataStore.data.first())

  suspend fun save(settings: AppSettings) {
    saveSecretsToEncryptedPrefs(settings)
    context.mousomiDataStore.edit { prefs ->
      prefs[Keys.CONNECTION_MODE] = settings.connectionMode.name
      prefs[Keys.PROXY_BASE_URL] = settings.proxyBaseUrl.trim()
      prefs.remove(Keys.GEMINI_API_KEY)
      prefs.remove(Keys.GOOGLE_CLOUD_TTS_API_KEY)
      prefs[Keys.GOOGLE_WEB_CLIENT_ID] = settings.googleWebClientId.trim()
      prefs.remove(Keys.GROQ_API_KEY)
      prefs.remove(Keys.CLOUDFLARE_ACCOUNT_ID)
      prefs.remove(Keys.CLOUDFLARE_API_TOKEN)
      prefs[Keys.STRICT_FREE_IMAGE_ONLY] = settings.strictFreeImageOnly
      prefs[Keys.ALLOW_PAID_IMAGE_FALLBACK] = settings.allowPaidImageFallbackApproved
      prefs[Keys.OPERATING_MODE] = settings.operatingModeName
      prefs[Keys.THEME_MODE] = settings.themeModeName
      prefs[Keys.PREFERRED_LANGUAGE] = settings.voicePreferences.preferredLanguage.name
      prefs[Keys.AUTO_SPEAK] = settings.voicePreferences.autoSpeakResponses
      prefs[Keys.SPEECH_RATE] = settings.voicePreferences.speechRate
      prefs[Keys.PITCH] = settings.voicePreferences.pitch
      prefs[Keys.SELECTED_MODEL_OPTION] = settings.selectedModelOptionName
      prefs[Keys.HYDROGEN_BACKING_MODEL_ID] = settings.hydrogenBackingModelId.trim()
      prefs[Keys.GROQ_REASONING_MODEL_ID] = settings.groqReasoningModelId.trim()
      prefs[Keys.GROQ_HELPER_GUARD_MODEL_ID] = settings.groqHelperGuardModelId.trim()
      prefs[Keys.IMAGE_MODEL_ID] = settings.imageModelId.trim()
      prefs[Keys.EXTERNAL_SEARCH_URL] = settings.externalSearchUrl.trim()
      prefs.remove(Keys.EXTERNAL_SEARCH_API_KEY)
      prefs[Keys.ANALYTICS_SANDBOX_ENABLED] = settings.analyticsSandboxEnabled
      prefs[Keys.COMPOSER_GLOW_INTENSITY] = settings.composerGlowIntensity
      prefs[Keys.VOICE_GENDER] = settings.voicePreferences.voiceGender.name
      prefs[Keys.ACTIVATION_SOUND_ENABLED] = settings.voicePreferences.activationSoundEnabled
      prefs[Keys.PREFERRED_VOICE_NAME] = settings.voicePreferences.preferredVoiceName.trim()
      prefs[Keys.VOICE_VOLUME] = settings.voicePreferences.volume.coerceIn(0.1f, 1.0f)
      prefs[Keys.AUTO_LANGUAGE_DETECTION] = settings.voicePreferences.autoLanguageDetection
      prefs[Keys.TTS_PERSONA_ID] = settings.voicePreferences.ttsPersonaId.trim()
      prefs[Keys.CLOUD_TTS_ENABLED] = settings.voicePreferences.cloudTtsEnabled
      prefs[Keys.EDGE_LIGHT_JSON] = json.encodeToString(settings.edgeLightConfig)
      prefs[Keys.FLOATING_ORB_JSON] = json.encodeToString(settings.floatingOrbConfig)
      prefs[Keys.SCREEN_INTEL_JSON] = json.encodeToString(settings.screenIntelligenceConfig)
      prefs[Keys.AGENT_BUDGET_JSON] = json.encodeToString(settings.agentBudgetConfig)
      prefs[Keys.NOTIFICATION_INTEL_JSON] = json.encodeToString(settings.notificationConfig)
      prefs[Keys.PRIVACY_PERF_JSON] = json.encodeToString(settings.privacyPerformanceConfig)
      prefs[Keys.SECRET_REVISION] = (prefs[Keys.SECRET_REVISION] ?: 0) + 1
    }
  }

  private fun saveSecretsToEncryptedPrefs(settings: AppSettings) {
    secretsPrefs.edit()
      .putString(SecretKeys.GEMINI_API_KEY, encodeSecret(settings.geminiApiKey.trim()))
      .putString(SecretKeys.GROQ_API_KEY, encodeSecret(settings.groqApiKey.trim()))
      .putString(SecretKeys.CLOUDFLARE_ACCOUNT_ID, encodeSecret(settings.cloudflareAccountId.trim()))
      .putString(SecretKeys.CLOUDFLARE_API_TOKEN, encodeSecret(settings.cloudflareApiToken.trim()))
      .putString(SecretKeys.GOOGLE_CLOUD_TTS_API_KEY, encodeSecret(settings.googleCloudTtsApiKey.trim()))
      .putString(SecretKeys.EXTERNAL_SEARCH_API_KEY, encodeSecret(settings.externalSearchApiKey.trim()))
      .apply()
  }

  private fun encodeSecret(raw: String): String {
    if (raw.isEmpty()) return ""
    return if (secretsHandle.isHardwareEncrypted) raw else cryptoManager.encryptIfSupported(raw)
  }

  private fun readSecret(secretKey: String, legacyValue: String?): String {
    val stored = secretsPrefs.getString(secretKey, null)
    if (stored != null) {
      return cryptoManager.decryptIfEncrypted(stored).trim()
    }
    val migrated = cryptoManager.decryptIfEncrypted(legacyValue.orEmpty()).trim()
    if (migrated.isNotEmpty()) {
      secretsPrefs.edit().putString(secretKey, encodeSecret(migrated)).apply()
    }
    return migrated
  }

  private fun mapToAppSettings(prefs: Preferences): AppSettings {
    val mode =
      prefs[Keys.CONNECTION_MODE]
        ?.let { runCatching { ConnectionMode.valueOf(it) }.getOrNull() }
        ?: ConnectionMode.DIRECT_DEV_KEYS
    val language =
      prefs[Keys.PREFERRED_LANGUAGE]
        ?.let { runCatching { ResponseLanguage.valueOf(it) }.getOrNull() }
        ?: ResponseLanguage.AUTO

    val voiceGender =
      prefs[Keys.VOICE_GENDER]
        ?.let { runCatching { VoiceGender.valueOf(it) }.getOrNull() }
        ?: VoiceGender.FEMALE

    val savedGemini = readSecret(SecretKeys.GEMINI_API_KEY, prefs[Keys.GEMINI_API_KEY])
    val buildConfigGemini =
      BuildConfig.GEMINI_API_KEY.trim().takeIf { key ->
        key.isNotBlank() &&
          !key.equals("your_api_key_here", ignoreCase = true) &&
          !key.equals("GEMINI_API_KEY_DEFAULT_VALUE", ignoreCase = true) &&
          !key.contains("placeholder", ignoreCase = true)
      }.orEmpty()
    val effectiveGemini = savedGemini.ifBlank { buildConfigGemini }

    return AppSettings(
      connectionMode = mode,
      proxyBaseUrl = prefs[Keys.PROXY_BASE_URL].orEmpty(),
      geminiApiKey = effectiveGemini,
      googleCloudTtsApiKey =
        readSecret(SecretKeys.GOOGLE_CLOUD_TTS_API_KEY, prefs[Keys.GOOGLE_CLOUD_TTS_API_KEY]),
      googleWebClientId = prefs[Keys.GOOGLE_WEB_CLIENT_ID].orEmpty(),
      groqApiKey = readSecret(SecretKeys.GROQ_API_KEY, prefs[Keys.GROQ_API_KEY]),
      cloudflareAccountId =
        readSecret(SecretKeys.CLOUDFLARE_ACCOUNT_ID, prefs[Keys.CLOUDFLARE_ACCOUNT_ID]),
      cloudflareApiToken =
        readSecret(SecretKeys.CLOUDFLARE_API_TOKEN, prefs[Keys.CLOUDFLARE_API_TOKEN]),
      strictFreeImageOnly = prefs[Keys.STRICT_FREE_IMAGE_ONLY] ?: false,
      allowPaidImageFallbackApproved = prefs[Keys.ALLOW_PAID_IMAGE_FALLBACK] ?: true,
      operatingModeName = prefs[Keys.OPERATING_MODE] ?: OperatingMode.NORMAL_CHAT.name,
      themeModeName = prefs[Keys.THEME_MODE] ?: "DARK",
      voicePreferences =
        VoicePreferences(
          preferredLanguage = language,
          autoSpeakResponses = prefs[Keys.AUTO_SPEAK] ?: false,
          speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
          pitch = prefs[Keys.PITCH] ?: 1.0f,
          voiceGender = voiceGender,
          activationSoundEnabled = prefs[Keys.ACTIVATION_SOUND_ENABLED] ?: true,
          preferredVoiceName = prefs[Keys.PREFERRED_VOICE_NAME].orEmpty(),
          volume = (prefs[Keys.VOICE_VOLUME] ?: 1.0f).coerceIn(0.1f, 1.0f),
          autoLanguageDetection = prefs[Keys.AUTO_LANGUAGE_DETECTION] ?: true,
          ttsPersonaId = prefs[Keys.TTS_PERSONA_ID].orEmpty(),
          cloudTtsEnabled = prefs[Keys.CLOUD_TTS_ENABLED] ?: true,
        ),
      selectedModelOptionName = prefs[Keys.SELECTED_MODEL_OPTION] ?: "MOUSOMI_AUTO",
      hydrogenBackingModelId =
        VerifiedModelCatalog.sanitizeGeminiTextModelId(prefs[Keys.HYDROGEN_BACKING_MODEL_ID]),
      groqReasoningModelId =
        VerifiedModelCatalog.sanitizeGroqChatModelId(prefs[Keys.GROQ_REASONING_MODEL_ID]),
      groqHelperGuardModelId =
        VerifiedModelCatalog.sanitizeGroqChatModelId(
          prefs[Keys.GROQ_HELPER_GUARD_MODEL_ID] ?: VerifiedModelCatalog.GROQ_LLAMA_8B_ID
        ),
      imageModelId = VerifiedModelCatalog.sanitizeImageModelId(prefs[Keys.IMAGE_MODEL_ID]),
      externalSearchUrl = prefs[Keys.EXTERNAL_SEARCH_URL].orEmpty(),
      externalSearchApiKey =
        readSecret(SecretKeys.EXTERNAL_SEARCH_API_KEY, prefs[Keys.EXTERNAL_SEARCH_API_KEY]),
      analyticsSandboxEnabled = prefs[Keys.ANALYTICS_SANDBOX_ENABLED] ?: false,
      composerGlowIntensity = prefs[Keys.COMPOSER_GLOW_INTENSITY] ?: 0.85f,
      edgeLightConfig =
        decodeOrDefault(prefs[Keys.EDGE_LIGHT_JSON], EdgeLightConfig()),
      floatingOrbConfig =
        decodeOrDefault(prefs[Keys.FLOATING_ORB_JSON], FloatingOrbConfig()),
      screenIntelligenceConfig =
        decodeOrDefault(prefs[Keys.SCREEN_INTEL_JSON], ScreenIntelligenceConfig()),
      agentBudgetConfig =
        decodeOrDefault(prefs[Keys.AGENT_BUDGET_JSON], AgentBudgetConfig()),
      notificationConfig =
        decodeOrDefault(prefs[Keys.NOTIFICATION_INTEL_JSON], NotificationIntelligenceConfig()),
      privacyPerformanceConfig =
        decodeOrDefault(prefs[Keys.PRIVACY_PERF_JSON], PrivacyAndPerformanceConfig()),
    )
  }

  private inline fun <reified T> decodeOrDefault(raw: String?, defaultVal: T): T {
    if (raw.isNullOrBlank()) return defaultVal
    return runCatching { json.decodeFromString<T>(raw) }.getOrDefault(defaultVal)
  }
}
