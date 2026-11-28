package com.example.domain.professions

import androidx.compose.runtime.Immutable

enum class ProfessionCategory(
  val displayName: String,
  val bengaliName: String,
) {
  ENGINEERING_TECH("Engineering & Core Tech", "ইঞ্জিনিয়ারিং ও প্রযুক্তি"),
  SOFTWARE_AI_SECURITY("Software, AI & Security", "সফটওয়্যার, এআই ও সাইবার"),
  MEDICAL_HEALTHCARE("Medical & Healthcare", "চিকিৎসা ও স্বাস্থ্যসেবা"),
  MENTAL_HEALTH_WELLNESS("Psychology & Wellness", "মনোবিজ্ঞান ও মানসিক স্বাস্থ্য"),
  ASTROLOGY_DIVINATION("Astrology & Prediction", "জ্যোতিষশাস্ত্র ও ভবিষ্যদ্বাণী"),
  LEGAL_COMPLIANCE("Law & Compliance", "আইন ও কমপ্লায়েন্স"),
  FINANCE_ECONOMICS("Finance & Economics", "অর্থনীতি ও হিসাবরক্ষণ"),
  DESIGN_MEDIA_CREATIVE("Design & Creative Media", "ডিজাইন ও ক্রিয়েটিভ মিডিয়া"),
  EDUCATION_RESEARCH("Education & Research", "শিক্ষা ও গবেষণা"),
  BUSINESS_MARKETING("Business & Marketing", "ব্যবসা ও মার্কেটিং"),
  AGRICULTURE_SCIENCE("Agriculture & Earth Science", "কৃষি ও বিজ্ঞান"),
  TRADES_OPERATIONS("Trades, Aviation & Public", "দক্ষ পেশা ও পরিচালনা"),
}

enum class SafetyDisclaimerType(
  val title: String,
  val bannerText: String,
) {
  NONE("", ""),
  MEDICAL(
    title = "Medical Information Disclaimer",
    bannerText =
      "Educational health decision-support only — not a medical diagnosis, prescription, or emergency care. Always consult a licensed physician or call emergency services for acute symptoms.",
  ),
  MENTAL_HEALTH(
    title = "Mental Wellness Disclaimer",
    bannerText =
      "Reflective psychological & grounding guidance only — not clinical therapy or crisis intervention. If experiencing distress or self-harm thoughts, contact local crisis support or a licensed clinician immediately.",
  ),
  LEGAL(
    title = "Legal Information Disclaimer",
    bannerText =
      "General legal drafting & clause awareness only — not formal legal advice and does not establish an attorney-client relationship. Consult a licensed advocate before filing or signing.",
  ),
  FINANCIAL(
    title = "Financial Planning Disclaimer",
    bannerText =
      "Analytical estimation & tax/investment literacy only — not licensed fiduciary or registered investment advice. Verify statutory rates with a qualified CA or financial advisor.",
  ),
  PREDICTIVE_ASTROLOGY(
    title = "Astrology & Prediction Disclaimer",
    bannerText =
      "Cultural, traditional & symbolic astrological reflection only — outcomes are not guaranteed or scientifically deterministic. Use personal judgment for life, health, and financial choices.",
  ),
}

enum class DomainWorkflowKind(val label: String) {
  CIVIL_ESTIMATOR("Concrete & Area Estimator"),
  FINANCIAL_EMI_SIP("EMI, Tax & SIP Calculator"),
  MEDICAL_TRIAGE("Symptom Triage & Vitals Checklist"),
  PSYCHOLOGY_GROUNDING("CBT & Grounding Check-In"),
  ASTROLOGY_CHART_INTAKE("Kundli / Lagnam Chart Intake"),
  LEGAL_CLAUSE_CHECKLIST("Contract & Notice Checklist"),
  CHECKLIST("Domain Inspection Checklist"),
  PROMPT_TEMPLATE("Structured Expert Brief"),
}

@Immutable
data class ProfessionSpec(
  val id: String,
  val number: Int,
  val englishTitle: String,
  val bengaliTitle: String,
  val category: ProfessionCategory,
  val isFeaturedCore25: Boolean = false,
  val tagline: String,
  val disclaimer: SafetyDisclaimerType = SafetyDisclaimerType.NONE,
  val workflowKind: DomainWorkflowKind = DomainWorkflowKind.CHECKLIST,
  val quickPrompts: List<String>,
  val systemDirective: String,
  val keywords: List<String> = emptyList(),
) {
  fun buildSystemPrompt(includeDisclaimer: Boolean = true): String =
    buildString {
      append("Active Expert Persona (#")
      append(number)
      append("): ")
      append(englishTitle)
      append(" (")
      append(bengaliTitle)
      append(").\nCategory: ")
      append(category.displayName)
      append("\nExpert Directive: ")
      append(systemDirective)
      if (includeDisclaimer && disclaimer != SafetyDisclaimerType.NONE) {
        append("\nMandatory Safety Boundary: ")
        append(disclaimer.bannerText)
      }
      append("\nRespond clearly, practically, and accurately in the user's language (English/Bengali/Hindi as asked).")
    }

  fun matchesQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim()
    if (q.isEmpty()) return true
    return englishTitle.contains(q, ignoreCase = true) ||
      bengaliTitle.contains(q, ignoreCase = true) ||
      tagline.contains(q, ignoreCase = true) ||
      category.displayName.contains(q, ignoreCase = true) ||
      category.bengaliName.contains(q, ignoreCase = true) ||
      keywords.any { it.contains(q, ignoreCase = true) }
  }
}
