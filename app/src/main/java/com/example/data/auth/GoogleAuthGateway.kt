package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.security.KeystoreCryptoManager
import com.example.domain.auth.AuthUserSession
import com.example.domain.auth.EntitlementTier
import com.example.domain.auth.GoogleSignInOutcome
import com.example.domain.auth.OptionalAuthGateway
import com.example.domain.repository.SettingsRepository
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject

private val Context.localAuthDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "mousomi_local_auth")

/**
 * 100% Firebase-free Google Sign-In + Local Session Gateway.
 * Uses Jetpack Credential Manager for Google Identity and persists verified profile metadata
 * locally using Keystore-encrypted DataStore so users can always work offline or in Guest Mode.
 */
@Singleton
class GoogleAuthGateway @Inject constructor(
  @ApplicationContext private val context: Context,
  private val settingsRepository: SettingsRepository,
  private val cryptoManager: KeystoreCryptoManager,
) : OptionalAuthGateway {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val sessionFlow = MutableStateFlow(AuthUserSession())
  private val beforeSignOutHooks = CopyOnWriteArrayList<() -> Unit>()

  @Volatile private var cachedWebClientId: String = ""

  private object Keys {
    val SAVED_SESSION_JSON = stringPreferencesKey("saved_session_json")
  }

  init {
    scope.launch {
      settingsRepository.observeSettings().collect { settings ->
        cachedWebClientId = settings.googleWebClientId.trim()
      }
    }
    scope.launch {
      loadPersistedSession()?.let { restored ->
        sessionFlow.value = restored
      }
    }
  }

  override fun isGoogleSignInConfigured(): Boolean =
    resolveWebClientIdSync().isNotBlank()

  override fun googleSignInConfigurationMessage(): String? {
    if (isGoogleSignInConfigured()) return null
    return "Google Sign-In requires an OAuth Web Client ID in Settings, or tap Continue without signing in for full offline local storage."
  }

  override fun observeSession(): Flow<AuthUserSession> = sessionFlow.asStateFlow()

  override fun getCurrentSession(): AuthUserSession = sessionFlow.value

  override fun registerBeforeSignOutHook(hook: () -> Unit) {
    if (!beforeSignOutHooks.contains(hook)) {
      beforeSignOutHooks.add(hook)
    }
  }

  override suspend fun attemptSilentSignIn(): Boolean {
    loadPersistedSession()?.let { restored ->
      sessionFlow.value = restored
      if (restored.isSignedIn || restored.isGuest) return true
    }

    val webClientId = resolveWebClientIdAsync()
    if (webClientId.isBlank()) return false

    return runCatching {
      val credentialManager = CredentialManager.create(context)
      val googleIdOption =
        GetGoogleIdOption.Builder()
          .setFilterByAuthorizedAccounts(true)
          .setServerClientId(webClientId)
          .setAutoSelectEnabled(true)
          .build()
      val request =
        GetCredentialRequest.Builder()
          .addCredentialOption(googleIdOption)
          .build()
      val response = credentialManager.getCredential(context = context, request = request)
      val session = extractSessionFromCredential(response.credential) ?: return false
      persistSession(session)
      sessionFlow.value = session
      true
    }.getOrDefault(false)
  }

  override suspend fun signInWithGoogle(activity: Activity): GoogleSignInOutcome {
    val webClientId = resolveWebClientIdAsync()
    if (webClientId.isBlank()) {
      return GoogleSignInOutcome.Error(
        googleSignInConfigurationMessage()
          ?: "Google OAuth Web Client ID is not configured."
      )
    }

    return try {
      val credentialManager = CredentialManager.create(activity)
      val signInOption =
        GetSignInWithGoogleOption.Builder(webClientId)
          .build()
      val request =
        GetCredentialRequest.Builder()
          .addCredentialOption(signInOption)
          .build()
      val response = credentialManager.getCredential(context = activity, request = request)
      val session =
        extractSessionFromCredential(response.credential)
          ?: return GoogleSignInOutcome.Error("Unable to read Google account token.")
      persistSession(session)
      sessionFlow.value = session
      GoogleSignInOutcome.Success(session)
    } catch (_: GetCredentialCancellationException) {
      GoogleSignInOutcome.Cancelled
    } catch (_: NoCredentialException) {
      GoogleSignInOutcome.Error(
        "No Google account available on this device, or you can continue without signing in."
      )
    } catch (e: GetCredentialException) {
      val msg = e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
        ?: "Google Sign-In could not be completed."
      GoogleSignInOutcome.Error(msg)
    } catch (t: Throwable) {
      GoogleSignInOutcome.Error(
        t.localizedMessage?.takeIf { it.isNotBlank() } ?: "Google Sign-In failed."
      )
    }
  }

  override suspend fun enterGuestMode() {
    val guest =
      AuthUserSession(
        uid = "guest_local",
        isSignedIn = false,
        isGuest = true,
        displayName = "Guest User",
        email = null,
        entitlementTier = EntitlementTier.LOCAL_BYOK,
      )
    persistSession(guest)
    sessionFlow.value = guest
  }

  override suspend fun signOut() {
    beforeSignOutHooks.forEach { hook -> runCatching { hook() } }
    runCatching {
      CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }
    context.localAuthDataStore.edit { prefs -> prefs.remove(Keys.SAVED_SESSION_JSON) }
    sessionFlow.value = AuthUserSession()
  }

  private suspend fun resolveWebClientIdAsync(): String {
    val fromSettings =
      runCatching { settingsRepository.getSettingsSnapshot().googleWebClientId.trim() }
        .getOrDefault("")
    if (fromSettings.isNotBlank()) {
      cachedWebClientId = fromSettings
      return fromSettings
    }
    return resolveResourceWebClientId()
  }

  private fun resolveWebClientIdSync(): String {
    val cached = cachedWebClientId
    if (cached.isNotBlank()) return cached
    val immediateState =
      (settingsRepository.observeSettings() as? kotlinx.coroutines.flow.StateFlow<*>)?.value
        as? com.example.domain.model.AppSettings
    val immediateId = immediateState?.googleWebClientId?.trim().orEmpty()
    if (immediateId.isNotBlank()) {
      cachedWebClientId = immediateId
      return immediateId
    }
    return resolveResourceWebClientId()
  }

  private fun resolveResourceWebClientId(): String {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return ""
    return runCatching { context.getString(resId).trim() }
      .getOrDefault("")
      .takeIf { it.isNotBlank() && !it.contains("placeholder", ignoreCase = true) }
      .orEmpty()
  }

  private fun extractSessionFromCredential(credential: androidx.credentials.Credential): AuthUserSession? {
    if (credential !is CustomCredential ||
      credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
      return null
    }
    val googleCred = runCatching { GoogleIdTokenCredential.createFrom(credential.data) }.getOrNull()
      ?: return null
    val claims = decodeJwtPayload(googleCred.idToken)
    val sub = claims?.optString("sub").orEmpty().ifBlank {
      googleCred.id.ifBlank { "google_user" }
    }
    val email = googleCred.id.takeIf { it.contains("@") }
      ?: claims?.optString("email")?.takeIf { it.isNotBlank() }
    val displayName = googleCred.displayName?.takeIf { it.isNotBlank() }
      ?: claims?.optString("name")?.takeIf { it.isNotBlank() }
      ?: email?.substringBefore("@")
      ?: "Mousomi User"
    val familyName = googleCred.familyName?.takeIf { it.isNotBlank() }
      ?: claims?.optString("family_name")?.takeIf { it.isNotBlank() }
    val photoUrl = googleCred.profilePictureUri?.toString()
      ?: claims?.optString("picture")?.takeIf { it.isNotBlank() }
    return AuthUserSession(
      uid = sub,
      isSignedIn = true,
      isGuest = false,
      displayName = displayName,
      familyName = familyName,
      email = email,
      photoUrl = photoUrl,
      entitlementTier = EntitlementTier.LOCAL_BYOK,
    )
  }

  private fun decodeJwtPayload(idToken: String): JSONObject? {
    val parts = idToken.split('.')
    if (parts.size < 2) return null
    return runCatching {
      val decoded = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
      JSONObject(String(decoded, StandardCharsets.UTF_8))
    }.getOrNull()
  }

  private suspend fun persistSession(session: AuthUserSession) {
    val obj = JSONObject().apply {
      put("uid", session.uid)
      put("isSignedIn", session.isSignedIn)
      put("isGuest", session.isGuest)
      put("displayName", session.displayName)
      put("familyName", session.familyName.orEmpty())
      put("email", session.email.orEmpty())
      put("photoUrl", session.photoUrl.orEmpty())
    }
    val encrypted = cryptoManager.encryptIfSupported(obj.toString())
    context.localAuthDataStore.edit { prefs ->
      prefs[Keys.SAVED_SESSION_JSON] = encrypted
    }
  }

  private suspend fun loadPersistedSession(): AuthUserSession? {
    val raw = context.localAuthDataStore.data.first()[Keys.SAVED_SESSION_JSON] ?: return null
    val decrypted = cryptoManager.decryptIfEncrypted(raw)
    if (decrypted.isBlank()) return null
    return runCatching {
      val obj = JSONObject(decrypted)
      val isSignedIn = obj.optBoolean("isSignedIn", false)
      val isGuest = obj.optBoolean("isGuest", false)
      if (!isSignedIn && !isGuest) return null
      AuthUserSession(
        uid = obj.optString("uid", ""),
        isSignedIn = isSignedIn,
        isGuest = isGuest,
        displayName = obj.optString("displayName", "Mousomi User").ifBlank { "Mousomi User" },
        familyName = obj.optString("familyName", "").ifBlank { null },
        email = obj.optString("email", "").ifBlank { null },
        photoUrl = obj.optString("photoUrl", "").ifBlank { null },
        entitlementTier = EntitlementTier.LOCAL_BYOK,
      )
    }.getOrNull()
  }
}
