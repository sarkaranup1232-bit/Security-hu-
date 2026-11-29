package com.example.domain.professions

import com.example.domain.model.OperatingMode

data class SilentProfessionRoute(
  val profession: ProfessionSpec,
  val score: Int,
  val matchedSignals: List<String>,
)

/**
 * Silent Backend 260-Profession & Domain Auto-Router.
 *
 * Completely invisible to UI layers: inspects every text, voice, attachment, and camera/screen
 * vision turn, selects the highest-matching domain expert profile out of all 260+ entries in
 * [ProfessionCatalog], and compiles tailored system instructions + strict anti-hallucination
 * guardrails.
 */
object SilentProfessionRouter {

  const val ANTI_HALLUCINATION_GUARDRAIL =
    "STRICT ANTI-HALLUCINATION & FACTUAL GROUNDING GUARDRAIL: " +
      "Never fabricate facts, statistics, legal sections/statutes, court case citations, medical prescriptions/dosages, APIs, prices, or URLs. " +
      "When live, date-sensitive, or regulatory details are needed, rely exclusively on verified retrieved sources/tools; " +
      "if information is unavailable or uncertain, state the uncertainty clearly instead of guessing."

  fun resolveForPrompt(
    prompt: String,
    hasVisualInput: Boolean = false,
    operatingMode: OperatingMode = OperatingMode.NORMAL_CHAT,
  ): SilentProfessionRoute? {
    val normalized = prompt.lowercase().trim()
    if (normalized.isBlank() && !hasVisualInput) return null

    if (normalized.isBlank() && hasVisualInput) {
      val visionFallback = ProfessionCatalog.findById("core_software_ai_dev")
        ?: ProfessionCatalog.allProfessions.firstOrNull()
        ?: return null
      return SilentProfessionRoute(
        profession = visionFallback,
        score = 5,
        matchedSignals = listOf("visual_frame_context"),
      )
    }

    val tokens =
      normalized
        .split(Regex("[\\s,.;:!?()\\[\\]{}/\"'`]+"))
        .map { it.trim() }
        .filter { it.length >= 2 }
        .toSet()

    val categoryBoosts = computeCategoryBoosts(normalized, tokens, operatingMode)

    var bestSpec: ProfessionSpec? = null
    var bestScore = 0
    var bestSignals = emptyList<String>()

    ProfessionCatalog.allProfessions.forEach { spec ->
      var score = categoryBoosts[spec.category] ?: 0
      val signals = mutableListOf<String>()

      val enTitle = spec.englishTitle.lowercase()
      if (enTitle.length >= 4 && normalized.contains(enTitle)) {
        score += 45
        signals += spec.englishTitle
      }

      if (spec.bengaliTitle.isNotBlank() && normalized.contains(spec.bengaliTitle.lowercase())) {
        score += 45
        signals += spec.bengaliTitle
      }

      spec.keywords.forEach { kw ->
        val cleanKw = kw.lowercase().trim()
        if (cleanKw.length >= 2) {
          when {
            cleanKw in tokens -> {
              score += 24
              signals += cleanKw
            }
            cleanKw.length >= 4 && normalized.contains(cleanKw) -> {
              score += 18
              signals += cleanKw
            }
          }
        }
      }

      val titleWords =
        enTitle
          .split(Regex("[^a-z0-9]+"))
          .filter { it.length >= 4 && it !in stopWords }
      titleWords.forEach { w ->
        if (w in tokens) {
          score += 14
          signals += w
        }
      }

      val taglineWords =
        spec.tagline.lowercase()
          .split(Regex("[^a-z0-9]+"))
          .filter { it.length >= 4 && it !in stopWords }
      taglineWords.forEach { w ->
        if (w in tokens) {
          score += 6
          signals += w
        }
      }

      if (hasVisualInput && spec.category == ProfessionCategory.DESIGN_MEDIA_CREATIVE) {
        score += 4
      }
      if (spec.isFeaturedCore25 && score > 0) {
        score += 3
      }

      if (score > bestScore) {
        bestScore = score
        bestSpec = spec
        bestSignals = signals.distinct().take(6)
      }
    }

    val chosen =
      bestSpec?.takeIf { bestScore >= 12 }
        ?: inferCategoryDefaultProfession(categoryBoosts)?.let { fallback ->
          bestSignals = listOf("category:${fallback.category.name.lowercase()}")
          bestScore = categoryBoosts[fallback.category] ?: 12
          fallback
        }
        ?: return null

    return SilentProfessionRoute(
      profession = chosen,
      score = bestScore,
      matchedSignals = bestSignals,
    )
  }

  fun buildSilentPromptForRequest(
    prompt: String,
    hasVisualInput: Boolean = false,
    operatingMode: OperatingMode = OperatingMode.NORMAL_CHAT,
  ): String {
    val routed = resolveForPrompt(prompt, hasVisualInput, operatingMode)
    return buildString {
      if (routed != null) {
        append(routed.profession.buildSystemPrompt(includeDisclaimer = true))
        append("\n")
      }
      append(ANTI_HALLUCINATION_GUARDRAIL)
    }.trim()
  }

  private fun computeCategoryBoosts(
    q: String,
    tokens: Set<String>,
    operatingMode: OperatingMode,
  ): Map<ProfessionCategory, Int> {
    val boosts = mutableMapOf<ProfessionCategory, Int>()
    domainSignals.forEach { (category, terms) ->
      var hits = 0
      terms.forEach { term ->
        val isIndicOrLong = term.length >= 4 || (term.length >= 2 && term.any { it.code > 127 })
        if (term in tokens || (isIndicOrLong && q.contains(term))) {
          hits++
        }
      }
      if (hits > 0) {
        boosts[category] = (boosts[category] ?: 0) + (hits * 14).coerceAtMost(42)
      }
    }
    if (operatingMode == OperatingMode.ANALYSIS_THINK) {
      boosts[ProfessionCategory.SOFTWARE_AI_SECURITY] = (boosts[ProfessionCategory.SOFTWARE_AI_SECURITY] ?: 0) + 2
      boosts[ProfessionCategory.EDUCATION_RESEARCH] = (boosts[ProfessionCategory.EDUCATION_RESEARCH] ?: 0) + 2
    }
    return boosts
  }

  private fun inferCategoryDefaultProfession(boosts: Map<ProfessionCategory, Int>): ProfessionSpec? {
    val topCategory = boosts.maxByOrNull { it.value }?.takeIf { it.value >= 14 }?.key ?: return null
    val preferredId =
      when (topCategory) {
        ProfessionCategory.ENGINEERING_TECH -> "core_civil_engineer"
        ProfessionCategory.SOFTWARE_AI_SECURITY -> "core_software_ai_dev"
        ProfessionCategory.MEDICAL_HEALTHCARE -> "core_general_physician"
        ProfessionCategory.MENTAL_HEALTH_WELLNESS -> "core_clinical_psychologist"
        ProfessionCategory.ASTROLOGY_DIVINATION -> "core_astrologer_analyst"
        ProfessionCategory.LEGAL_COMPLIANCE -> "core_lawyer_legal"
        ProfessionCategory.FINANCE_ECONOMICS -> "core_chartered_accountant"
        ProfessionCategory.DESIGN_MEDIA_CREATIVE -> "core_graphic_designer_brand"
        ProfessionCategory.EDUCATION_RESEARCH -> "core_teacher_mentor"
        ProfessionCategory.BUSINESS_MARKETING -> "core_business_consultant"
        ProfessionCategory.AGRICULTURE_SCIENCE -> "core_agriculturist"
        ProfessionCategory.TRADES_OPERATIONS -> null
      }
    return preferredId?.let { ProfessionCatalog.findById(it) }
      ?: ProfessionCatalog.allProfessions.firstOrNull { it.category == topCategory }
  }

  private val stopWords =
    setOf(
      "with", "from", "that", "this", "what", "when", "where", "which", "about", "into",
      "your", "their", "engineer", "specialist", "advisor", "analyst", "consultant", "design",
      "planning", "management", "support", "guide", "based", "daily",
    )

  private val domainSignals: Map<ProfessionCategory, List<String>> =
    mapOf(
      ProfessionCategory.MEDICAL_HEALTHCARE to listOf(
        "symptom", "symptoms", "fever", "cough", "headache", "blood", "pressure", "diabetes",
        "medicine", "tablet", "capsule", "prescription", "doctor", "clinic", "hospital", "pain",
        "infection", "allergy", "vitamin", "diet", "calorie", "protein", "surgery", "ecg",
        "x-ray", "mri", "dosage", "ডাক্তার", "জ্বর", "ওষুধ", "রক্ত", "চিকিৎসা", "স্বাস্থ্য",
        "डॉक्टर", "बुखार", "दवा", "इलाज", "स्वास्थ्य", "लक्षण",
      ),
      ProfessionCategory.MENTAL_HEALTH_WELLNESS to listOf(
        "anxiety", "stress", "depression", "panic", "sleep", "insomnia", "burnout", "therapy",
        "cbt", "mindfulness", "lonely", "grief", "mental health", "trauma", "psychologist",
        "মানসিক", "দুশ্চিন্তা", "অবসাদ", "ঘুম", "तनाव", "चिंता", "नींद", "मानसिक",
      ),
      ProfessionCategory.LEGAL_COMPLIANCE to listOf(
        "law", "legal", "court", "advocate", "lawyer", "contract", "agreement", "nda", "clause",
        "notice", "fir", "section", "ipc", "bns", "crpc", "constitution", "copyright", "patent",
        "trademark", "divorce", "property", "tenant", "lease", "compliance", "statute",
        "আইন", "আইনজীবী", "আদালত", "চুক্তি", "নোটিশ", "कानून", "वकील", "अदालत", "धारा",
      ),
      ProfessionCategory.FINANCE_ECONOMICS to listOf(
        "tax", "gst", "tds", "itr", "income tax", "chartered accountant", "balance sheet",
        "audit", "sip", "emi", "loan", "interest", "mutual fund", "stock", "portfolio", "roi",
        "inflation", "budget", "invoice", "accounting", "gdp", "কর", "জিএসটি", "ঋণ", "বাজেট",
        "অর্থনীতি", "टैक्स", "जीएसटी", "निवेश", "लोन", "खाता",
      ),
      ProfessionCategory.SOFTWARE_AI_SECURITY to listOf(
        "kotlin", "java", "python", "javascript", "typescript", "react", "compose", "android",
        "ios", "swift", "flutter", "sql", "database", "docker", "kubernetes", "github", "git",
        "api", "rest", "graphql", "bug", "error", "compile", "gradle", "coroutine", "llm",
        "prompt", "ai", "ml", "pytorch", "tensorflow", "cybersecurity", "owasp", "encryption",
        "কোড", "সফটওয়্যার", "অ্যাপ", "प्रोग्राम", "कोड", "सॉफ्टवेयर",
      ),
      ProfessionCategory.ENGINEERING_TECH to listOf(
        "civil", "concrete", "cement", "rebar", "rcc", "slab", "beam", "column", "boq",
        "foundation", "structural", "mechanical", "torque", "gear", "hvac", "thermodynamics",
        "electrical", "voltage", "current", "watt", "breaker", "mcb", "solar", "inverter",
        "pcb", "arduino", "esp32", "stm32", "cad", "revit", "ভবন", "ইঞ্জিনিয়ার", "সিমেন্ট",
        "सिविल", "बिजली", "सोलर", "मशीन",
      ),
      ProfessionCategory.AGRICULTURE_SCIENCE to listOf(
        "crop", "soil", "fertilizer", "npk", "irrigation", "pest", "harvest", "seed", "paddy",
        "rice", "wheat", "farming", "agriculture", "horticulture", "compost", "drip",
        "কৃষি", "ফসল", "মাটি", "সার", "চাষ", "ধান", "গাছ", "পাতা", "খেতি", "खेती", "फसल", "मिट्टी", "खाद",
      ),
      ProfessionCategory.ASTROLOGY_DIVINATION to listOf(
        "astrology", "horoscope", "kundli", "rashi", "nakshatra", "dasha", "lagna", "vastu",
        "panchang", "palmistry", "tarot", "zodiac", "birth chart", "planet", "saturn", "sade sati",
        "জ্যোতিষ", "রাশিফল", "কুণ্ডলী", "বাস্তু", "গ্রহ", "ज्योतिष", "कुंडली", "राशि", "वास्तु",
      ),
      ProfessionCategory.EDUCATION_RESEARCH to listOf(
        "study", "exam", "syllabus", "homework", "assignment", "physics", "chemistry",
        "biology", "calculus", "algebra", "geometry", "theorem", "proof", "essay", "thesis",
        "scholarship", "resume", "cv", "interview", "পরীক্ষা", "পড়াশোনা", "অঙ্ক", "বিজ্ঞান",
        "परीक्षा", "पढ़ाई", "गणित", "विज्ञान",
      ),
      ProfessionCategory.DESIGN_MEDIA_CREATIVE to listOf(
        "logo", "poster", "typography", "color palette", "figma", "ui", "ux", "interior",
        "floor plan", "video editing", "premiere", "davinci", "color grading", "reels",
        "storyboard", "photography", "lighting", "ডিজাইন", "লোগো", "ভিডিও", "डिज़ाइन",
      ),
      ProfessionCategory.BUSINESS_MARKETING to listOf(
        "startup", "marketing", "seo", "ads", "meta ads", "google ads", "funnel", "roas",
        "cac", "ltv", "copywriting", "pitch deck", "ecommerce", "brand", "sales", "pricing",
        "ব্যবসা", "মার্কেটিং", "বিক্রি", "व्यापार", "मार्केटिंग",
      ),
      ProfessionCategory.TRADES_OPERATIONS to listOf(
        "aviation", "pilot", "logistics", "supply chain", "freight", "customs", "shipping",
        "plumbing", "carpentry", "welding", "warehouse", "fleet", "tourism", "hotel management",
      ),
    )
}
