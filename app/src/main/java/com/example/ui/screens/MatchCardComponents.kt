package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.CompetitionRegion
import com.example.data.model.MatchFixture
import com.example.engine.FullMatchForecast
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassFilterChip
import com.example.ui.components.GlassPill
import com.example.ui.components.ProbabilityTriBar
import com.example.ui.theme.LocalEfisGlass
import java.util.Locale

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search teams, leagues, fixtures...",
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(placeholder, color = glass.textSubtle, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search", tint = glass.textSecondary) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = glass.textSecondary)
                }
            }
        },
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = glass.glassFillElevated,
            unfocusedContainerColor = glass.glassFill,
            focusedBorderColor = glass.glassBorderTop.copy(alpha = 0.72f),
            unfocusedBorderColor = glass.glassBorderMid,
            focusedTextColor = glass.textPrimary,
            unfocusedTextColor = glass.textPrimary
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("search_input")
    )
}

@Composable
fun RegionFilterRow(
    selected: CompetitionRegion,
    onSelect: (CompetitionRegion) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompetitionRegion.entries.forEach { region ->
            GlassFilterChip(
                label = region.label,
                selected = selected == region,
                onClick = { onSelect(region) }
            )
        }
    }
}

@Composable
fun DateOffsetRow(
    selectedOffset: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = listOf(-1 to "Yesterday", 0 to "Today", 1 to "Tomorrow", 2 to "+2 Days")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (offset, label) ->
            GlassFilterChip(
                label = label,
                selected = selectedOffset == offset,
                onClick = { onSelect(offset) }
            )
        }
    }
}

@Composable
fun FixtureIntelligenceCard(
    fixture: MatchFixture,
    forecast: FullMatchForecast?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        elevation = if (fixture.isLive) com.example.ui.components.GlassElevation.ELEVATED else com.example.ui.components.GlassElevation.SURFACE,
        accentRim = fixture.isLive,
        padding = PaddingValues(15.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = fixture.competitionName.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = glass.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            when {
                fixture.isLive -> GlassPill(
                    text = fixture.statusDetail,
                    color = glass.live,
                    softBg = glass.liveSoft,
                    dotColor = glass.live
                )
                fixture.isCompleted -> GlassPill(
                    text = "FT",
                    color = glass.textSecondary,
                    softBg = glass.glassFillElevated
                )
                else -> GlassPill(
                    text = fixture.statusDetail.take(18),
                    color = glass.accent,
                    softBg = glass.accentSoft
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TeamBadgeName(
                name = fixture.homeTeam.shortName,
                abbr = fixture.homeTeam.abbreviation,
                logoUrl = fixture.homeTeam.logoUrl,
                elo = forecast?.homeElo?.toInt(),
                modifier = Modifier.weight(1f),
                alignEnd = false
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (fixture.isLive) glass.liveSoft else glass.glassFillElevated)
                    .border(
                        1.dp,
                        when {
                            fixture.isLive -> glass.live.copy(alpha = 0.45f)
                            fixture.isCompleted -> glass.bronzeBorder.copy(alpha = 0.55f)
                            else -> glass.glassBorderTop.copy(alpha = 0.40f)
                        },
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (fixture.homeScore != null && fixture.awayScore != null) {
                        "${fixture.homeScore} : ${fixture.awayScore}"
                    } else "VS",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (fixture.isLive) glass.live else glass.textPrimary
                )
            }

            TeamBadgeName(
                name = fixture.awayTeam.shortName,
                abbr = fixture.awayTeam.abbreviation,
                logoUrl = fixture.awayTeam.logoUrl,
                elo = forecast?.awayElo?.toInt(),
                modifier = Modifier.weight(1f),
                alignEnd = true
            )
        }

        if (forecast != null) {
            Spacer(Modifier.height(14.dp))
            ProbabilityTriBar(
                probs = forecast.calibratedProbs,
                homeLabel = fixture.homeTeam.abbreviation.take(4),
                awayLabel = fixture.awayTeam.abbreviation.take(4)
            )
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = String.format(
                        Locale.US,
                        "xG %.2f–%.2f · BTTS %d%%",
                        forecast.expectedHomeGoals,
                        forecast.expectedAwayGoals,
                        (forecast.bttsProb * 100).toInt()
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary
                )
                val tierColor = when (forecast.confidenceTier) {
                    "HIGH" -> glass.live
                    "MEDIUM" -> glass.accent
                    else -> glass.bronze
                }
                Text(
                    text = if (forecast.isPriorOnly) "PRIOR BASELINE" else "${forecast.confidenceTier} · ANALYSE →",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = tierColor
                )
            }
        }
    }
}

@Composable
private fun TeamBadgeName(
    name: String,
    abbr: String,
    logoUrl: String?,
    elo: Int?,
    alignEnd: Boolean,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (glass.isDark) glass.glassFillElevated else Color.White)
                .border(
                    1.dp,
                    if (alignEnd) glass.bronzeBorder.copy(alpha = 0.65f) else glass.glassBorderTop.copy(alpha = 0.45f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = name,
                    modifier = Modifier.size(24.dp).clip(CircleShape)
                )
            } else {
                Text(abbr.take(2), style = MaterialTheme.typography.labelSmall, color = glass.accent)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            color = glass.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start
        )
        if (elo != null) {
            Text(
                text = "Elo $elo",
                style = MaterialTheme.typography.labelSmall,
                color = glass.textSubtle
            )
        }
    }
}
