package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.security.BiometricVaultManager
import com.example.core.security.VaultCredentialEntry
import com.example.ui.components.geminiBackgroundGlow
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordVaultScreen(
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val colors = LocalMousomiColors.current
  val vaultManager = remember(context) { BiometricVaultManager(context.applicationContext) }
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var isUnlocked by remember { mutableStateOf(false) }
  var entries by remember { mutableStateOf<List<VaultCredentialEntry>>(emptyList()) }
  var searchQuery by remember { mutableStateOf("") }
  var revealedIds by remember { mutableStateOf(setOf<String>()) }
  var showAddDialog by remember { mutableStateOf(false) }
  var authErrorMessage by remember { mutableStateOf<String?>(null) }

  val filteredEntries =
    remember(entries, searchQuery) {
      val q = searchQuery.trim()
      if (q.isEmpty()) entries
      else {
        entries.filter {
          it.label.contains(q, ignoreCase = true) ||
            it.username.contains(q, ignoreCase = true) ||
            it.url.contains(q, ignoreCase = true)
        }
      }
    }

  val triggerUnlock = {
    authErrorMessage = null
    vaultManager.authenticate(
      activity = context as? Activity,
      onSuccess = {
        entries = vaultManager.loadEntries()
        isUnlocked = true
      },
      onError = { err ->
        authErrorMessage = err
      },
    )
  }

  Box(modifier = Modifier.fillMaxSize().geminiBackgroundGlow()) {
    Scaffold(
      containerColor = Color.Transparent,
      contentWindowInsets = WindowInsets.navigationBars,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
          colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
          navigationIcon = {
            IconButton(
              onClick = onBack,
              modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("vault_back_button"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
          },
          title = {
            Column {
              Text(
                text = "Password & Secrets Vault",
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  if (isUnlocked) "Unlocked • AES-256-GCM Encrypted"
                  else "Biometric & Device-PIN Protected",
                style = MaterialTheme.typography.labelSmall,
                color = if (isUnlocked) NeonGreen else NeonCyan,
              )
            }
          },
          actions = {
            if (isUnlocked) {
              IconButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("vault_add_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add credential", tint = NeonCyan)
              }
              IconButton(
                onClick = {
                  isUnlocked = false
                  revealedIds = emptySet()
                  entries = emptyList()
                },
                modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("vault_lock_button"),
              ) {
                Icon(Icons.Outlined.Lock, contentDescription = "Lock vault", tint = WarmAmber)
              }
            }
          },
        )
      },
    ) { innerPadding ->
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .widthIn(max = 680.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!isUnlocked) {
          Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Surface(
                shape = CircleShape,
                color = ElectricBlue.copy(alpha = 0.20f),
                modifier = Modifier.size(64.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = "Biometric Vault Lock",
                    tint = NeonCyan,
                    modifier = Modifier.size(34.dp),
                  )
                }
              }
              Text(
                text = "Your Private Vault is Locked",
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
              )
              Text(
                text = "Credentials stay encrypted on-device with Android Keystore AES-256-GCM and never leave your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
              )
              if (!authErrorMessage.isNullOrBlank()) {
                Text(
                  text = authErrorMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = WarmAmber,
                )
              }
              Button(
                onClick = triggerUnlock,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("vault_unlock_button"),
              ) {
                Icon(Icons.Outlined.LockOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Unlock with Biometrics / Device Lock", color = Color.White)
              }
            }
          }
        } else {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search saved accounts…") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("vault_search_input"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${filteredEntries.size} encrypted item(s)",
              style = MaterialTheme.typography.labelMedium,
              color = colors.mutedText,
            )
            OutlinedButton(
              onClick = { showAddDialog = true },
              modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("vault_add_inline_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Add Credential")
            }
          }

          if (filteredEntries.isEmpty()) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "No saved entries yet. Tap Add Credential to store logins or private keys securely.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.mutedText,
                modifier = Modifier.padding(18.dp),
              )
            }
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f).fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(filteredEntries, key = { it.id }) { entry ->
                val isRevealed = entry.id in revealedIds
                Surface(
                  shape = RoundedCornerShape(16.dp),
                  color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                  modifier = Modifier.fillMaxWidth().testTag("vault_entry_${entry.id}"),
                ) {
                  Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = entry.label,
                          style = MaterialTheme.typography.titleMedium,
                          fontWeight = FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        if (entry.username.isNotBlank()) {
                          Text(
                            text = entry.username,
                            style = MaterialTheme.typography.bodySmall,
                            color = NeonCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                        if (entry.url.isNotBlank()) {
                          Text(
                            text = entry.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                          onClick = {
                            revealedIds =
                              if (isRevealed) revealedIds - entry.id
                              else revealedIds + entry.id
                          },
                          modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("vault_reveal_${entry.id}"),
                        ) {
                          Icon(
                            imageVector = if (isRevealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (isRevealed) "Hide password" else "Reveal password",
                          )
                        }
                        IconButton(
                          onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Vault secret", entry.secret))
                            scope.launch { snackbarHostState.showSnackbar("Secret copied to clipboard") }
                          },
                          modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("vault_copy_${entry.id}"),
                        ) {
                          Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy secret", tint = NeonCyan)
                        }
                        IconButton(
                          onClick = {
                            entries = vaultManager.deleteEntry(entry.id)
                            revealedIds = revealedIds - entry.id
                          },
                          modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("vault_delete_${entry.id}"),
                        ) {
                          Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete credential", tint = Color(0xFFFCA5A5))
                        }
                      }
                    }

                    Text(
                      text = if (isRevealed) entry.secret else "•".repeat(entry.secret.length.coerceIn(8, 16)),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                    )
                    if (entry.notes.isNotBlank()) {
                      Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedText,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    if (showAddDialog) {
      AddVaultEntryDialog(
        onSave = { newEntry ->
          entries = vaultManager.upsertEntry(newEntry)
          showAddDialog = false
          scope.launch { snackbarHostState.showSnackbar("Saved encrypted credential") }
        },
        onDismiss = { showAddDialog = false },
      )
    }
  }
}

@Composable
private fun AddVaultEntryDialog(
  onSave: (VaultCredentialEntry) -> Unit,
  onDismiss: () -> Unit,
) {
  var label by remember { mutableStateOf("") }
  var username by remember { mutableStateOf("") }
  var secret by remember { mutableStateOf("") }
  var url by remember { mutableStateOf("") }
  var notes by remember { mutableStateOf("") }
  var showSecret by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Vault Credential") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = label,
          onValueChange = { label = it },
          label = { Text("Service or Title *") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("vault_label_input"),
        )
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text("Username / Email") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("vault_username_input"),
        )
        OutlinedTextField(
          value = secret,
          onValueChange = { secret = it },
          label = { Text("Password or Token *") },
          singleLine = true,
          visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(
              onClick = { showSecret = !showSecret },
              modifier = Modifier.defaultMinSize(48.dp, 48.dp),
            ) {
              Icon(
                imageVector = if (showSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = "Toggle password visibility",
              )
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("vault_secret_input"),
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("Website URL (optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("vault_url_input"),
        )
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("Notes (optional)") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (label.isNotBlank() && secret.isNotBlank()) {
            onSave(
              VaultCredentialEntry(
                label = label.trim(),
                username = username.trim(),
                secret = secret,
                url = url.trim(),
                notes = notes.trim(),
              )
            )
          }
        },
        enabled = label.isNotBlank() && secret.isNotBlank(),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("vault_save_button"),
      ) {
        Text("Save Encrypted")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
        Text("Cancel")
      }
    },
  )
}
