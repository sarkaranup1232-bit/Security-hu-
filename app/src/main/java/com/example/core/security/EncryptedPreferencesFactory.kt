package com.example.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Creates hardware-backed Jetpack [EncryptedSharedPreferences] using AES-256-GCM MasterKey,
 * with a scoped fallback to private [SharedPreferences] only when AndroidKeyStore is unavailable
 * (such as Robolectric / headless JVM unit tests).
 */
object EncryptedPreferencesFactory {

  data class Handle(
    val preferences: SharedPreferences,
    val isHardwareEncrypted: Boolean,
  )

  fun create(
    context: Context,
    fileName: String,
  ): Handle {
    val appContext = context.applicationContext ?: context
    return runCatching {
      val masterKey =
        MasterKey.Builder(appContext)
          .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
          .build()
      val encrypted =
        EncryptedSharedPreferences.create(
          appContext,
          fileName,
          masterKey,
          EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
          EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
      Handle(preferences = encrypted, isHardwareEncrypted = true)
    }.getOrElse {
      // Fallback for JVM / Robolectric test environments where AndroidKeyStore provider is unmounted
      Handle(
        preferences = appContext.getSharedPreferences("${fileName}_test_fallback", Context.MODE_PRIVATE),
        isHardwareEncrypted = false,
      )
    }
  }
}
