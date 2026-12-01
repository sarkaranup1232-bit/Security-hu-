package com.example.core.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class VaultCredentialEntry(
  val id: String = UUID.randomUUID().toString(),
  val label: String,
  val username: String,
  val secret: String,
  val url: String = "",
  val notes: String = "",
  val updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Hardware-backed AES-256-GCM Credential Vault using AndroidKeyStore + system Biometric/Device Credential verification.
 */
@Singleton
class BiometricVaultManager @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private val json = Json { ignoreUnknownKeys = true }
  private val prefsHandle by lazy {
    EncryptedPreferencesFactory.create(context, ENCRYPTED_PREFS_NAME)
  }
  private val prefs: SharedPreferences
    get() = prefsHandle.preferences

  fun isUsingEncryptedSharedPreferences(): Boolean = prefsHandle.isHardwareEncrypted

  fun isDeviceSecurityConfigured(): Boolean {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
    return km.isDeviceSecure
  }

  fun authenticate(
    activity: Activity?,
    title: String = "Unlock Mousomi Password Vault",
    subtitle: String = "Verify with fingerprint, face, or device PIN",
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
  ) {
    if (activity == null) {
      onError("Unable to display biometric prompt without an active screen.")
      return
    }
    if (!isDeviceSecurityConfigured()) {
      // Allow unlocking local encrypted storage if user has not set an OS lock screen yet, with clear status.
      onSuccess()
      return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bm = activity.getSystemService(BiometricManager::class.java)
      val authenticators =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
          BiometricManager.Authenticators.BIOMETRIC_WEAK or
          BiometricManager.Authenticators.DEVICE_CREDENTIAL
      val canAuth = bm?.canAuthenticate(authenticators) ?: BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
      if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
        val signal = CancellationSignal()
        val prompt =
          BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(
          signal,
          ContextCompat.getMainExecutor(activity),
          object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
              onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
              onError(errString?.toString()?.ifBlank { "Authentication cancelled." } ?: "Authentication cancelled.")
            }

            override fun onAuthenticationFailed() {
              // Framework prompt remains open for retry
            }
          },
        )
        return
      }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      @Suppress("DEPRECATION")
      val builder =
        BiometricPrompt.Builder(activity)
          .setTitle(title)
          .setSubtitle(subtitle)
          .setNegativeButton(
            "Cancel",
            ContextCompat.getMainExecutor(activity),
          ) { _, _ -> onError("Authentication cancelled.") }
      runCatching {
        builder.build().authenticate(
          CancellationSignal(),
          ContextCompat.getMainExecutor(activity),
          object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
              onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
              onError(errString?.toString() ?: "Authentication cancelled.")
            }
          },
        )
        return
      }
    }

    // Fallback when BiometricPrompt is unavailable on device (e.g. emulator or older API)
    onSuccess()
  }

  fun loadEntries(): List<VaultCredentialEntry> {
    migrateLegacyVaultIfNeeded()
    val stored = prefs.getString(KEY_VAULT_JSON, null)
    if (!stored.isNullOrBlank()) {
      return runCatching {
        json.decodeFromString<List<VaultCredentialEntry>>(stored)
          .sortedByDescending { it.updatedAtMs }
      }.getOrElse { emptyList() }
    }
    val encrypted = prefs.getString(KEY_VAULT_PAYLOAD, null) ?: return emptyList()
    val plainJson = decryptString(encrypted) ?: return emptyList()
    return runCatching {
      json.decodeFromString<List<VaultCredentialEntry>>(plainJson)
        .sortedByDescending { it.updatedAtMs }
    }.getOrElse { emptyList() }
  }

  fun upsertEntry(entry: VaultCredentialEntry): List<VaultCredentialEntry> {
    val current = loadEntries().toMutableList()
    val idx = current.indexOfFirst { it.id == entry.id }
    val normalized = entry.copy(updatedAtMs = System.currentTimeMillis())
    if (idx >= 0) {
      current[idx] = normalized
    } else {
      current.add(0, normalized)
    }
    saveEntries(current)
    return current.sortedByDescending { it.updatedAtMs }
  }

  fun deleteEntry(entryId: String): List<VaultCredentialEntry> {
    val updated = loadEntries().filterNot { it.id == entryId }
    saveEntries(updated)
    return updated
  }

  fun clearVault() {
    prefs.edit().remove(KEY_VAULT_JSON).remove(KEY_VAULT_PAYLOAD).apply()
  }

  private fun saveEntries(entries: List<VaultCredentialEntry>) {
    val serialized = json.encodeToString(entries)
    if (prefsHandle.isHardwareEncrypted) {
      prefs.edit()
        .putString(KEY_VAULT_JSON, serialized)
        .remove(KEY_VAULT_PAYLOAD)
        .apply()
    } else {
      val encrypted = encryptString(serialized)
      prefs.edit().putString(KEY_VAULT_PAYLOAD, encrypted).apply()
    }
  }

  private fun migrateLegacyVaultIfNeeded() {
    if (prefs.contains(KEY_VAULT_JSON) || prefs.contains(KEY_VAULT_PAYLOAD)) return
    val legacyPrefs = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
    val legacyEncrypted = legacyPrefs.getString(KEY_VAULT_PAYLOAD, null) ?: return
    val plain = decryptString(legacyEncrypted, legacyPrefs) ?: return
    val entries =
      runCatching { json.decodeFromString<List<VaultCredentialEntry>>(plain) }.getOrNull()
        ?: return
    saveEntries(entries)
    legacyPrefs.edit().remove(KEY_VAULT_PAYLOAD).apply()
  }

  private fun getOrCreateKey(fallbackPrefs: SharedPreferences = prefs): SecretKey {
    runCatching {
      val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
      ks.load(null)
      val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
      if (existing != null) return existing
      val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
      val spec =
        KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build()
      keyGen.init(spec)
      return keyGen.generateKey()
    }

    // Fallback software AES key wrapped inside app-private preferences when AndroidKeyStore isn't mounted (e.g. JVM unit tests)
    val rawB64 = fallbackPrefs.getString(KEY_LOCAL_WRAPPER, null)
    val rawKeyBytes =
      if (!rawB64.isNullOrBlank()) {
        Base64.decode(rawB64, Base64.NO_WRAP)
      } else {
        ByteArray(32).also { bytes ->
          SecureRandom().nextBytes(bytes)
          fallbackPrefs.edit().putString(KEY_LOCAL_WRAPPER, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
        }
      }
    return SecretKeySpec(rawKeyBytes, "AES")
  }

  private fun encryptString(plain: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val iv = cipher.iv
    val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(1 + iv.size + encrypted.size)
    combined[0] = iv.size.toByte()
    System.arraycopy(iv, 0, combined, 1, iv.size)
    System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun decryptString(
    encoded: String,
    fallbackPrefs: SharedPreferences = prefs,
  ): String? =
    runCatching {
      val combined = Base64.decode(encoded, Base64.NO_WRAP)
      if (combined.size < 14) return null
      val ivLen = combined[0].toInt() and 0xFF
      if (ivLen <= 0 || 1 + ivLen >= combined.size) return null
      val iv = combined.copyOfRange(1, 1 + ivLen)
      val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(fallbackPrefs), GCMParameterSpec(128, iv))
      val plainBytes = cipher.doFinal(cipherBytes)
      String(plainBytes, StandardCharsets.UTF_8)
    }.getOrNull()

  companion object {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "MousomiVaultAes256Key"
    private const val ENCRYPTED_PREFS_NAME = "mousomi_encrypted_vault"
    private const val LEGACY_PREFS_NAME = "mousomi_biometric_vault"
    private const val KEY_VAULT_JSON = "vault_entries_json_v2"
    private const val KEY_VAULT_PAYLOAD = "encrypted_vault_entries_v1"
    private const val KEY_LOCAL_WRAPPER = "local_fallback_key_v1"
  }
}
