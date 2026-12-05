package com.orbiteq.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.TrackActivityEntry
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.localizedSpectralTag
import com.orbiteq.app.ui.modeDisplayName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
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

    OrbitGlassCard {
        SectionLabelText(text = stringResource(R.string.rules_section_title))
        Spacer(modifier = Modifier.height(10.dp))

        if (activePkgToAdd != null) {
            Button(
                onClick = { onAddActiveAppRule(activePkgToAdd, activeDisplayName) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
            ) {
                Icon(
                    imageVector = OrbitIcons.Save,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.rules_add_active_app_fmt, activeDisplayName),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rules.forEach { rule ->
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderHairline, RoundedCornerShape(12.dp))
                        .clickable(
                            role = Role.Button,
                            onClick = { onEditRule(rule) },
                        )
                        .semantics {
                            contentDescription = "$ruleCd: $badgeText"
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = rule.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = rule.packageName,
                            style = SpaceMonoTabularStyle.copy(
                                fontSize = 10.sp,
                                color = colors.textMuted,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OrbitStatusChip(
                        text = badgeText,
                        accentColor = if (isBypass) colors.danger else colors.ionAccent,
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

    OrbitGlassCard {
        SectionLabelText(text = stringResource(R.string.pinned_tracks_title))
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pinnedTracks.entries.forEach { (key, mode) ->
                val parts = key.split('|', limit = 2)
                val pkg = parts.getOrElse(0) { "" }
                val rawTitle = parts.getOrElse(1) { key }
                val matchedEntry = historyByTrackKey[key]
                val displayTitle = matchedEntry?.trackTitle ?: rawTitle
                val normalizedPkg = pkg.trim().lowercase(Locale.ROOT)
                val ruleDisplayName = (appRules[pkg] ?: appRules[normalizedPkg] ?: appRules.entries.firstOrNull { (rulePkg, _) ->
                    rulePkg.trim().lowercase(Locale.ROOT) == normalizedPkg
                }?.value)?.displayName?.takeIf { it.isNotBlank() }
                val displaySub = matchedEntry?.appName?.takeIf { it.isNotBlank() }
                    ?: ruleDisplayName
                    ?: pkg

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderActive, RoundedCornerShape(12.dp))
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = displaySub,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.textSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    OrbitStatusChip(
                        text = modeDisplayName(mode),
                        accentColor = colors.ionAccent,
                    )
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                role = Role.Button,
                                onClick = { onUnpin(pkg, rawTitle, mode) },
                            )
                            .semantics {
                                contentDescription = "$unpinCd: $displayTitle"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = OrbitIcons.PinFilled,
                            contentDescription = null,
                            tint = colors.ionAccent,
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

    OrbitGlassCard(
        highlighted = isPinned,
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.trackTitle,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = colors.textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OrbitStatusChip(
                        text = modeDisplayName(pinnedMode ?: entry.modeUsed),
                        accentColor = colors.ionAccent,
                    )
                    OrbitStatusChip(
                        text = localizedSpectralTag(entry.spectralTag),
                        accentColor = colors.textSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isPinned) colors.primaryAccent.copy(alpha = 0.16f) else colors.surface,
                    )
                    .border(
                        width = 1.dp,
                        color = if (isPinned) colors.borderActive else colors.borderHairline,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable(
                        role = Role.Button,
                        onClick = onTogglePin,
                    )
                    .semantics {
                        contentDescription = "$pinCd: ${entry.trackTitle}"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isPinned) OrbitIcons.PinFilled else OrbitIcons.PinOutline,
                    contentDescription = null,
                    tint = if (isPinned) colors.ionAccent else colors.textSecondary,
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
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = stringResource(R.string.rules_edit_title_fmt, rule.displayName),
                style = MaterialTheme.typography.titleLarge.copy(
                    color = colors.textPrimary,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PleasureMode.entries.forEach { mode ->
                    val selected = !isBypassSelected && rule.mode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.primaryAccent else colors.surface)
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.borderActive else colors.borderHairline,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelectMode(mode) },
                            )
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = modeDisplayName(mode),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (selected) colors.onPrimaryAccent else colors.textPrimary,
                            ),
                        )
                        if (selected) {
                            Icon(
                                imageVector = OrbitIcons.CheckCircle,
                                contentDescription = null,
                                tint = colors.onPrimaryAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isBypassSelected) colors.danger.copy(alpha = 0.22f) else colors.surface,
                        )
                        .border(
                            width = if (isBypassSelected) 1.5.dp else 1.dp,
                            color = if (isBypassSelected) colors.danger else colors.borderHairline,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .selectable(
                            selected = isBypassSelected,
                            role = Role.RadioButton,
                            onClick = onSelectBypass,
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.rule_action_bypass),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        ),
                    )
                    if (isBypassSelected) {
                        Icon(
                            imageVector = OrbitIcons.CheckCircle,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onRemoveRule,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.rules_remove_action),
                    color = colors.danger,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.preset_dialog_cancel),
                    color = colors.textSecondary,
                )
            }
        },
    )
}
