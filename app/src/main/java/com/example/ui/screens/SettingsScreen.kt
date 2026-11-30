package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.core.assistant.AssistantRoleHelper
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.voice.HotwordCapabilityReport
import com.example.core.voice.HotwordCapabilityState
import com.example.core.voice.VoiceOptionInfo
import com.example.core.voice.VoicePersonaCatalog
import com.example.domain.model.ActivationHealthStatus
import com.example.domain.model.ConnectionMode
import com.example.domain.model.DetectedProviderKind
import com.example.domain.model.LiveDiscoveredModel
import com.example.domain.model.OneTapActivationResult
import com.example.domain.model.ProviderConnectionHealth
import com.example.domain.model.ProviderTestReport
import com.example.domain.model.ResponseLanguage
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.model.VoiceGender
import com.example.domain.model.VoicePreferences
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  geminiApiKey: String,
  groqApiKey: String,
  themeMode: AppThemeMode,
  connectionMode: ConnectionMode = ConnectionMode.DIRECT_DEV_KEYS,
  proxyBaseUrl: String = "",
  hydrogenBackingModelId: String = VerifiedModelCatalog.DEFAULT_HYDROGEN_BACKING_MODEL_ID,
  groqReasoningModelId: String = VerifiedModelCatalog.DEFAULT_GROQ_REASONING_MODEL_ID,
  imageModelId: String = VerifiedModelCatalog.DEFAULT_IMAGE_MODEL_ID,
  externalSearchUrl: String = "",
  externalSearchApiKey: String = "",
  analyticsSandboxEnabled: Boolean = false,
  composerGlowIntensity: Float = 0.85f,
  voicePreferences: VoicePreferences = VoicePreferences(),
  settingsErrorMessage: String? = null,
  onGeminiApiKeyChange: (String) -> Unit,
  onGroqApiKeyChange: (String) -> Unit,
  onThemeModeChange: (AppThemeMode) -> Unit,
  onConnectionModeChange: (ConnectionMode) -> Unit = {},
  onProxyBaseUrlChange: (String) -> Unit = {},
  onHydrogenBackingModelIdChange: (String) -> Unit = {},
  onGroqReasoningModelIdChange: (String) -> Unit = {},
  onImageModelIdChange: (String) -> Unit = {},
  onExternalSearchUrlChange: (String) -> Unit = {},
  onExternalSearchApiKeyChange: (String) -> Unit = {},
  onAnalyticsSandboxEnabledChange: (Boolean) -> Unit = {},
  onComposerGlowIntensityChange: (Float) -> Unit = {},
  onClearTempMediaCache: () -> Unit = {},
  onPreferredLanguageChange: (ResponseLanguage) -> Unit = {},
  onVoiceGenderChange: (VoiceGender) -> Unit = {},
  onActivationSoundChange: (Boolean) -> Unit = {},
  onAutoSpeakChange: (Boolean) -> Unit = {},
  onSpeechRateChange: (Float) -> Unit = {},
  onOpenPermissionCenter: () -> Unit = {},
  onOpenFileWorkspace: () -> Unit = {},
  onOpenPasswordVault: () -> Unit = {},
  onSaveSettings: () -> Boolean = { true },
  oneTapApiKeyInput: String = "",
  isActivatingApi: Boolean = false,
  activationResult: OneTapActivationResult = OneTapActivationResult(),
  onOneTapApiKeyChange: (String) -> Unit = {},
  onActivateOneTap: (String) -> Unit = {},
  onVerifyConnection: () -> Unit = {},
  onDeactivateCredentials: () -> Unit = {},
  activeMemoryCount: Int = 0,
  hotwordCapabilityReport: HotwordCapabilityReport? = null,
  onOpenMemoryManager: () -> Unit = {},
  onRequestAssistantRole: () -> Unit = {},
  isTestingGemini: Boolean = false,
  isTestingGroq: Boolean = false,
  geminiTestReport: ProviderTestReport? = null,
  groqTestReport: ProviderTestReport? = null,
  discoveredGeminiModels: List<LiveDiscoveredModel> = emptyList(),
  discoveredGroqModels: List<LiveDiscoveredModel> = emptyList(),
  availableTtsVoices: List<VoiceOptionInfo> = emptyList(),
  onTestGeminiConnection: () -> Unit = {},
  onTestGroqConnection: () -> Unit = {},
  onSelectDiscoveredGeminiModel: (String) -> Unit = {},
  onSelectDiscoveredGroqModel: (String) -> Unit = {},
  onVoicePitchChange: (Float) -> Unit = {},
  onVoiceVolumeChange: (Float) -> Unit = {},
  onAutoLanguageDetectionChange: (Boolean) -> Unit = {},
  onPreferredVoiceNameChange: (String) -> Unit = {},
  onRefreshVoices: () -> Unit = {},
  onPreviewVoice: () -> Unit = {},
  cloudflareAccountId: String = "",
  cloudflareApiToken: String = "",
  strictFreeImageOnly: Boolean = true,
  allowPaidImageFallbackApproved: Boolean = false,
  isTestingCloudflare: Boolean = false,
  cloudflareTestReport: ProviderTestReport? = null,
  onCloudflareAccountIdChange: (String) -> Unit = {},
  onCloudflareApiTokenChange: (String) -> Unit = {},
  onStrictFreeImageOnlyChange: (Boolean) -> Unit = {},
  onAllowPaidImageFallbackApprovedChange: (Boolean) -> Unit = {},
  onTestCloudflareConnection: () -> Unit = {},
  googleCloudTtsApiKey: String = "",
  googleWebClientId: String = "",
  onGoogleCloudTtsApiKeyChange: (String) -> Unit = {},
  onGoogleWebClientIdChange: (String) -> Unit = {},
  onTtsPersonaChange: (String) -> Unit = {},
  onCloudTtsEnabledChange: (Boolean) -> Unit = {},
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val colors = LocalMousomiColors.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var showOneTapKey by remember { mutableStateOf(false) }
  var showGeminiKey by remember { mutableStateOf(false) }
  var showGroqKey by remember { mutableStateOf(false) }
  var showCloudflareToken by remember { mutableStateOf(false) }
  var advancedExpanded by remember { mutableStateOf(false) }
  val mergedBottomInsets = WindowInsets.navigationBars.union(WindowInsets.ime)

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = {
      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.windowInsetsPadding(mergedBottomInsets),
      )
    },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.settings_title),
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Medium,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
          ),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(mergedBottomInsets)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        Text(
          text = stringResource(R.string.settings_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.mutedText,
        )

        // One-Tap API Activation Card
        OneTapApiActivationCard(
          apiKeyInput = oneTapApiKeyInput,
          showKey = showOneTapKey,
          onToggleShowKey = { showOneTapKey = !showOneTapKey },
          isActivating = isActivatingApi,
          activationResult = activationResult,
          hasStoredCredentials =
            geminiApiKey.isNotBlank() ||
              groqApiKey.isNotBlank() ||
              (connectionMode == ConnectionMode.BACKEND_PROXY && proxyBaseUrl.isNotBlank()),
          onApiKeyInputChange = onOneTapApiKeyChange,
          onActivate = { onActivateOneTap(oneTapApiKeyInput) },
          onVerifyConnection = onVerifyConnection,
          onDeactivate = onDeactivateCredentials,
        )

        // Separate Top-Level Google Gemini API Card (Strict Two-API Architecture)
        ProviderConfigAndDiscoveryCard(
          title = "Google Gemini API",
          subtitle = "Responses, Vision, Live Voice & Google Search Grounding (powers live search for both Gemini & Groq)",
          keyLabel = stringResource(R.string.settings_gemini_key_label),
          keyPlaceholder = stringResource(R.string.settings_gemini_key_placeholder),
          apiKey = geminiApiKey,
          showKey = showGeminiKey,
          onToggleShowKey = { showGeminiKey = !showGeminiKey },
          onApiKeyChange = onGeminiApiKeyChange,
          activeModelId = hydrogenBackingModelId,
          isTesting = isTestingGemini,
          report = geminiTestReport,
          discoveredModels = discoveredGeminiModels,
          onSaveKey = {
            if (onSaveSettings()) {
              scope.launch { snackbarHostState.showSnackbar("Google Gemini API key saved") }
            }
          },
          onTestConnection = onTestGeminiConnection,
          onSelectDiscoveredModel = onSelectDiscoveredGeminiModel,
          keyFieldTestTag = "gemini_api_key_input",
          testButtonTestTag = "test_gemini_connection_button",
          getKeyLinkLabel = "Get Gemini API Key",
          getKeyPortalUrl = "https://aistudio.google.com/app/apikey",
          getKeyLinkTestTag = "get_gemini_key_link",
        )

        // Separate Top-Level Groq API Card (Strict Two-API Architecture)
        ProviderConfigAndDiscoveryCard(
          title = "Groq API",
          subtitle = "Ultra-fast reasoning & chat. Live search uses Gemini Google Search Grounding and feeds sources to your selected Groq model.",
          keyLabel = stringResource(R.string.settings_groq_key_label),
          keyPlaceholder = stringResource(R.string.settings_groq_key_placeholder),
          apiKey = groqApiKey,
          showKey = showGroqKey,
          onToggleShowKey = { showGroqKey = !showGroqKey },
          onApiKeyChange = onGroqApiKeyChange,
          activeModelId = groqReasoningModelId,
          isTesting = isTestingGroq,
          report = groqTestReport,
          discoveredModels = discoveredGroqModels,
          onSaveKey = {
            if (onSaveSettings()) {
              scope.launch { snackbarHostState.showSnackbar("Groq API key saved") }
            }
          },
          onTestConnection = onTestGroqConnection,
          onSelectDiscoveredModel = onSelectDiscoveredGroqModel,
          keyFieldTestTag = "groq_api_key_input",
          testButtonTestTag = "test_groq_connection_button",
          getKeyLinkLabel = "Get Groq API Key",
          getKeyPortalUrl = "https://console.groq.com/keys",
          getKeyLinkTestTag = "get_groq_key_link",
        )

        // Cloudflare Workers AI Free-Tier Image Generation & Editing Card
        CloudflareWorkersAiCard(
          accountId = cloudflareAccountId,
          apiToken = cloudflareApiToken,
          showToken = showCloudflareToken,
          strictFreeImageOnly = strictFreeImageOnly,
          allowPaidImageFallbackApproved = allowPaidImageFallbackApproved,
          isTesting = isTestingCloudflare,
          report = cloudflareTestReport,
          onToggleShowToken = { showCloudflareToken = !showCloudflareToken },
          onAccountIdChange = onCloudflareAccountIdChange,
          onApiTokenChange = onCloudflareApiTokenChange,
          onStrictFreeImageOnlyChange = onStrictFreeImageOnlyChange,
          onAllowPaidImageFallbackApprovedChange = onAllowPaidImageFallbackApprovedChange,
          onSaveCredentials = {
            if (onSaveSettings()) {
              scope.launch { snackbarHostState.showSnackbar("Cloudflare Workers AI credentials saved") }
            }
          },
          onTestConnection = onTestCloudflareConnection,
        )

        // Adaptive Theme Mode Section
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = stringResource(R.string.settings_theme_label),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            AppThemeMode.entries.forEach { mode ->
              val selected = mode == themeMode
              FilterChip(
                selected = selected,
                onClick = { onThemeModeChange(mode) },
                label = { Text(mode.label) },
                leadingIcon =
                  if (selected) {
                    {
                      Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  } else null,
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colors.activeChipContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onBackground,
                  ),
                modifier = Modifier.weight(1f).testTag("theme_chip_${mode.name}"),
              )
            }
          }

          Column {
            Text(
              text = "Neon Composer Glow Intensity (${(composerGlowIntensity * 100).toInt()}%)",
              style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
              value = composerGlowIntensity,
              onValueChange = onComposerGlowIntensityChange,
              valueRange = 0.25f..1.0f,
            )
          }
        }

        // Collapsible Advanced Multi-Provider, Model IDs & Proxy Section
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { advancedExpanded = !advancedExpanded }
                  .padding(vertical = 4.dp)
                  .testTag("advanced_settings_toggle"),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Advanced Multi-Provider, Models & Proxy",
                  fontFamily = DisplayFontFamily,
                  fontWeight = FontWeight.Medium,
                  fontSize = 17.sp,
                )
                Text(
                  text =
                    if (advancedExpanded) "Tap to collapse detailed configuration"
                    else "Configure secondary keys, custom model IDs, or HTTPS proxy",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.mutedText,
                )
              }
              Icon(
                imageVector =
                  if (advancedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (advancedExpanded) "Collapse advanced settings" else "Expand advanced settings",
                tint = colors.mutedText,
              )
            }

            AnimatedVisibility(visible = advancedExpanded) {
              Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  ConnectionMode.entries.forEach { mode ->
                    val selected = mode == connectionMode
                    FilterChip(
                      selected = selected,
                      onClick = { onConnectionModeChange(mode) },
                      label = { Text(mode.label) },
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = colors.activeChipContainer,
                          selectedLabelColor = MaterialTheme.colorScheme.onBackground,
                        ),
                      modifier = Modifier.weight(1f),
                    )
                  }
                }

                if (connectionMode == ConnectionMode.BACKEND_PROXY) {
                  OutlinedTextField(
                    value = proxyBaseUrl,
                    onValueChange = onProxyBaseUrlChange,
                    label = { Text("HTTPS Backend Proxy URL") },
                    placeholder = { Text("https://api.your-proxy.com/") },
                    leadingIcon = { Icon(Icons.Outlined.Cloud, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().testTag("proxy_url_input"),
                  )
                }

                OutlinedTextField(
                  value = hydrogenBackingModelId,
                  onValueChange = onHydrogenBackingModelIdChange,
                  label = { Text("Primary Gemini Model ID (gemini-4-hydrogen / gemini-3.8-flash)") },
                  placeholder = { Text(VerifiedModelCatalog.GEMINI_4_HYDROGEN_ID) },
                  leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.fillMaxWidth().testTag("hydrogen_model_id_input"),
                )

                OutlinedTextField(
                  value = groqReasoningModelId,
                  onValueChange = onGroqReasoningModelIdChange,
                  label = { Text("Groq Backup Model ID (llama-3.3-70b-versatile / llama-3.1-8b-instant)") },
                  placeholder = { Text(VerifiedModelCatalog.GROQ_LLAMA_70B_ID) },
                  leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.fillMaxWidth().testTag("groq_model_id_input"),
                )

                OutlinedTextField(
                  value = imageModelId,
                  onValueChange = onImageModelIdChange,
                  label = { Text("Image Gen Model ID (pollinations:flux / @cf/black-forest-labs/flux-1-schnell)") },
                  placeholder = { Text(VerifiedModelCatalog.POLLINATIONS_FLUX_ID) },
                  leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.fillMaxWidth().testTag("image_model_id_input"),
                )

                OutlinedTextField(
                  value = googleWebClientId,
                  onValueChange = onGoogleWebClientIdChange,
                  label = { Text("Google Sign-In Web Client ID (optional)") },
                  placeholder = { Text("xxxx-yyyy.apps.googleusercontent.com") },
                  leadingIcon = { Icon(Icons.Outlined.Shield, contentDescription = null) },
                  singleLine = true,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.fillMaxWidth().testTag("google_web_client_id_input"),
                )

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text("Backend Python Analytics Sandbox", style = MaterialTheme.typography.bodyLarge)
                    Text(
                      text = "Route heavy dataset tasks to HTTPS /v1/analytics/execute when proxy is active",
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.mutedText,
                    )
                  }
                  Switch(
                    checked = analyticsSandboxEnabled,
                    onCheckedChange = onAnalyticsSandboxEnabledChange,
                  )
                }
              }
            }

            OutlinedButton(
              onClick = {
                onClearTempMediaCache()
                scope.launch {
                  snackbarHostState.showSnackbar("Temporary processed media cache cleared")
                }
              },
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Clear Temporary Media Cache")
            }

            OutlinedButton(
              onClick = onOpenPermissionCenter,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_open_permissions_button"),
            ) {
              Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Open Permission & Privacy Center")
            }

            OutlinedButton(
              onClick = onOpenFileWorkspace,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_open_workspace_button"),
            ) {
              Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Open File & Media Workspace")
            }

            OutlinedButton(
              onClick = onOpenPasswordVault,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_open_vault_button"),
            ) {
              Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Open Biometric Password Vault")
            }
          }
        }

        // Multilingual & Voice Preferences
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "Language & Voice",
              fontFamily = DisplayFontFamily,
              fontWeight = FontWeight.Medium,
              fontSize = 18.sp,
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              ResponseLanguage.entries.forEach { lang ->
                val selected = lang == voicePreferences.preferredLanguage
                FilterChip(
                  selected = selected,
                  onClick = { onPreferredLanguageChange(lang) },
                  label = { Text(lang.label) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = colors.activeChipContainer,
                      selectedLabelColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
              }
            }

            Text("Voice Gender", style = MaterialTheme.typography.labelLarge)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              VoiceGender.entries.forEach { gender ->
                FilterChip(
                  selected = gender == voicePreferences.voiceGender,
                  onClick = { onVoiceGenderChange(gender) },
                  label = { Text(gender.label) },
                  modifier = Modifier.weight(1f).testTag("settings_voice_gender_${gender.name}"),
                )
              }
            }

            val resolvedPersona =
              VoicePersonaCatalog.resolvePersona(
                personaId = voicePreferences.ttsPersonaId,
                gender = voicePreferences.voiceGender,
              )
            Text(
              text = "Natural Voice Persona (WaveNet / Neural2 + Gemini Live)",
              style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              VoicePersonaCatalog.personas.forEach { persona ->
                FilterChip(
                  selected = resolvedPersona.id == persona.id,
                  onClick = {
                    onTtsPersonaChange(persona.id)
                    if (persona.gender != voicePreferences.voiceGender) {
                      onVoiceGenderChange(persona.gender)
                    }
                  },
                  label = { Text(persona.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = colors.activeChipContainer,
                      selectedLabelColor = MaterialTheme.colorScheme.onBackground,
                    ),
                  modifier = Modifier.testTag("settings_persona_${persona.id}"),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Google Cloud Natural TTS",
                  style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                  text = "Use WaveNet / Neural2 natural voices primary with automatic Android TTS offline fallback",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.mutedText,
                )
              }
              Switch(
                checked = voicePreferences.cloudTtsEnabled,
                onCheckedChange = onCloudTtsEnabledChange,
                modifier = Modifier.testTag("settings_cloud_tts_switch"),
              )
            }

            if (voicePreferences.cloudTtsEnabled) {
              var showCloudTtsKey by remember { mutableStateOf(false) }
              OutlinedTextField(
                value = googleCloudTtsApiKey,
                onValueChange = onGoogleCloudTtsApiKeyChange,
                label = { Text("Google Cloud TTS API Key (optional)") },
                placeholder = { Text("Defaults to Gemini API key if blank") },
                leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
                trailingIcon = {
                  IconButton(
                    onClick = { showCloudTtsKey = !showCloudTtsKey },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  ) {
                    Icon(
                      imageVector =
                        if (showCloudTtsKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                      contentDescription = stringResource(R.string.cd_toggle_visibility),
                    )
                  }
                },
                visualTransformation =
                  if (showCloudTtsKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("settings_cloud_tts_key_input"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Activation chime sound",
                  style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                  text = "Play soft confirmation chime when starting Live Voice",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.mutedText,
                )
              }
              Switch(
                checked = voicePreferences.activationSoundEnabled,
                onCheckedChange = onActivationSoundChange,
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Auto-speak responses",
                  style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                  text = "Read completed AI replies aloud via Android TTS",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.mutedText,
                )
              }
              Switch(
                checked = voicePreferences.autoSpeakResponses,
                onCheckedChange = onAutoSpeakChange,
              )
            }

            Column {
              Text(
                text = "Speech rate: ${"%.2fx".format(voicePreferences.speechRate)}",
                style = MaterialTheme.typography.bodyMedium,
              )
              Slider(
                value = voicePreferences.speechRate.coerceIn(0.7f, 1.5f),
                onValueChange = onSpeechRateChange,
                valueRange = 0.7f..1.5f,
              )
            }

            Column {
              Text(
                text = "Voice pitch: ${"%.2fx".format(voicePreferences.pitch)}",
                style = MaterialTheme.typography.bodyMedium,
              )
              Slider(
                value = voicePreferences.pitch.coerceIn(0.8f, 1.2f),
                onValueChange = onVoicePitchChange,
                valueRange = 0.8f..1.2f,
              )
            }

            Column {
              Text(
                text = "Voice volume: ${(voicePreferences.volume * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium,
              )
              Slider(
                value = voicePreferences.volume.coerceIn(0.2f, 1.0f),
                onValueChange = onVoiceVolumeChange,
                valueRange = 0.2f..1.0f,
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Auto language detection",
                  style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                  text = "Match Bengali, Hindi, or English TTS voice to reply script automatically",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.mutedText,
                )
              }
              Switch(
                checked = voicePreferences.autoLanguageDetection,
                onCheckedChange = onAutoLanguageDetectionChange,
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Device TTS Voice (${availableTtsVoices.size})",
                style = MaterialTheme.typography.labelLarge,
              )
              TextButton(onClick = onRefreshVoices) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Refresh")
              }
            }

            if (availableTtsVoices.isNotEmpty()) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                FilterChip(
                  selected = voicePreferences.preferredVoiceName.isBlank(),
                  onClick = { onPreferredVoiceNameChange("") },
                  label = { Text("Auto Natural") },
                )
                availableTtsVoices.take(8).forEach { opt ->
                  val shortName =
                    "${opt.localeTag} · ${opt.name.substringAfterLast('-').take(12)}"
                  FilterChip(
                    selected = voicePreferences.preferredVoiceName == opt.name,
                    onClick = { onPreferredVoiceNameChange(opt.name) },
                    label = { Text(shortName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  )
                }
              }
            } else {
              Text(
                text = "Tap Refresh once Android TTS finishes initializing on your device to list installed voices.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.mutedText,
              )
            }

            OutlinedButton(
              onClick = onPreviewVoice,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_preview_voice_button"),
            ) {
              Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Play Voice Preview")
            }

            Text(
              text = "Note: Chat voice & previews use Google Cloud WaveNet/Neural2 TTS primary with seamless Android Google TTS fallback; Live Orb Mode uses Gemini Live S2S audio.",
              style = MaterialTheme.typography.labelSmall,
              color = colors.mutedText,
            )
          }
        }

        // My Memory & Personal Preferences
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Psychology,
                contentDescription = null,
                tint = NeonCyan,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.my_memory_title),
                  fontFamily = DisplayFontFamily,
                  fontWeight = FontWeight.Medium,
                  fontSize = 18.sp,
                )
                Text(
                  text = "$activeMemoryCount active personal memories (favorite songs, style & preferences)",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.mutedText,
                )
              }
            }
            OutlinedButton(
              onClick = onOpenMemoryManager,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_open_my_memory_button"),
            ) {
              Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Manage My Memory & Favorites")
            }
          }
        }

        // Assistant & Wake-Word Readiness
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = stringResource(R.string.assistant_readiness_title),
              fontFamily = DisplayFontFamily,
              fontWeight = FontWeight.Medium,
              fontSize = 18.sp,
            )
            if (hotwordCapabilityReport != null) {
              val statusColor =
                when (hotwordCapabilityReport.state) {
                  HotwordCapabilityState.HOTWORD_READY,
                  HotwordCapabilityState.DSP_HARDWARE_AVAILABLE -> NeonGreen
                  HotwordCapabilityState.DEFAULT_ASSISTANT_NOT_SELECTED,
                  HotwordCapabilityState.PERMISSION_REQUIRED -> WarmAmber
                  else -> ElectricBlue
                }
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = statusColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Text(
                    text = hotwordCapabilityReport.state.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = statusColor,
                  )
                  Text(
                    text = hotwordCapabilityReport.runtimeProfile.summaryLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedText,
                  )
                  Text(
                    text = hotwordCapabilityReport.reasonSummary,
                    style = MaterialTheme.typography.bodySmall,
                  )
                  Text(
                    text =
                      "Role: ${if (hotwordCapabilityReport.isRoleHeld) "Held" else "Not Held"} • " +
                        "VoiceInteraction: ${if (hotwordCapabilityReport.isVoiceInteractionActiveService) "Active" else "Inactive"} • " +
                        "ACTION_ASSIST: ${if (hotwordCapabilityReport.isAssistActivityResolved) "Resolved" else "Unavailable"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedText,
                  )
                  hotwordCapabilityReport.navigationDiagnostic?.let { navDiag ->
                    Text(
                      text = "Navigation: ${navDiag.navigationMode.displayName}",
                      style = MaterialTheme.typography.labelSmall,
                      color = ElectricBlue,
                    )
                    Text(
                      text = navDiag.primaryTriggerSummary,
                      style = MaterialTheme.typography.bodySmall,
                    )
                    navDiag.userActionHint?.let { hint ->
                      Text(
                        text = hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmAmber,
                      )
                    }
                  }
                }
              }
            } else {
              Text(
                text = "Set Mousomi AI as your Default Digital Assistant for instant corner-swipe or power-key launch without requiring screen overlay permission.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
              )
            }
            Text(
              text = "Galaxy M51 (Android 12 / One UI 4.1): Set 'Swipe from sides and bottom' and enable 'Assistant app' in Display > Navigation bar for diagonal bottom-corner swipe.",
              style = MaterialTheme.typography.labelSmall,
              color = colors.mutedText,
            )
            OutlinedButton(
              onClick = onRequestAssistantRole,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_default_assistant_button"),
            ) {
              Text(
                if (hotwordCapabilityReport?.isDefaultAssistant == true) {
                  "Default Assistant Active (Review Role)"
                } else {
                  "Set as Default Digital Assistant"
                }
              )
            }
            val navContext = LocalContext.current
            OutlinedButton(
              onClick = {
                runCatching { navContext.startActivity(AssistantRoleHelper.createNavigationBarSettingsIntent()) }
              },
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().testTag("settings_navigation_bar_button"),
            ) {
              Text("Open Display & Navigation Bar Settings")
            }
          }
        }

        if (!settingsErrorMessage.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF7F1D1D).copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = settingsErrorMessage,
              color = Color(0xFFFCA5A5),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(14.dp),
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = colors.mutedText,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
              text =
                "Security: API keys are never embedded in the APK or logged. Use HTTPS Backend Proxy mode in production so keys remain exclusively on your server.",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.mutedText,
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
          onClick = {
            if (onSaveSettings()) {
              scope.launch {
                snackbarHostState.showSnackbar("Settings saved securely to device DataStore")
              }
            }
          },
          shape = RoundedCornerShape(28.dp),
          colors = ButtonDefaults.buttonColors(containerColor = colors.liveButtonBlue),
          modifier = Modifier.fillMaxWidth().height(54.dp).testTag("save_settings_button"),
        ) {
          Text(
            text = stringResource(R.string.settings_save_button),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OneTapApiActivationCard(
  apiKeyInput: String,
  showKey: Boolean,
  onToggleShowKey: () -> Unit,
  isActivating: Boolean,
  activationResult: OneTapActivationResult,
  hasStoredCredentials: Boolean,
  onApiKeyInputChange: (String) -> Unit,
  onActivate: () -> Unit,
  onVerifyConnection: () -> Unit,
  onDeactivate: () -> Unit,
) {
  val colors = LocalMousomiColors.current
  val statusColor =
    when (activationResult.status) {
      ActivationHealthStatus.ACTIVE -> NeonGreen
      ActivationHealthStatus.PARTIALLY_ACTIVE, ActivationHealthStatus.RATE_LIMITED -> WarmAmber
      ActivationHealthStatus.INVALID_KEY -> Color(0xFFEF4444)
      ActivationHealthStatus.PROVIDER_UNAVAILABLE -> Color(0xFFF97316)
      ActivationHealthStatus.VALIDATING -> NeonCyan
      ActivationHealthStatus.UNCONFIGURED -> colors.mutedText
    }

  Surface(
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.2.dp, statusColor.copy(alpha = 0.48f)),
    tonalElevation = 4.dp,
    modifier = Modifier.fillMaxWidth().testTag("one_tap_activation_card"),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "One-Tap API Activation",
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
          )
          if (activationResult.detectedProvider != DetectedProviderKind.UNKNOWN ||
            activationResult.maskedKeyHint.isNotBlank()
          ) {
            val subtitle =
              buildString {
                append(activationResult.detectedProvider.label)
                if (activationResult.maskedKeyHint.isNotBlank()) {
                  append(" • ${activationResult.maskedKeyHint}")
                }
              }
            Text(
              text = subtitle,
              style = MaterialTheme.typography.labelMedium,
              color = NeonCyan,
            )
          }
        }
        Surface(
          shape = CircleShape,
          color = statusColor.copy(alpha = 0.16f),
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f)),
          modifier = Modifier.testTag("one_tap_status_badge"),
        ) {
          Text(
            text = activationResult.status.label,
            color = statusColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text = activationResult.statusMessage,
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedText,
        modifier = Modifier.testTag("one_tap_status_message"),
      )

      OutlinedTextField(
        value = apiKeyInput,
        onValueChange = onApiKeyInputChange,
        label = { Text("API Key (Gemini or Groq)") },
        placeholder = { Text("Paste Gemini (AIza...) or Groq (gsk_...) key") },
        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
        trailingIcon = {
          IconButton(
            onClick = onToggleShowKey,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector =
                if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
              contentDescription = stringResource(R.string.cd_toggle_visibility),
            )
          }
        },
        visualTransformation =
          if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NeonCyan,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
          ),
        modifier = Modifier.fillMaxWidth().testTag("one_tap_api_key_input"),
      )

      Button(
        onClick = onActivate,
        enabled = !isActivating,
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("one_tap_activate_button"),
      ) {
        if (isActivating) {
          CircularProgressIndicator(
            color = Color.White,
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Verifying…", color = Color.White, fontWeight = FontWeight.Medium)
        } else {
          Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Activate", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
      }

      if (activationResult.capabilities.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth().testTag("one_tap_capabilities_row"),
        ) {
          activationResult.capabilities.forEach { cap ->
            val capTint = if (cap.available) NeonGreen else colors.mutedText
            Surface(
              shape = CircleShape,
              color = capTint.copy(alpha = if (cap.available) 0.14f else 0.08f),
              border = BorderStroke(1.dp, capTint.copy(alpha = 0.4f)),
              modifier = Modifier.testTag("capability_badge_${cap.id}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                if (cap.available) {
                  Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = capTint,
                    modifier = Modifier.size(13.dp),
                  )
                }
                Text(
                  text = cap.label,
                  color = capTint,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Medium,
                )
              }
            }
          }
        }
      }

      if (hasStoredCredentials || activationResult.status != ActivationHealthStatus.UNCONFIGURED) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onVerifyConnection,
            enabled = !isActivating,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).testTag("verify_connection_button"),
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Verify Connection", maxLines = 1)
          }
          TextButton(
            onClick = onDeactivate,
            enabled = !isActivating,
            modifier = Modifier.testTag("deactivate_api_button"),
          ) {
            Text("Deactivate", color = Color(0xFFFCA5A5))
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderConfigAndDiscoveryCard(
  title: String,
  subtitle: String,
  keyLabel: String,
  keyPlaceholder: String,
  apiKey: String,
  showKey: Boolean,
  onToggleShowKey: () -> Unit,
  onApiKeyChange: (String) -> Unit,
  activeModelId: String,
  isTesting: Boolean,
  report: ProviderTestReport?,
  discoveredModels: List<LiveDiscoveredModel>,
  onSaveKey: () -> Unit,
  onTestConnection: () -> Unit,
  onSelectDiscoveredModel: (String) -> Unit,
  keyFieldTestTag: String,
  testButtonTestTag: String,
  getKeyLinkLabel: String = "",
  getKeyPortalUrl: String = "",
  getKeyLinkTestTag: String = "",
) {
  val context = LocalContext.current
  val colors = LocalMousomiColors.current
  val healthColor =
    when (report?.health) {
      ProviderConnectionHealth.CONNECTED -> NeonGreen
      ProviderConnectionHealth.RATE_LIMITED,
      ProviderConnectionHealth.QUOTA_EXHAUSTED -> WarmAmber
      ProviderConnectionHealth.AUTHENTICATION_FAILED,
      ProviderConnectionHealth.DISCONNECTED,
      ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE -> Color(0xFFEF4444)
      else -> if (apiKey.isNotBlank()) NeonCyan else colors.mutedText
    }
  val statusLabel =
    when (report?.health) {
      ProviderConnectionHealth.CONNECTED -> "Verified & Active"
      ProviderConnectionHealth.AUTHENTICATION_FAILED -> "Check API Key"
      ProviderConnectionHealth.DISCONNECTED,
      ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE -> "Connection Issue"
      ProviderConnectionHealth.RATE_LIMITED,
      ProviderConnectionHealth.QUOTA_EXHAUSTED -> "Temporarily Busy"
      else -> if (apiKey.isNotBlank()) "Key Saved (Untested)" else "Not Configured"
    }

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, healthColor.copy(alpha = 0.42f)),
    tonalElevation = 3.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = title,
          fontFamily = DisplayFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 17.sp,
          modifier = Modifier.weight(1f),
        )
        Surface(
          shape = CircleShape,
          color = healthColor.copy(alpha = 0.16f),
          border = BorderStroke(1.dp, healthColor.copy(alpha = 0.5f)),
        ) {
          Text(
            text = statusLabel,
            color = healthColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedText,
      )

      Text(
        text = "Selected backing model: $activeModelId",
        style = MaterialTheme.typography.labelMedium,
        color = NeonCyan,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      OutlinedTextField(
        value = apiKey,
        onValueChange = onApiKeyChange,
        label = { Text(keyLabel) },
        placeholder = { Text(keyPlaceholder) },
        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
        trailingIcon = {
          IconButton(
            onClick = onToggleShowKey,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector =
                if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
              contentDescription = stringResource(R.string.cd_toggle_visibility),
            )
          }
        },
        visualTransformation =
          if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag(keyFieldTestTag),
      )

      if (getKeyLinkLabel.isNotBlank() && getKeyPortalUrl.isNotBlank()) {
        ExternalKeyPortalLink(
          label = getKeyLinkLabel,
          portalUrl = getKeyPortalUrl,
          testTag = getKeyLinkTestTag,
          onOpenPortal = { url ->
            runCatching {
              context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                  addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
              )
            }
          },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onSaveKey,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Save Key", maxLines = 1)
        }
        Button(
          onClick = onTestConnection,
          enabled = !isTesting,
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
          modifier = Modifier.weight(1f).testTag(testButtonTestTag),
        ) {
          if (isTesting) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.dp,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Testing…", color = Color.White, maxLines = 1)
          } else {
            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Test & Load", color = Color.White, maxLines = 1)
          }
        }
      }

      if (report != null) {
        Text(
          text = report.message,
          style = MaterialTheme.typography.bodySmall,
          color = healthColor,
        )
      }

      val visibleDiscovered =
        remember(discoveredModels) {
          discoveredModels.filterNot { VerifiedModelCatalog.isLegacyHiddenModelId(it.id) }
        }
      if (visibleDiscovered.isNotEmpty()) {
        Text(
          text = "Live Discovered Models (${visibleDiscovered.size}) — tap to select:",
          style = MaterialTheme.typography.labelMedium,
          color = colors.mutedText,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          visibleDiscovered.take(18).forEach { model ->
            val selected = model.id == activeModelId
            val caps = buildList {
              if (model.supportsGoogleSearchGrounding) add("Search")
              if (model.supportsNativeBrowserSearch) add("Web")
              if (model.supportsReasoning) add("Reason")
              if (model.supportsVision) add("Vision")
              if (model.supportsAudioInput) add("Audio")
            }.joinToString("·")
            val chipText = if (caps.isNotBlank()) "${model.id} ($caps)" else model.id
            FilterChip(
              selected = selected,
              onClick = { onSelectDiscoveredModel(model.id) },
              label = { Text(chipText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CloudflareWorkersAiCard(
  accountId: String,
  apiToken: String,
  showToken: Boolean,
  strictFreeImageOnly: Boolean,
  allowPaidImageFallbackApproved: Boolean,
  isTesting: Boolean,
  report: ProviderTestReport?,
  onToggleShowToken: () -> Unit,
  onAccountIdChange: (String) -> Unit,
  onApiTokenChange: (String) -> Unit,
  onStrictFreeImageOnlyChange: (Boolean) -> Unit,
  onAllowPaidImageFallbackApprovedChange: (Boolean) -> Unit,
  onSaveCredentials: () -> Unit,
  onTestConnection: () -> Unit,
) {
  val context = LocalContext.current
  val colors = LocalMousomiColors.current
  val hasCredentials = accountId.isNotBlank() && apiToken.isNotBlank()
  val healthColor =
    when (report?.health) {
      ProviderConnectionHealth.CONNECTED -> NeonGreen
      ProviderConnectionHealth.RATE_LIMITED,
      ProviderConnectionHealth.QUOTA_EXHAUSTED -> WarmAmber
      ProviderConnectionHealth.AUTHENTICATION_FAILED,
      ProviderConnectionHealth.DISCONNECTED,
      ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE -> Color(0xFFEF4444)
      else -> if (hasCredentials) NeonCyan else colors.mutedText
    }
  val statusLabel =
    when (report?.health) {
      ProviderConnectionHealth.CONNECTED -> "Verified & Active"
      ProviderConnectionHealth.AUTHENTICATION_FAILED -> "Check Token"
      ProviderConnectionHealth.DISCONNECTED,
      ProviderConnectionHealth.TEMPORARILY_UNAVAILABLE -> "Connection Issue"
      ProviderConnectionHealth.RATE_LIMITED,
      ProviderConnectionHealth.QUOTA_EXHAUSTED -> "Temporarily Busy"
      else -> if (hasCredentials) "Key Saved (Untested)" else "Optional"
    }

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, healthColor.copy(alpha = 0.42f)),
    tonalElevation = 3.dp,
    modifier = Modifier.fillMaxWidth().testTag("cloudflare_workers_ai_card"),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Cloudflare Workers AI (Free-Tier Images)",
          fontFamily = DisplayFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 17.sp,
          modifier = Modifier.weight(1f),
        )
        Surface(
          shape = CircleShape,
          color = healthColor.copy(alpha = 0.16f),
          border = BorderStroke(1.dp, healthColor.copy(alpha = 0.5f)),
        ) {
          Text(
            text = statusLabel,
            color = healthColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text = "Zero-cost daily Flux Schnell, Image-to-Image & Inpainting alongside Pollinations.ai. No billing card required.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedText,
      )

      OutlinedTextField(
        value = accountId,
        onValueChange = onAccountIdChange,
        label = { Text("Cloudflare Account ID") },
        placeholder = { Text("32-character Account ID") },
        leadingIcon = { Icon(Icons.Outlined.Cloud, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("cloudflare_account_id_input"),
      )

      OutlinedTextField(
        value = apiToken,
        onValueChange = onApiTokenChange,
        label = { Text("Cloudflare Workers AI API Token") },
        placeholder = { Text("Bearer token with Workers AI permission") },
        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
        trailingIcon = {
          IconButton(
            onClick = onToggleShowToken,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
              contentDescription = stringResource(R.string.cd_toggle_visibility),
            )
          }
        },
        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("cloudflare_api_token_input"),
      )

      ExternalKeyPortalLink(
        label = "Get Cloudflare Token",
        portalUrl = "https://dash.cloudflare.com/profile/api-tokens",
        testTag = "get_cloudflare_token_link",
        onOpenPortal = { url ->
          runCatching {
            context.startActivity(
              Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
            )
          }
        },
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onSaveCredentials,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.weight(1f).testTag("save_cloudflare_button"),
        ) {
          Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Save", maxLines = 1)
        }
        Button(
          onClick = onTestConnection,
          enabled = !isTesting,
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
          modifier = Modifier.weight(1f).testTag("test_cloudflare_connection_button"),
        ) {
          if (isTesting) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.dp,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Testing…", color = Color.White, maxLines = 1)
          } else {
            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Verify Token", color = Color.White, maxLines = 1)
          }
        }
      }

      if (report != null) {
        Text(
          text = report.message,
          style = MaterialTheme.typography.bodySmall,
          color = healthColor,
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Strict Free-Only Image Mode", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = "Only use free Pollinations, Cloudflare Workers AI, and on-device Studio engines",
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedText,
          )
        }
        Switch(
          checked = strictFreeImageOnly,
          onCheckedChange = onStrictFreeImageOnlyChange,
          modifier = Modifier.testTag("strict_free_image_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Allow Paid Gemini Image Fallback", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = "Permit paid Gemini Image Studio / proxy quota when free providers cannot satisfy an edit",
            style = MaterialTheme.typography.labelSmall,
            color = colors.mutedText,
          )
        }
        Switch(
          checked = allowPaidImageFallbackApproved,
          onCheckedChange = onAllowPaidImageFallbackApprovedChange,
          modifier = Modifier.testTag("allow_paid_image_fallback_switch"),
        )
      }
    }
  }
}

@Composable
private fun ExternalKeyPortalLink(
  label: String,
  portalUrl: String,
  testTag: String,
  onOpenPortal: (String) -> Unit,
) {
  Row(
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .clickable { onOpenPortal(portalUrl) }
        .padding(horizontal = 4.dp, vertical = 6.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      text = label,
      color = NeonCyan,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Medium,
    )
    Icon(
      imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
      contentDescription = label,
      tint = NeonCyan,
      modifier = Modifier.size(16.dp),
    )
  }
}
