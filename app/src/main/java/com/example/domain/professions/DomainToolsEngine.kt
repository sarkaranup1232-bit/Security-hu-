package com.example.domain.professions

import kotlin.math.pow

data class CivilEstimateResult(
  val areaSqFt: Double,
  val wetVolumeCuFt: Double,
  val dryVolumeCuFt: Double,
  val cementBags: Double,
  val sandCuFt: Double,
  val aggregateCuFt: Double,
  val estimatedSteelKg: Double,
) {
  fun toSummaryString(): String =
    "Area: ${"%.1f".format(areaSqFt)} sq ft | Wet Vol: ${"%.2f".format(wetVolumeCuFt)} cft | " +
      "Dry Vol: ${"%.2f".format(dryVolumeCuFt)} cft | Cement: ${"%.1f".format(cementBags)} bags (50kg) | " +
      "Sand: ${"%.1f".format(sandCuFt)} cft | Aggregate: ${"%.1f".format(aggregateCuFt)} cft | " +
      "Est. Steel (~1.2%): ${"%.0f".format(estimatedSteelKg)} kg"
}

data class FinancialEstimateResult(
  val monthlyEmi: Double,
  val totalLoanInterest: Double,
  val totalLoanPayment: Double,
  val sipFutureValue: Double,
  val sipTotalInvested: Double,
  val sipWealthGain: Double,
) {
  fun toSummaryString(): String =
    "Monthly EMI: ${"%.0f".format(monthlyEmi)} | Total Interest: ${"%.0f".format(totalLoanInterest)} | " +
      "Total Payable: ${"%.0f".format(totalLoanPayment)} | " +
      "SIP Maturity: ${"%.0f".format(sipFutureValue)} (Invested ${"%.0f".format(sipTotalInvested)}, Gain ${"%.0f".format(sipWealthGain)})"
}

object DomainToolsEngine {

  fun calculateCivilEstimate(
    lengthFt: Double,
    widthFt: Double,
    thicknessInches: Double,
    mixRatioCement: Double = 1.0,
    mixRatioSand: Double = 1.5,
    mixRatioAggregate: Double = 3.0,
  ): CivilEstimateResult {
    val safeL = lengthFt.coerceAtLeast(0.0)
    val safeW = widthFt.coerceAtLeast(0.0)
    val safeT = thicknessInches.coerceAtLeast(0.0) / 12.0
    val area = safeL * safeW
    val wetVol = area * safeT
    val dryVol = wetVol * 1.54
    val sumParts = (mixRatioCement + mixRatioSand + mixRatioAggregate).coerceAtLeast(0.001)
    val cementCuFt = dryVol * (mixRatioCement / sumParts)
    // 1 bag (50 kg) cement = 1.25 cu ft
    val cementBags = cementCuFt / 1.25
    val sandCuFt = dryVol * (mixRatioSand / sumParts)
    val aggCuFt = dryVol * (mixRatioAggregate / sumParts)
    // Standard slab/member approximation (~1.2% steel by volume -> ~94.2 kg per m3 -> ~2.67 kg per cu ft)
    val steelKg = wetVol * 2.67
    return CivilEstimateResult(
      areaSqFt = area,
      wetVolumeCuFt = wetVol,
      dryVolumeCuFt = dryVol,
      cementBags = cementBags,
      sandCuFt = sandCuFt,
      aggregateCuFt = aggCuFt,
      estimatedSteelKg = steelKg,
    )
  }

  fun calculateEmiAndSip(
    loanPrincipal: Double,
    annualRatePercent: Double,
    tenureYears: Int,
    monthlySipAmount: Double = 5000.0,
    sipAnnualReturnPercent: Double = 12.0,
  ): FinancialEstimateResult {
    val months = (tenureYears.coerceIn(1, 50)) * 12
    val monthlyLoanRate = (annualRatePercent.coerceAtLeast(0.0) / 12.0) / 100.0
    val emi =
      if (loanPrincipal <= 0.0) 0.0
      else if (monthlyLoanRate == 0.0) loanPrincipal / months
      else {
        val factor = (1.0 + monthlyLoanRate).pow(months)
        (loanPrincipal * monthlyLoanRate * factor) / (factor - 1.0)
      }
    val totalPayment = emi * months
    val totalInterest = (totalPayment - loanPrincipal).coerceAtLeast(0.0)

    val monthlySipRate = (sipAnnualReturnPercent.coerceAtLeast(0.0) / 12.0) / 100.0
    val invested = monthlySipAmount.coerceAtLeast(0.0) * months
    val sipFv =
      if (monthlySipAmount <= 0.0) 0.0
      else if (monthlySipRate == 0.0) invested
      else {
        monthlySipAmount * (((1.0 + monthlySipRate).pow(months) - 1.0) / monthlySipRate) * (1.0 + monthlySipRate)
      }
    val gain = (sipFv - invested).coerceAtLeast(0.0)

    return FinancialEstimateResult(
      monthlyEmi = emi,
      totalLoanInterest = totalInterest,
      totalLoanPayment = totalPayment,
      sipFutureValue = sipFv,
      sipTotalInvested = invested,
      sipWealthGain = gain,
    )
  }

  fun checklistItemsFor(profession: ProfessionSpec): List<String> =
    when (profession.workflowKind) {
      DomainWorkflowKind.CIVIL_ESTIMATOR ->
        listOf(
          "Verify soil bearing report & clear cover tolerances",
          "Confirm cement batch manufacturing date & slump check",
          "Inspect rebar lap length & spacing before pouring",
          "Schedule minimum 7-to-14 day wet curing cycles",
        )
      DomainWorkflowKind.MEDICAL_TRIAGE ->
        listOf(
          "Check urgent red-flags (chest pain, shortness of breath, high persistent fever)",
          "Note symptom onset date, duration, and triggers",
          "List current prescriptions, allergies & recent lab vitals",
          "Confirm questions to ask a licensed physician in person",
        )
      DomainWorkflowKind.PSYCHOLOGY_GROUNDING ->
        listOf(
          "5-4-3-2-1 sensory grounding (5 things seen, 4 felt, 3 heard)",
          "Identify the automatic thought & name the emotion (0-10)",
          "List factual evidence for and against the stressful thought",
          "Pick one small gentle action for the next 15 minutes",
        )
      DomainWorkflowKind.ASTROLOGY_CHART_INTAKE ->
        listOf(
          "Confirm exact birth date, time (AM/PM) & birthplace city",
          "Choose chart system (Vedic Lahiri Sidereal vs Western Tropical)",
          "Select focus domain (Career, Study, Relationships, Health reflection)",
          "Review traditional planetary cycles with practical free-will context",
        )
      DomainWorkflowKind.LEGAL_CLAUSE_CHECKLIST ->
        listOf(
          "Verify legal entity names, addresses & effective start date",
          "Check payment terms, late-fee caps & tax/TDS obligations",
          "Review termination notice window, indemnity & liability cap",
          "Confirm governing law, venue & IP ownership assignment",
        )
      DomainWorkflowKind.FINANCIAL_EMI_SIP ->
        listOf(
          "Maintain 6 months of liquid emergency reserve before illiquid bets",
          "Keep total debt EMIs under 35-40% of net monthly take-home",
          "Separate term/health protection from investment products",
          "Preserve invoices & Form 26AS/AIS records before tax filing",
        )
      DomainWorkflowKind.CHECKLIST,
      DomainWorkflowKind.PROMPT_TEMPLATE ->
        listOf(
          "Define target outcome, audience, and constraints clearly",
          "Gather required domain inputs, metrics, or edge cases",
          "Run peer/quality verification before final sign-off",
          "Document assumptions and measurable next milestones",
        )
    }

  fun buildPrefillPrompt(
    profession: ProfessionSpec,
    toolSummary: String,
    checkedItems: List<String>,
    customNotes: String,
  ): String =
    buildString {
      append("Using your ")
      append(profession.englishTitle)
      append(" (")
      append(profession.bengaliTitle)
      append(") expert mode:\n")
      if (toolSummary.isNotBlank()) {
        append("\nCalculated / Structured Inputs:\n")
        append(toolSummary.trim())
        append("\n")
      }
      if (checkedItems.isNotEmpty()) {
        append("\nChecklist Items Confirmed:\n")
        checkedItems.forEach { item ->
          append("- [x] ").append(item).append("\n")
        }
      }
      if (customNotes.isNotBlank()) {
        append("\nMy Context / Question:\n")
        append(customNotes.trim())
      } else {
        append("\nPlease provide a clear, step-by-step expert analysis and practical next steps.")
      }
    }
}
