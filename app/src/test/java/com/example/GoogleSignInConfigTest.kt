package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.KeystoreCryptoManager
import com.example.data.auth.GoogleAuthGateway
import com.example.domain.auth.AuthUserSession
import com.example.domain.auth.GoogleSignInOutcome
import com.example.domain.auth.OptionalAuthGateway
import com.example.domain.model.AppSettings
import com.example.domain.repository.SettingsRepository
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MousomiTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleSignInConfigTest {

  @get:Rule(order = 0) val testTimeout = MainThreadTimeoutRule(30)
  @get:Rule val composeRule = createComposeRule()

  private class FakeSettingsRepo(initial: AppSettings = AppSettings()) : SettingsRepository {
    private val flow = MutableStateFlow(initial)
    override fun observeSettings() = flow
    override suspend fun getSettingsSnapshot() = flow.value
    override suspend fun saveSettings(settings: AppSettings) {
      flow.value = settings
    }
  }

  @Test
  fun `GoogleAuthGateway checks configured client ID, supports guest mode, and signs out cleanly`() =
    runBlocking {
      val baseContext = ApplicationProvider.getApplicationContext<Context>()
      val context =
        object : ContextWrapper(baseContext) {
          override fun getSystemService(name: String): Any? =
            if (name == Context.CREDENTIAL_SERVICE) null else super.getSystemService(name)
        }
      val settingsRepo = FakeSettingsRepo(AppSettings(googleWebClientId = ""))
      val gateway = GoogleAuthGateway(context, settingsRepo, KeystoreCryptoManager())

      assertFalse(gateway.isGoogleSignInConfigured())
      val notice = gateway.googleSignInConfigurationMessage()
      assertNotNull(notice)
      assertTrue(notice!!.contains("Guest", ignoreCase = true) || notice.contains("without signing in", ignoreCase = true))

      val activity = Robolectric.buildActivity(Activity::class.java).create().get()
      val outcome = gateway.signInWithGoogle(activity)
      assertTrue(outcome is GoogleSignInOutcome.Error)

      gateway.enterGuestMode()
      assertTrue(gateway.getCurrentSession().isGuest)
      assertTrue(gateway.attemptSilentSignIn())

      var hookCalled = false
      gateway.registerBeforeSignOutHook { hookCalled = true }
      gateway.signOut()
      assertTrue(hookCalled)
      assertFalse(gateway.getCurrentSession().isGuest)
      assertFalse(gateway.getCurrentSession().isSignedIn)
    }

  @Test
  fun `GoogleAuthGateway reports configured when googleWebClientId is supplied in settings`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val settingsRepo = FakeSettingsRepo(AppSettings(googleWebClientId = "1234567890-test.apps.googleusercontent.com"))
    val gateway = GoogleAuthGateway(context, settingsRepo, KeystoreCryptoManager())

    assertTrue(gateway.isGoogleSignInConfigured())
  }

  @Test
  fun `AuthScreen displays configuration notice when Google Sign-In is not configured`() {
    val unconfiguredGateway =
      object : OptionalAuthGateway {
        private val flow = MutableStateFlow(AuthUserSession())
        override fun isGoogleSignInConfigured(): Boolean = false
        override fun googleSignInConfigurationMessage(): String =
          "Google Sign-In requires an OAuth Web Client ID in Settings, or tap Continue without signing in for full offline local storage."
        override fun observeSession() = flow
        override fun getCurrentSession() = flow.value
        override suspend fun signOut() {
          flow.value = AuthUserSession()
        }
      }

    composeRule.setContent {
      MousomiTheme(themeMode = AppThemeMode.DARK) {
        AuthScreen(authGateway = unconfiguredGateway, onAuthSuccess = {})
      }
    }

    composeRule.onNodeWithTag("auth_google_config_notice").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("continue_without_sign_in_button").performScrollTo().assertIsDisplayed()
  }
}
