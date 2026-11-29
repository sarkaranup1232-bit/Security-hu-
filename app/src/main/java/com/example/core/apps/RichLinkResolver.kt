package com.example.core.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.example.core.location.DeviceLocationSnapshot
import com.example.domain.model.RichLinkKind
import com.example.domain.model.RichLinkMetadata
import com.example.domain.model.SearchResultItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RichLinkResolver @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private val urlRegex = Regex("""https://[^\s)\]>"']+""", RegexOption.IGNORE_CASE)

  fun extractRichCards(text: String): List<RichLinkMetadata> =
    extractRichCards(
      prompt = text,
      replyText = "",
      groundedSources = emptyList(),
      locationSnapshot = null,
    )

  fun extractRichCards(
    prompt: String,
    replyText: String,
    groundedSources: List<SearchResultItem> = emptyList(),
    locationSnapshot: DeviceLocationSnapshot? = null,
  ): List<RichLinkMetadata> {
    val combined = "$prompt\n$replyText".trim()
    if (combined.isBlank() && groundedSources.isEmpty()) return emptyList()

    val cards = mutableListOf<RichLinkMetadata>()
    val seenUrls = HashSet<String>()
    val seenKinds = HashSet<RichLinkKind>()

    fun addCardIfUnique(card: RichLinkMetadata) {
      val normUrl = card.url.trim().trimEnd('/')
      if (normUrl.isNotBlank() && !seenUrls.add(normUrl)) return
      if (card.kind != RichLinkKind.WEBSITE && !seenKinds.add(card.kind)) return
      cards += card
    }

    // 1. Grounded search/maps citations first so verified live links become interactive cards
    groundedSources.take(4).forEach { source ->
      val cleanUrl = source.url.trim()
      if (cleanUrl.startsWith("https://", ignoreCase = true)) {
        buildCardFromHttpsUrl(
          rawUrl = cleanUrl,
          explicitTitle = source.title.takeIf { it.isNotBlank() },
          explicitSubtitle = source.sourceDomain.takeIf { it.isNotBlank() },
        )?.let(::addCardIfUnique)
      }
    }

    // 2. Explicit HTTPS URLs in prompt and reply text
    val foundUrls =
      urlRegex
        .findAll(combined)
        .map { it.value.trimEnd('.', ',', ';', ':') }
        .distinct()
        .take(5)
        .toList()
    foundUrls.forEach { rawUrl ->
      buildCardFromHttpsUrl(rawUrl = rawUrl)?.let(::addCardIfUnique)
    }

    // 3. Auto-detect Gemini-style Connected Service intents without false positives on casual comparisons
    val lowerPrompt = prompt.lowercase(Locale.US)
    val lowerCombined = combined.lowercase(Locale.US)
    val hasNegativeComparePrefix =
      lowerPrompt.startsWith("unlike ") || lowerCombined.contains("purely informational")

    if (!hasNegativeComparePrefix) {
      val searchQuery = extractCleanSearchSubject(prompt)

      // Google Maps
      if (RichLinkKind.GOOGLE_MAPS !in seenKinds && hasMapsIntent(lowerPrompt, lowerCombined)) {
        val encoded =
          URLEncoder.encode(
            when {
              locationSnapshot != null && locationSnapshot.formattedArea.isNotBlank() &&
                ("near me" in lowerPrompt || "nearby" in lowerPrompt) ->
                "$searchQuery ${locationSnapshot.formattedArea}".trim()
              searchQuery.isNotBlank() -> searchQuery
              locationSnapshot != null -> "${locationSnapshot.latitude},${locationSnapshot.longitude}"
              else -> "places nearby"
            },
            "UTF-8",
          )
        val mapsUrl =
          if (locationSnapshot != null && ("my location" in lowerPrompt || "where am i" in lowerPrompt)) {
            val lat = String.format(Locale.US, "%.5f", locationSnapshot.latitude)
            val lng = String.format(Locale.US, "%.5f", locationSnapshot.longitude)
            "https://www.google.com/maps/search/?api=1&query=$lat,$lng"
          } else {
            "https://www.google.com/maps/search/?api=1&query=$encoded"
          }
        val pkg = "com.google.android.apps.maps"
        val installed = isAppInstalled(pkg)
        val areaSubtitle =
          locationSnapshot?.formattedArea?.takeIf { it.isNotBlank() }
            ?: if (searchQuery.isNotBlank()) "View \"$searchQuery\" on Maps" else "Open Google Maps"
        addCardIfUnique(
          RichLinkMetadata(
            id = "rich_${UUID.randomUUID()}",
            kind = RichLinkKind.GOOGLE_MAPS,
            title = "Google Maps",
            subtitle = areaSubtitle,
            url = mapsUrl,
            packageName = if (installed) pkg else null,
            domain = "maps.google.com",
            isInstalledApp = installed,
            actionLabel = if (installed) "Open Maps" else "Open Website",
          )
        )
      }

      // YouTube
      if (RichLinkKind.YOUTUBE !in seenKinds && hasYouTubeIntent(lowerPrompt, lowerCombined)) {
        val pkg = "com.google.android.youtube"
        val installed = isAppInstalled(pkg)
        val ytUrl =
          if (searchQuery.isNotBlank() && searchQuery.length > 2) {
            "https://www.youtube.com/results?search_query=${URLEncoder.encode(searchQuery, "UTF-8")}"
          } else {
            "https://www.youtube.com"
          }
        val appLabel = resolveAppLabel(pkg) ?: "YouTube"
        addCardIfUnique(
          RichLinkMetadata(
            id = "rich_${UUID.randomUUID()}",
            kind = RichLinkKind.YOUTUBE,
            title = appLabel,
            subtitle = if (searchQuery.isNotBlank()) "Watch \"$searchQuery\" on YouTube" else "YouTube videos & channels",
            url = ytUrl,
            packageName = if (installed) pkg else null,
            domain = "youtube.com",
            isInstalledApp = installed,
            actionLabel = if (installed) "Launch $appLabel" else "Open YouTube",
          )
        )
      }

      // Google Play Store
      if (RichLinkKind.PLAY_STORE !in seenKinds && hasPlayStoreIntent(lowerPrompt, lowerCombined)) {
        val pkg = "com.android.vending"
        val installed = isAppInstalled(pkg)
        val playUrl =
          if (searchQuery.isNotBlank()) {
            "https://play.google.com/store/search?q=${URLEncoder.encode(searchQuery, "UTF-8")}&c=apps"
          } else {
            "https://play.google.com/store/apps"
          }
        addCardIfUnique(
          RichLinkMetadata(
            id = "rich_${UUID.randomUUID()}",
            kind = RichLinkKind.PLAY_STORE,
            title = "Google Play Store",
            subtitle = if (searchQuery.isNotBlank()) "Browse \"$searchQuery\" on Google Play" else "Verified Android Apps & Games",
            url = playUrl,
            packageName = if (installed) pkg else null,
            domain = "play.google.com",
            isInstalledApp = installed,
            actionLabel = if (installed) "Open Play Store" else "Open Website",
          )
        )
      }

      // Facebook
      if (RichLinkKind.FACEBOOK !in seenKinds && hasFacebookIntent(lowerPrompt, lowerCombined)) {
        val pkg =
          when {
            isAppInstalled("com.facebook.katana") -> "com.facebook.katana"
            isAppInstalled("com.facebook.lite") -> "com.facebook.lite"
            else -> null
          }
        val fbUrl =
          if (searchQuery.isNotBlank()) {
            "https://www.facebook.com/search/top?q=${URLEncoder.encode(searchQuery, "UTF-8")}"
          } else {
            "https://www.facebook.com"
          }
        addCardIfUnique(
          RichLinkMetadata(
            id = "rich_${UUID.randomUUID()}",
            kind = RichLinkKind.FACEBOOK,
            title = "Facebook",
            subtitle = if (searchQuery.isNotBlank()) "Find \"$searchQuery\" on Facebook" else "Open Facebook profile & pages",
            url = fbUrl,
            packageName = pkg,
            domain = "facebook.com",
            isInstalledApp = pkg != null,
            actionLabel = if (pkg != null) "Open Facebook" else "Open Website",
            supportsAccessibilityAutomation = true,
          )
        )
      }

      // Instagram
      if (RichLinkKind.INSTAGRAM !in seenKinds && hasInstagramIntent(lowerPrompt, lowerCombined)) {
        val pkg = "com.instagram.android"
        val installed = isAppInstalled(pkg)
        val igHandle = extractSocialHandleOrSlug(prompt)
        val igUrl =
          if (igHandle != null) "https://www.instagram.com/$igHandle/"
          else "https://www.instagram.com/"
        addCardIfUnique(
          RichLinkMetadata(
            id = "rich_${UUID.randomUUID()}",
            kind = RichLinkKind.INSTAGRAM,
            title = "Instagram",
            subtitle = if (igHandle != null) "@$igHandle on Instagram" else "Instagram profiles & reels",
            url = igUrl,
            packageName = if (installed) pkg else null,
            domain = "instagram.com",
            isInstalledApp = installed,
            actionLabel = if (installed) "Open Instagram" else "Open Website",
            supportsAccessibilityAutomation = true,
          )
        )
      }

      // WhatsApp
      if (RichLinkKind.WHATSAPP !in seenKinds && hasWhatsAppIntent(lowerPrompt, lowerCombined)) {
        val pkg =
          when {
            isAppInstalled("com.whatsapp") -> "com.whatsapp"
            isAppInstalled("com.whatsapp.w4b") -> "com.whatsapp.w4b"
            else -> null
          }
        if (pkg != null || "open whatsapp" in lowerCombined || "message on whatsapp" in lowerCombined) {
          val label = pkg?.let { resolveAppLabel(it) } ?: "WhatsApp"
          addCardIfUnique(
            RichLinkMetadata(
              id = "rich_${UUID.randomUUID()}",
              kind = RichLinkKind.WHATSAPP,
              title = label,
              subtitle = "Open $label messenger",
              url = "https://www.whatsapp.com",
              packageName = pkg,
              domain = "whatsapp.com",
              isInstalledApp = pkg != null,
              actionLabel = if (pkg != null) "Launch $label" else "Open Website",
            )
          )
        }
      }
    }

    return cards.take(6)
  }

  private fun buildCardFromHttpsUrl(
    rawUrl: String,
    explicitTitle: String? = null,
    explicitSubtitle: String? = null,
  ): RichLinkMetadata? {
    val parsed = runCatching { URI(rawUrl) }.getOrNull() ?: return null
    val host = parsed.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return null
    val path = parsed.path?.lowercase(Locale.US).orEmpty()
    val kind =
      when {
        host == "maps.google.com" ||
          host == "maps.app.goo.gl" ||
          (host.contains("google.") && path.startsWith("/maps")) -> RichLinkKind.GOOGLE_MAPS
        host == "play.google.com" -> RichLinkKind.PLAY_STORE
        host == "youtube.com" || host == "youtu.be" || host == "m.youtube.com" -> RichLinkKind.YOUTUBE
        host == "facebook.com" || host == "m.facebook.com" || host == "fb.com" || host == "fb.watch" -> RichLinkKind.FACEBOOK
        host == "instagram.com" || host == "m.instagram.com" -> RichLinkKind.INSTAGRAM
        host == "wa.me" || host == "whatsapp.com" || host == "chat.whatsapp.com" -> RichLinkKind.WHATSAPP
        else -> RichLinkKind.WEBSITE
      }
    val knownPkg = resolveInstalledPackageForKind(kind)
    val installed = knownPkg != null
    val title =
      explicitTitle
        ?: when (kind) {
          RichLinkKind.GOOGLE_MAPS -> "Google Maps"
          RichLinkKind.PLAY_STORE -> "Google Play Store"
          RichLinkKind.YOUTUBE -> "YouTube"
          RichLinkKind.FACEBOOK -> "Facebook"
          RichLinkKind.INSTAGRAM -> "Instagram"
          RichLinkKind.WHATSAPP -> "WhatsApp"
          RichLinkKind.WEBSITE, RichLinkKind.ANDROID_APP -> host
        }
    return RichLinkMetadata(
      id = "rich_${UUID.randomUUID()}",
      kind = kind,
      title = title,
      subtitle = explicitSubtitle ?: rawUrl.removePrefix("https://").take(64),
      url = rawUrl,
      packageName = knownPkg,
      domain = host,
      isInstalledApp = installed,
      actionLabel = if (installed) "Open in App" else "Open Website",
      supportsAccessibilityAutomation = kind == RichLinkKind.FACEBOOK || kind == RichLinkKind.INSTAGRAM,
    )
  }

  private fun hasMapsIntent(lowerPrompt: String, lowerCombined: String): Boolean {
    return listOf(
      "near me", "nearby", "nearest", "directions to", "navigate to", "route to",
      "google maps", "open maps", "on maps", "how far is", "find restaurant",
      "find hospital", "find hotel", "where am i", "my location", "current location",
    ).any { it in lowerPrompt } ||
      Regex("\\b(?:open|check|view|search)\\s+(?:on\\s+)?(?:google\\s+)?maps\\b").containsMatchIn(lowerCombined)
  }

  private fun hasYouTubeIntent(lowerPrompt: String, lowerCombined: String): Boolean {
    return Regex("\\b(?:open|launch|watch(?:\\s+on)?|search(?:\\s+on)?|check(?:\\s+on)?|play(?:\\s+on)?|trending(?:\\s+on)?|trends?)\\s+.*\\byoutube\\b")
      .containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:open|launch|watch\\s+on|use|check\\s+on)\\s+youtube\\b").containsMatchIn(lowerCombined)
  }

  private fun hasPlayStoreIntent(lowerPrompt: String, lowerCombined: String): Boolean {
    return Regex("\\b(?:play\\s*store|google\\s*play)\\b").containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:download|install|update|get)\\s+(?:the\\s+|this\\s+)?app\\b").containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:open|check|download|install)\\s+(?:on\\s+)?(?:google\\s+)?play\\s*store\\b").containsMatchIn(lowerCombined)
  }

  private fun hasFacebookIntent(lowerPrompt: String, lowerCombined: String): Boolean {
    return Regex("\\b(?:open|search|find|check|view|post\\s+on|visit)\\s+.*\\b(?:facebook|fb)\\b").containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:facebook|fb)\\s+(?:page|profile|group|reel|reels|video|account)\\b").containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:open|check\\s+on)\\s+facebook\\b").containsMatchIn(lowerCombined)
  }

  private fun hasInstagramIntent(lowerPrompt: String, lowerCombined: String): Boolean {
    return Regex("\\b(?:open|search|find|check|view|visit)\\s+.*\\b(?:instagram|insta|ig)\\b").containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:instagram|insta)\\s+(?:profile|page|reel|reels|account)\\b").containsMatchIn(lowerPrompt) ||
      Regex("\\b(?:open|check\\s+on)\\s+instagram\\b").containsMatchIn(lowerCombined)
  }

  private fun hasWhatsAppIntent(lowerPrompt: String, lowerCombined: String): Boolean {
    return Regex("\\b(?:open|launch|message\\s+on|send\\s+via|check\\s+on)\\s+whatsapp\\b")
      .containsMatchIn(lowerCombined)
  }

  private fun extractCleanSearchSubject(prompt: String): String {
    val stripped =
      prompt
        .replace(Regex("https://\\S+", RegexOption.IGNORE_CASE), "")
        .replace(
          Regex(
            "\\b(open|launch|search|find|check|watch|view|show me|give me|please|can you|on youtube|on google maps|on maps|in maps|on play store|google play|on facebook|on instagram|on whatsapp|download app|install app|directions to|navigate to|near me|nearby)\\b",
            RegexOption.IGNORE_CASE,
          ),
          " ",
        )
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.', ',', '?', '!', ':', ';')
    return stripped.take(48)
  }

  private fun extractSocialHandleOrSlug(prompt: String): String? {
    val match = Regex("@([A-Za-z0-9._]{2,30})").find(prompt)
    return match?.groupValues?.getOrNull(1)
  }

  fun loadAppIconDrawable(packageName: String?): Drawable? {
    if (packageName.isNullOrBlank()) return null
    return runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
  }

  fun launchRichCard(card: RichLinkMetadata): Result<Unit> = runCatching {
    val pm = context.packageManager

    // 1. Play Store prefers native market:// deep link when Vending app is installed
    if (card.kind == RichLinkKind.PLAY_STORE) {
      val marketUri = buildPlayStoreMarketUri(card.url)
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

    // 2. Targeted app intent when installed, else HTTPS browser fallback
    val launchIntent =
      if (!card.packageName.isNullOrBlank() && card.url.isBlank()) {
        pm.getLaunchIntentForPackage(card.packageName)
      } else {
        Intent(Intent.ACTION_VIEW, Uri.parse(card.url)).apply {
          if (!card.packageName.isNullOrBlank() && card.isInstalledApp) {
            setPackage(card.packageName)
          }
        }
      } ?: Intent(Intent.ACTION_VIEW, Uri.parse(card.url))

    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (launchIntent.resolveActivity(pm) != null) {
      context.startActivity(launchIntent)
    } else {
      val fallback =
        Intent(Intent.ACTION_VIEW, Uri.parse(card.url)).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(fallback)
    }
  }

  private fun buildPlayStoreMarketUri(url: String): Uri? {
    val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    val pkgId = parsed.getQueryParameter("id")?.trim()
    if (!pkgId.isNullOrBlank()) {
      return Uri.parse("market://details?id=${Uri.encode(pkgId)}")
    }
    val q = parsed.getQueryParameter("q")?.trim()
    if (!q.isNullOrBlank()) {
      return Uri.parse("market://search?q=${Uri.encode(q)}&c=apps")
    }
    return Uri.parse("market://details?id=com.android.vending")
  }

  private fun isAppInstalled(packageName: String): Boolean =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(packageName, 0)
      }
      true
    }.getOrDefault(false)

  private fun resolveAppLabel(packageName: String): String? =
    runCatching {
      val info = context.packageManager.getApplicationInfo(packageName, 0)
      context.packageManager.getApplicationLabel(info).toString()
    }.getOrNull()

  private fun resolveInstalledPackageForKind(kind: RichLinkKind): String? =
    when (kind) {
      RichLinkKind.GOOGLE_MAPS -> "com.google.android.apps.maps".takeIf(::isAppInstalled)
      RichLinkKind.PLAY_STORE -> "com.android.vending".takeIf(::isAppInstalled)
      RichLinkKind.YOUTUBE -> "com.google.android.youtube".takeIf(::isAppInstalled)
      RichLinkKind.FACEBOOK ->
        listOf("com.facebook.katana", "com.facebook.lite").firstOrNull(::isAppInstalled)
      RichLinkKind.INSTAGRAM -> "com.instagram.android".takeIf(::isAppInstalled)
      RichLinkKind.WHATSAPP ->
        listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull(::isAppInstalled)
      RichLinkKind.ANDROID_APP, RichLinkKind.WEBSITE -> null
    }
}
