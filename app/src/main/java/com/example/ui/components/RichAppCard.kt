package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Shop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.SubcomposeAsyncImage
import com.example.domain.model.RichLinkKind
import com.example.domain.model.RichLinkMetadata
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LiquidGlassDark
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen

@Composable
fun RichAppCardsGroup(
  cards: List<RichLinkMetadata>,
  modifier: Modifier = Modifier,
) {
  if (cards.isEmpty()) return
  Column(
    modifier = modifier.fillMaxWidth().testTag("rich_app_cards_group"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    cards.forEach { card ->
      RichAppCard(card = card)
    }
  }
}

@Composable
fun RichAppCard(
  card: RichLinkMetadata,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val colors = LocalMousomiColors.current
  var confirmOpen by remember { mutableStateOf(false) }

  val installedIconBitmap =
    remember(card.packageName) {
      card.packageName?.let { pkg ->
        runCatching {
          context.packageManager.getApplicationIcon(pkg).toBitmap(width = 128, height = 128).asImageBitmap()
        }.getOrNull()
      }
    }

  val accentColor =
    when (card.kind) {
      RichLinkKind.GOOGLE_MAPS -> Color(0xFF34A853)
      RichLinkKind.PLAY_STORE -> NeonGreen
      RichLinkKind.YOUTUBE -> Color(0xFFFF0000)
      RichLinkKind.FACEBOOK -> Color(0xFF1877F2)
      RichLinkKind.INSTAGRAM -> Color(0xFFE1306C)
      RichLinkKind.WHATSAPP -> Color(0xFF25D366)
      RichLinkKind.ANDROID_APP -> NeonCyan
      RichLinkKind.WEBSITE -> ElectricBlue
    }

  val faviconDomain =
    card.domain?.takeIf { it.isNotBlank() }
      ?: when (card.kind) {
        RichLinkKind.GOOGLE_MAPS -> "maps.google.com"
        RichLinkKind.PLAY_STORE -> "play.google.com"
        RichLinkKind.YOUTUBE -> "youtube.com"
        RichLinkKind.FACEBOOK -> "facebook.com"
        RichLinkKind.INSTAGRAM -> "instagram.com"
        RichLinkKind.WHATSAPP -> "whatsapp.com"
        RichLinkKind.ANDROID_APP, RichLinkKind.WEBSITE -> null
      }

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (colors.isDark) LiquidGlassDark else MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    modifier = modifier.fillMaxWidth().testTag("rich_app_card_${card.kind.name}"),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(accentColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        when {
          installedIconBitmap != null -> {
            Image(
              bitmap = installedIconBitmap,
              contentDescription = card.title,
              modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)),
            )
          }
          !faviconDomain.isNullOrBlank() -> {
            SubcomposeAsyncImage(
              model = "https://www.google.com/s2/favicons?domain=$faviconDomain&sz=128",
              contentDescription = card.title,
              contentScale = ContentScale.Crop,
              modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
              error = {
                OfficialConnectorLogoBadge(kind = card.kind, accentColor = accentColor, title = card.title)
              },
              loading = {
                OfficialConnectorLogoBadge(kind = card.kind, accentColor = accentColor, title = card.title)
              },
            )
          }
          else -> {
            OfficialConnectorLogoBadge(kind = card.kind, accentColor = accentColor, title = card.title)
          }
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = card.title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = card.subtitle,
          color = colors.mutedText,
          style = MaterialTheme.typography.labelSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            if (card.supportsAccessibilityAutomation) "${card.kind.label} • Connected Service"
            else card.kind.label,
          color = accentColor,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Medium,
        )
      }

      Surface(
        onClick = { confirmOpen = true },
        shape = CircleShape,
        color = accentColor.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("rich_card_open_${card.kind.name}"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = card.actionLabel,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
          )
          Spacer(modifier = Modifier.width(5.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
  }

  if (confirmOpen) {
    AlertDialog(
      onDismissRequest = { confirmOpen = false },
      title = { Text("Open ${card.title}?") },
      text = {
        Text("Mousomi AI will open:\n${card.url}")
      },
      confirmButton = {
        Button(
          onClick = {
            confirmOpen = false
            runCatching {
              val pm = context.packageManager
              if (card.kind == RichLinkKind.PLAY_STORE) {
                val parsed = Uri.parse(card.url)
                val id = parsed.getQueryParameter("id")
                val q = parsed.getQueryParameter("q")
                val marketUri =
                  when {
                    !id.isNullOrBlank() -> Uri.parse("market://details?id=${Uri.encode(id)}")
                    !q.isNullOrBlank() -> Uri.parse("market://search?q=${Uri.encode(q)}&c=apps")
                    else -> null
                  }
                if (marketUri != null) {
                  val marketIntent =
                    Intent(Intent.ACTION_VIEW, marketUri).apply {
                      setPackage("com.android.vending")
                      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                  if (marketIntent.resolveActivity(pm) != null) {
                    context.startActivity(marketIntent)
                    return@runCatching
                  }
                }
              }

              val intent =
                Intent(Intent.ACTION_VIEW, Uri.parse(card.url)).apply {
                  if (!card.packageName.isNullOrBlank() && card.isInstalledApp) {
                    setPackage(card.packageName)
                  }
                  addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
              if (intent.resolveActivity(pm) != null) {
                context.startActivity(intent)
              } else {
                context.startActivity(
                  Intent(Intent.ACTION_VIEW, Uri.parse(card.url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  }
                )
              }
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = accentColor),
        ) {
          Text("Open", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmOpen = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun OfficialConnectorLogoBadge(
  kind: RichLinkKind,
  accentColor: Color,
  title: String,
) {
  when (kind) {
    RichLinkKind.YOUTUBE -> {
      Box(
        modifier =
          Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFFFF0000)),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(modifier = Modifier.size(16.dp)) {
          val path =
            Path().apply {
              moveTo(size.width * 0.25f, size.height * 0.16f)
              lineTo(size.width * 0.85f, size.height * 0.50f)
              lineTo(size.width * 0.25f, size.height * 0.84f)
              close()
            }
          drawPath(path = path, color = Color.White)
        }
      }
    }
    RichLinkKind.FACEBOOK -> {
      Box(
        modifier =
          Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFF1877F2)),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "f",
          color = Color.White,
          fontSize = 20.sp,
          fontWeight = FontWeight.ExtraBold,
        )
      }
    }
    RichLinkKind.INSTAGRAM -> {
      Box(
        modifier =
          Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
              Brush.linearGradient(
                colors = listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF))
              )
            ),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(modifier = Modifier.size(20.dp)) {
          drawRoundRect(
            color = Color.White,
            style = Stroke(width = 2.4f),
            cornerRadius = CornerRadius(6f, 6f),
          )
          drawCircle(
            color = Color.White,
            radius = size.minDimension * 0.22f,
            style = Stroke(width = 2.4f),
          )
          drawCircle(
            color = Color.White,
            radius = 2.2f,
            center = Offset(size.width * 0.78f, size.height * 0.24f),
          )
        }
      }
    }
    RichLinkKind.GOOGLE_MAPS -> {
      Box(
        modifier =
          Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFF1E293B)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Place,
          contentDescription = title,
          tint = Color(0xFF34A853),
          modifier = Modifier.size(24.dp),
        )
      }
    }
    RichLinkKind.PLAY_STORE -> {
      Box(
        modifier =
          Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
              Brush.linearGradient(
                colors = listOf(Color(0xFF00D2FF), Color(0xFF34A853), Color(0xFFFBBC05))
              )
            ),
        contentAlignment = Alignment.Center,
      ) {
        Canvas(modifier = Modifier.size(16.dp)) {
          val path =
            Path().apply {
              moveTo(size.width * 0.18f, size.height * 0.12f)
              lineTo(size.width * 0.88f, size.height * 0.50f)
              lineTo(size.width * 0.18f, size.height * 0.88f)
              close()
            }
          drawPath(path = path, color = Color.White)
        }
      }
    }
    RichLinkKind.WHATSAPP -> {
      Box(
        modifier =
          Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFF25D366)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Forum,
          contentDescription = title,
          tint = Color.White,
          modifier = Modifier.size(20.dp),
        )
      }
    }
    RichLinkKind.ANDROID_APP -> {
      Icon(
        imageVector = Icons.Outlined.Android,
        contentDescription = title,
        tint = accentColor,
        modifier = Modifier.size(24.dp),
      )
    }
    RichLinkKind.WEBSITE -> {
      Icon(
        imageVector = Icons.Outlined.Language,
        contentDescription = title,
        tint = accentColor,
        modifier = Modifier.size(24.dp),
      )
    }
  }
}
