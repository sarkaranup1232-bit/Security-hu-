package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.professions.DomainToolsEngine
import com.example.domain.professions.DomainWorkflowKind
import com.example.domain.professions.ProfessionSpec
import com.example.domain.professions.SafetyDisclaimerType
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DomainToolsBottomSheet(
  profession: ProfessionSpec,
  isActivePersona: Boolean,
  onSetActivePersona: () -> Unit,
  onClearActivePersona: () -> Unit,
  onPrefillChatPrompt: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = LocalMousomiColors.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val checklist = remember(profession.id) { DomainToolsEngine.checklistItemsFor(profession) }
  val checkedSet = remember(profession.id) { mutableStateListOf<String>() }

  var customNotes by remember(profession.id) { mutableStateOf("") }

  // Civil estimator inputs
  var lengthFt by remember(profession.id) { mutableStateOf("20") }
  var widthFt by remember(profession.id) { mutableStateOf("15") }
  var thicknessIn by remember(profession.id) { mutableStateOf("5") }

  // Finance EMI / SIP inputs
  var loanPrincipal by remember(profession.id) { mutableStateOf("1000000") }
  var loanRate by remember(profession.id) { mutableStateOf("8.5") }
  var tenureYears by remember(profession.id) { mutableStateOf("10") }
  var monthlySip by remember(profession.id) { mutableStateOf("10000") }

  // Astrology chart intake inputs
  var birthDate by remember(profession.id) { mutableStateOf("") }
  var birthTime by remember(profession.id) { mutableStateOf("") }
  var birthPlace by remember(profession.id) { mutableStateOf("") }

  val toolSummary: String =
    when (profession.workflowKind) {
      DomainWorkflowKind.CIVIL_ESTIMATOR -> {
        val result =
          DomainToolsEngine.calculateCivilEstimate(
            lengthFt = lengthFt.toDoubleOrNull() ?: 0.0,
            widthFt = widthFt.toDoubleOrNull() ?: 0.0,
            thicknessInches = thicknessIn.toDoubleOrNull() ?: 0.0,
          )
        result.toSummaryString()
      }
      DomainWorkflowKind.FINANCIAL_EMI_SIP -> {
        val result =
          DomainToolsEngine.calculateEmiAndSip(
            loanPrincipal = loanPrincipal.toDoubleOrNull() ?: 0.0,
            annualRatePercent = loanRate.toDoubleOrNull() ?: 0.0,
            tenureYears = tenureYears.toIntOrNull() ?: 10,
            monthlySipAmount = monthlySip.toDoubleOrNull() ?: 0.0,
          )
        result.toSummaryString()
      }
      DomainWorkflowKind.ASTROLOGY_CHART_INTAKE ->
        listOfNotNull(
          birthDate.trim().takeIf { it.isNotEmpty() }?.let { "DOB: $it" },
          birthTime.trim().takeIf { it.isNotEmpty() }?.let { "Time: $it" },
          birthPlace.trim().takeIf { it.isNotEmpty() }?.let { "Place: $it" },
        ).joinToString(" | ")
      else -> ""
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .navigationBarsPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .testTag("domain_tools_bottom_sheet"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Psychology,
          contentDescription = null,
          tint = NeonCyan,
          modifier = Modifier.size(26.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "#${profession.number} ${profession.englishTitle}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "${profession.bengaliTitle} • ${profession.category.displayName}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.mutedText,
          )
        }
      }

      if (profession.disclaimer != SafetyDisclaimerType.NONE) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = WarmAmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth().testTag("domain_safety_disclaimer"),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.WarningAmber,
              contentDescription = profession.disclaimer.title,
              tint = WarmAmber,
              modifier = Modifier.size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = profession.disclaimer.title,
                style = MaterialTheme.typography.labelLarge,
                color = WarmAmber,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = profession.disclaimer.bannerText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (isActivePersona) {
          Surface(
            shape = CircleShape,
            color = NeonGreen.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.5f)),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Active Expert Mode", style = MaterialTheme.typography.labelLarge, color = NeonGreen)
            }
          }
          OutlinedButton(
            onClick = onClearActivePersona,
            modifier = Modifier.heightIn(min = 48.dp).testTag("clear_profession_persona_button"),
          ) {
            Text("Reset")
          }
        } else {
          Button(
            onClick = onSetActivePersona,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("activate_profession_persona_button"),
          ) {
            Text("Activate ${profession.englishTitle} Mode")
          }
        }
      }

      if (profession.workflowKind == DomainWorkflowKind.CIVIL_ESTIMATOR) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Outlined.Calculate, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
          Text("Offline RCC & Material Calculator (M20 1:1.5:3)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = lengthFt,
            onValueChange = { lengthFt = it },
            label = { Text("Length (ft)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("civil_length_input"),
          )
          OutlinedTextField(
            value = widthFt,
            onValueChange = { widthFt = it },
            label = { Text("Width (ft)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("civil_width_input"),
          )
          OutlinedTextField(
            value = thicknessIn,
            onValueChange = { thicknessIn = it },
            label = { Text("Thick (in)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("civil_thickness_input"),
          )
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.activeChipContainer,
          modifier = Modifier.fillMaxWidth().testTag("civil_estimate_result"),
        ) {
          Text(
            text = toolSummary,
            style = MaterialTheme.typography.bodySmall,
            color = NeonCyan,
            modifier = Modifier.padding(12.dp),
          )
        }
      } else if (profession.workflowKind == DomainWorkflowKind.FINANCIAL_EMI_SIP) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Outlined.Calculate, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
          Text("Offline EMI & SIP Wealth Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = loanPrincipal,
            onValueChange = { loanPrincipal = it },
            label = { Text("Loan Principal") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("finance_principal_input"),
          )
          OutlinedTextField(
            value = loanRate,
            onValueChange = { loanRate = it },
            label = { Text("Rate %") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(0.7f),
          )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = tenureYears,
            onValueChange = { tenureYears = it },
            label = { Text("Years") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(0.7f),
          )
          OutlinedTextField(
            value = monthlySip,
            onValueChange = { monthlySip = it },
            label = { Text("Monthly SIP") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.activeChipContainer,
          modifier = Modifier.fillMaxWidth().testTag("finance_estimate_result"),
        ) {
          Text(
            text = toolSummary,
            style = MaterialTheme.typography.bodySmall,
            color = NeonCyan,
            modifier = Modifier.padding(12.dp),
          )
        }
      } else if (profession.workflowKind == DomainWorkflowKind.ASTROLOGY_CHART_INTAKE) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        Text("Birth / Chart Intake Builder", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = birthDate,
            onValueChange = { birthDate = it },
            label = { Text("DOB (DD/MM/YYYY)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = birthTime,
            onValueChange = { birthTime = it },
            label = { Text("Time (AM/PM)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        OutlinedTextField(
          value = birthPlace,
          onValueChange = { birthPlace = it },
          label = { Text("Birthplace City / Coordinates") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
      Text("Interactive Domain Checklist", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      checklist.forEachIndexed { idx, item ->
        val isChecked = item in checkedSet
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .clickable {
                if (isChecked) checkedSet.remove(item) else checkedSet.add(item)
              }
              .testTag("domain_checklist_item_$idx"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Checkbox(
            checked = isChecked,
            onCheckedChange = { checked ->
              if (checked) {
                if (!checkedSet.contains(item)) checkedSet.add(item)
              } else {
                checkedSet.remove(item)
              }
            },
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = item,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
          )
        }
      }

      Text("Quick Expert Prompts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
      profession.quickPrompts.forEachIndexed { idx, quickPrompt ->
        Surface(
          onClick = { onPrefillChatPrompt(quickPrompt) },
          shape = RoundedCornerShape(12.dp),
          color = colors.activeChipContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quick_prompt_$idx"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
            Text(text = quickPrompt, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
          }
        }
      }

      OutlinedTextField(
        value = customNotes,
        onValueChange = { customNotes = it },
        label = { Text("Additional details for AI analysis (optional)") },
        modifier = Modifier.fillMaxWidth().testTag("domain_custom_notes_input"),
      )

      Button(
        onClick = {
          val built =
            DomainToolsEngine.buildPrefillPrompt(
              profession = profession,
              toolSummary = toolSummary,
              checkedItems = checkedSet.toList(),
              customNotes = customNotes,
            )
          onPrefillChatPrompt(built)
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("prefill_domain_chat_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Prefill Chat with ${profession.englishTitle} Brief")
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}
