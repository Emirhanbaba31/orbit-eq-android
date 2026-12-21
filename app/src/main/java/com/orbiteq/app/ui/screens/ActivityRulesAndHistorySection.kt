package com.orbiteq.app.ui.screens

import com.orbiteq.app.ui.components.FoldSection
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.TrackActivityEntry
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.components.ControlShape
import com.orbiteq.app.ui.components.SectionCard
import com.orbiteq.app.ui.components.TonalButton
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.localizedSpectralTag
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import java.util.Locale

@Composable
internal fun AppSmartRulesCard(
    uiState: OrbitUiState,
    rules: List<AppRule>,
    onAddActiveAppRule: (String, String) -> Unit,
    onEditRule: (AppRule) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val activePkg = uiState.nowPlaying.packageName
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotEmpty() }
    val activePkgToAdd = activePkg?.takeIf { pkg ->
        uiState.settings.appRules.keys.none { it.trim().lowercase(Locale.ROOT) == pkg }
    }
    val activeDisplayName = uiState.nowPlaying.appName.trim().ifEmpty { activePkg.orEmpty() }

    FoldSection(
        title = stringResource(R.string.rules_section_title),
        summary = if (rules.isEmpty()) "" else stringResource(R.string.count_rules_fmt, rules.size),
        testTag = "fold_rules",
    ) {
        if (activePkgToAdd != null) {
            TonalButton(
                text = stringResource(R.string.rules_add_active_app_fmt, activeDisplayName),
                onClick = { onAddActiveAppRule(activePkgToAdd, activeDisplayName) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
            HorizontalDivider(color = colors.borderHairline)
        }

        Column(modifier = Modifier.padding(top = 6.dp)) {
            rules.forEachIndexed { index, rule ->
                if (index > 0) HorizontalDivider(color = colors.borderHairline)
                val isBypass = rule.action == AppRuleAction.BYPASS
                val badgeText = if (isBypass) {
                    stringResource(R.string.rule_action_bypass)
                } else {
                    modeDisplayName(rule.mode)
                }
                val ruleCd = stringResource(R.string.rules_mode_cd_fmt, rule.displayName)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button, onClick = { onEditRule(rule) })
                        .semantics { contentDescription = "$ruleCd: $badgeText" }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = rule.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = rule.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OrbitStatusChip(
                        text = badgeText,
                        accentColor = if (isBypass) colors.danger else colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PinnedTracksCard(
    pinnedTracks: Map<String, PleasureMode>,
    historyByTrackKey: Map<String, TrackActivityEntry>,
    appRules: Map<String, AppRule>,
    onUnpin: (String, String, PleasureMode) -> Unit,
) {
    val colors = LocalOrbitColors.current
    val unpinCd = stringResource(R.string.pinned_unpin_cd)

    FoldSection(
        title = stringResource(R.string.pinned_tracks_title),
        summary = pinnedTracks.size.toString(),
        testTag = "fold_pinned",
    ) {
        Column(modifier = Modifier.padding(top = 6.dp)) {
            pinnedTracks.entries.forEachIndexed { index, (key, mode) ->
                if (index > 0) HorizontalDivider(color = colors.borderHairline)
                val parts = key.split('|', limit = 2)
                val pkg = parts.getOrElse(0) { "" }
                val rawTitle = parts.getOrElse(1) { key }
                val matchedEntry = historyByTrackKey[key]
                val displayTitle = matchedEntry?.trackTitle ?: rawTitle
                val normalizedPkg = pkg.trim().lowercase(Locale.ROOT)
                val ruleDisplayName = (
                    appRules[pkg] ?: appRules[normalizedPkg] ?: appRules.entries.firstOrNull { (rulePkg, _) ->
                        rulePkg.trim().lowercase(Locale.ROOT) == normalizedPkg
                    }?.value
                    )?.displayName?.takeIf { it.isNotBlank() }
                val displaySub = matchedEntry?.appName?.takeIf { it.isNotBlank() }
                    ?: ruleDisplayName
                    ?: pkg

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = displaySub,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OrbitStatusChip(
                        text = modeDisplayName(mode),
                        accentColor = colors.textSecondary,
                    )
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(role = Role.Button, onClick = { onUnpin(pkg, rawTitle, mode) })
                            .semantics { contentDescription = "$unpinCd: $displayTitle" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = OrbitIcons.PinFilled,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RecentActivityRowCard(
    entry: TrackActivityEntry,
    pinnedMode: PleasureMode?,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val pinCd = if (isPinned) {
        stringResource(R.string.pinned_unpin_cd)
    } else {
        stringResource(R.string.pin_track_cd)
    }
    val subtitle = listOf(entry.artist, entry.appName)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
        .ifBlank { entry.packageName }

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.trackTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OrbitStatusChip(
                        text = modeDisplayName(pinnedMode ?: entry.modeUsed),
                        accentColor = if (pinnedMode != null) colors.primaryAccent else colors.textSecondary,
                    )
                    OrbitStatusChip(
                        text = localizedSpectralTag(entry.spectralTag),
                        accentColor = colors.textSecondary,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Button, onClick = onTogglePin)
                    .semantics { contentDescription = "$pinCd: ${entry.trackTitle}" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isPinned) OrbitIcons.PinFilled else OrbitIcons.PinOutline,
                    contentDescription = null,
                    tint = if (isPinned) colors.primaryAccent else colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
internal fun AppRuleEditorDialog(
    rule: AppRule,
    onDismiss: () -> Unit,
    onSelectMode: (PleasureMode) -> Unit,
    onSelectBypass: () -> Unit,
    onRemoveRule: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val isBypassSelected = rule.action == AppRuleAction.BYPASS

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = ControlShape,
        title = {
            Text(
                text = stringResource(R.string.rules_edit_title_fmt, rule.displayName),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .selectableGroup(),
            ) {
                PleasureMode.entries.forEachIndexed { index, mode ->
                    if (index > 0) HorizontalDivider(color = colors.borderHairline)
                    val selected = !isBypassSelected && rule.mode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelectMode(mode) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = modeDisplayName(mode),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) colors.primaryAccent else colors.textSecondary,
                        )
                    }
                }

                HorizontalDivider(color = colors.borderHairline)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = isBypassSelected,
                            role = Role.RadioButton,
                            onClick = onSelectBypass,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.rule_action_bypass),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isBypassSelected) colors.danger else colors.textPrimary,
                    )
                }
            }
        },
        confirmButton = {
            TonalButton(
                text = stringResource(R.string.rules_remove_action),
                onClick = onRemoveRule,
                color = colors.danger,
            )
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.preset_dialog_cancel),
                onClick = onDismiss,
                color = colors.textSecondary,
            )
        },
    )
}
