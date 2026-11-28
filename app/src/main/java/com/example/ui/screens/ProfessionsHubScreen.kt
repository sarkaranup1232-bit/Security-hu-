package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.professions.ProfessionCatalog
import com.example.domain.professions.ProfessionCategory
import com.example.domain.professions.ProfessionSpec
import com.example.domain.professions.SafetyDisclaimerType
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.LocalMousomiColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfessionsHubScreen(
  activeProfessionId: String?,
  onSelectProfessionAndOpenTools: (ProfessionSpec) -> Unit,
  onClearActiveProfession: () -> Unit,
  onBack: () -> Unit,
) {
  val colors = LocalMousomiColors.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf<ProfessionCategory?>(null) }

  val filteredProfessions =
    remember(searchQuery, selectedCategory) {
      ProfessionCatalog.search(searchQuery, selectedCategory)
    }
  val featuredCore = remember(filteredProfessions) { filteredProfessions.filter { it.isFeaturedCore25 } }
  val extendedList = remember(filteredProfessions) { filteredProfessions.filter { !it.isFeaturedCore25 } }
  val activeProfession = remember(activeProfessionId) { ProfessionCatalog.findById(activeProfessionId) }

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets.statusBars.union(WindowInsets.navigationBars),
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = "250+ Professions & Expert Modes",
              fontFamily = DisplayFontFamily,
              fontWeight = FontWeight.SemiBold,
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "${ProfessionCatalog.allProfessions.size} specialized personas & domain tools",
              style = MaterialTheme.typography.labelSmall,
              color = colors.mutedText,
            )
          }
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("professions_hub_back"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Chat")
          }
        },
        actions = {
          if (activeProfession != null) {
            TextButton(
              onClick = onClearActiveProfession,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("professions_hub_clear"),
            ) {
              Text("Reset", color = NeonCyan)
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (activeProfession != null) {
          Surface(
            onClick = { onSelectProfessionAndOpenTools(activeProfession) },
            shape = RoundedCornerShape(16.dp),
            color = NeonGreen.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().testTag("active_profession_banner"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(20.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Active Mode: ${activeProfession.englishTitle}",
                  style = MaterialTheme.typography.labelLarge,
                  color = NeonGreen,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Tap to open ${activeProfession.workflowKind.label}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }

        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search 260 professions (English or বাংলা)…") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          trailingIcon =
            if (searchQuery.isNotBlank()) {
              {
                IconButton(
                  onClick = { searchQuery = "" },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("professions_search_clear"),
                ) {
                  Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                }
              }
            } else null,
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("professions_search_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedCategory == null,
            onClick = { selectedCategory = null },
            label = { Text("All (${ProfessionCatalog.allProfessions.size})") },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = NeonCyan.copy(alpha = 0.22f)),
            modifier = Modifier.heightIn(min = 48.dp).testTag("category_chip_all"),
          )
          ProfessionCategory.entries.forEach { category ->
            FilterChip(
              selected = selectedCategory == category,
              onClick = {
                selectedCategory = if (selectedCategory == category) null else category
              },
              label = { Text(category.displayName) },
              colors = FilterChipDefaults.filterChipColors(selectedContainerColor = NeonCyan.copy(alpha = 0.22f)),
              modifier = Modifier.heightIn(min = 48.dp).testTag("category_chip_${category.name}"),
            )
          }
        }

        LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth().testTag("professions_list"),
          contentPadding = PaddingValues(bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (filteredProfessions.isEmpty()) {
            item(key = "empty_professions") {
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
              ) {
                Column(
                  modifier = Modifier.padding(20.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(32.dp))
                  Text("No matching professions found", style = MaterialTheme.typography.titleSmall)
                  Text(
                    "Try searching in English or Bengali (e.g., Civil, ডাক্তার, জ্যোতিষ, Lawyer, DevOps).",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.mutedText,
                  )
                }
              }
            }
          }

          if (featuredCore.isNotEmpty()) {
            item(key = "header_core_25") {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp),
              ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                Text(
                  text = "FEATURED 25 CORE PROFESSIONS",
                  style = MaterialTheme.typography.labelMedium,
                  color = NeonCyan,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
            items(featuredCore, key = { it.id }) { spec ->
              ProfessionCard(
                spec = spec,
                isActive = spec.id == activeProfessionId,
                onClick = { onSelectProfessionAndOpenTools(spec) },
              )
            }
          }

          if (extendedList.isNotEmpty()) {
            item(key = "header_extended") {
              Text(
                text = "ALL SPECIALIZED PROFESSIONS & TRADES (${extendedList.size})",
                style = MaterialTheme.typography.labelMedium,
                color = colors.mutedText,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
              )
            }
            items(extendedList, key = { it.id }) { spec ->
              ProfessionCard(
                spec = spec,
                isActive = spec.id == activeProfessionId,
                onClick = { onSelectProfessionAndOpenTools(spec) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ProfessionCard(
  spec: ProfessionSpec,
  isActive: Boolean,
  onClick: () -> Unit,
) {
  val colors = LocalMousomiColors.current
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(18.dp),
    color = if (isActive) NeonCyan.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
    border =
      BorderStroke(
        width = if (isActive) 1.5.dp else 1.dp,
        color = if (isActive) NeonCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
      ),
    modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).testTag("profession_card_${spec.id}"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "#${spec.number} ${spec.englishTitle}",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
          shape = CircleShape,
          color =
            when {
              isActive -> NeonGreen.copy(alpha = 0.18f)
              spec.disclaimer != SafetyDisclaimerType.NONE -> WarmAmber.copy(alpha = 0.16f)
              else -> colors.activeChipContainer
            },
        ) {
          Text(
            text =
              when {
                isActive -> "Active"
                spec.disclaimer != SafetyDisclaimerType.NONE -> "Advisory"
                else -> spec.workflowKind.label.substringBefore(' ')
              },
            style = MaterialTheme.typography.labelSmall,
            color =
              when {
                isActive -> NeonGreen
                spec.disclaimer != SafetyDisclaimerType.NONE -> WarmAmber
                else -> NeonCyan
              },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Text(
        text = spec.bengaliTitle,
        style = MaterialTheme.typography.labelMedium,
        color = NeonCyan.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = spec.tagline,
        style = MaterialTheme.typography.bodySmall,
        color = colors.mutedText,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
