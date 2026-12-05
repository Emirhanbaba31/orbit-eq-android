package com.orbiteq.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbiteq.app.R
import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.AutoEqCatalog
import com.orbiteq.app.dsp.AutoEqOnlineIndex
import com.orbiteq.app.dsp.AutoEqParseResult
import com.orbiteq.app.dsp.CatalogCategory
import com.orbiteq.app.dsp.CatalogHeadphoneEntry
import com.orbiteq.app.dsp.OnlineAutoEqEntry
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.ui.OrbitGlassCard
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.components.ISO_31_LOG_FRACTIONS
import com.orbiteq.app.ui.components.buildCatmullRomPath
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.resolveOutputDeviceName
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.SpaceMonoTabularStyle
import java.util.Locale
import kotlin.math.abs

internal enum class AutoEqImportTab {
    CATALOG,
    FILE,
    PASTE,
}

@Composable
internal fun HeadphoneCompensationCard(
    uiState: OrbitUiState,
    onSelectProfile: (HeadphoneProfile) -> Unit,
    onSelectCustomProfile: (String) -> Unit,
    onDeleteCustomProfile: (String) -> Unit,
    onOpenAutoEqImport: () -> Unit,
    onDismissQ30Tip: () -> Unit,
    onSaveCurrentDeviceBundle: () -> Unit = {},
    onClearCurrentDeviceBundle: () -> Unit = {},
) {
    val colors = LocalOrbitColors.current
    val deleteCd = stringResource(R.string.autoeq_delete_cd)
    val showQ30Banner = (
        uiState.connectedDevice.isSoundcoreQ30 ||
            uiState.activeHeadphoneProfile == HeadphoneProfile.Q30_CLEAN_BASE ||
            uiState.activeHeadphoneProfile == HeadphoneProfile.Q30_SAFE_STACK
        ) && !uiState.settings.q30TipDismissed

    val deviceKey = AppRuleResolver.deviceKey(
        if (uiState.connectedDevice.name.isBlank() && uiState.connectedDevice.isSoundcoreQ30) {
            "Soundcore Life Q30"
        } else {
            uiState.connectedDevice.name
        },
        uiState.connectedDevice.isSpeaker,
    )
    val normalizedDeviceKey = deviceKey.trim().lowercase(Locale.ROOT)
    val hasSavedBundle = remember(uiState.settings.deviceDspBundles, normalizedDeviceKey) {
        uiState.settings.deviceDspBundles.keys.any { key ->
            key.trim().lowercase(Locale.ROOT) == normalizedDeviceKey
        }
    }
    val outputDeviceName = resolveOutputDeviceName(uiState.connectedDevice)

    val profiles = listOf(
        Triple(
            HeadphoneProfile.Q30_CLEAN_BASE,
            stringResource(R.string.profile_q30_clean_base),
            stringResource(R.string.profile_q30_clean_base_desc),
        ),
        Triple(
            HeadphoneProfile.Q30_SAFE_STACK,
            stringResource(R.string.profile_q30_safe_stack),
            stringResource(R.string.profile_q30_safe_stack_desc),
        ),
        Triple(
            HeadphoneProfile.FLAT_GENERIC,
            stringResource(R.string.profile_flat_generic),
            stringResource(R.string.profile_flat_generic_desc),
        ),
        Triple(
            HeadphoneProfile.PHONE_SPEAKER_SAFE,
            stringResource(R.string.profile_phone_speaker),
            stringResource(R.string.profile_phone_speaker_desc),
        ),
    )

    OrbitGlassCard(highlighted = uiState.connectedDevice.isSoundcoreQ30) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabelText(
                text = stringResource(R.string.headphone_profile_title),
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            if (uiState.connectedDevice.isSoundcoreQ30) {
                OrbitStatusChip(
                    text = stringResource(R.string.q30_detected_badge),
                    accentColor = colors.ionAccent,
                )
            }
        }

        AnimatedVisibility(visible = showQ30Banner) {
            Column {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, colors.borderActive),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = OrbitIcons.Headphones,
                                contentDescription = null,
                                tint = colors.ionAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.q30_tip_title),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary,
                                ),
                            )
                        }
                        Text(
                            text = stringResource(R.string.q30_tip_body),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.textSecondary,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            OutlinedButton(
                                onClick = onDismissQ30Tip,
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.borderActive),
                            ) {
                                Text(
                                    text = stringResource(R.string.q30_tip_dismiss),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 12.sp,
                                        color = colors.textPrimary,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            profiles.forEach { (profile, title, desc) ->
                val selected = uiState.activeCustomHeadphoneProfile == null &&
                    uiState.activeHeadphoneProfile == profile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) colors.surfaceElevated else colors.surface)
                        .border(
                            width = 1.dp,
                            color = if (selected) colors.borderActive else colors.borderHairline,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelectProfile(profile) },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            ),
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.textSecondary,
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = if (selected) OrbitIcons.CheckCircle else OrbitIcons.ChevronRight,
                        contentDescription = null,
                        tint = if (selected) colors.ionAccent else colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            uiState.settings.customHeadphoneProfiles.forEach { custom ->
                val selected = uiState.activeCustomHeadphoneProfile?.id == custom.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) colors.surfaceElevated else colors.surface)
                        .border(
                            width = 1.dp,
                            color = if (selected) colors.borderActive else colors.borderHairline,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelectCustomProfile(custom.id) },
                        )
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = custom.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OrbitStatusChip(
                            text = stringResource(R.string.autoeq_custom_badge, custom.sourceLabel),
                            accentColor = if (selected) colors.ionAccent else colors.textSecondary,
                        )
                        if (selected && custom.gains31Db.size == 31) {
                            HeadphoneCurveSparkline(
                                gains31Db = custom.gains31Db,
                                profileName = custom.name,
                                accentColor = colors.liveAudioPrimary,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    if (selected) {
                        Icon(
                            imageVector = OrbitIcons.CheckCircle,
                            contentDescription = null,
                            tint = colors.ionAccent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                role = Role.Button,
                                onClick = { onDeleteCustomProfile(custom.id) },
                            )
                            .semantics {
                                contentDescription = "$deleteCd ${custom.name}"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = OrbitIcons.Delete,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onOpenAutoEqImport,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colors.borderActive),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = OrbitIcons.Import,
                contentDescription = null,
                tint = colors.ionAccent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.autoeq_import_btn),
                style = MaterialTheme.typography.labelLarge.copy(
                    color = colors.textPrimary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (hasSavedBundle) colors.borderActive else colors.borderHairline,
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.device_bundle_title),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasSavedBundle) {
                        OrbitStatusChip(
                            text = stringResource(R.string.widget_status_active),
                            accentColor = colors.ionAccent,
                        )
                    }
                }

                Text(
                    text = if (hasSavedBundle) {
                        stringResource(R.string.device_bundle_desc_saved, outputDeviceName)
                    } else {
                        stringResource(R.string.device_bundle_desc_unsaved, outputDeviceName)
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = colors.textSecondary,
                    ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onSaveCurrentDeviceBundle,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("device_bundle_save_btn"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryAccent,
                            contentColor = colors.onPrimaryAccent,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = OrbitIcons.Save,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.device_bundle_save_btn),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (hasSavedBundle) {
                        OutlinedButton(
                            onClick = onClearCurrentDeviceBundle,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("device_bundle_clear_btn"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.65f)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.device_bundle_clear_btn),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 12.sp,
                                    color = colors.danger,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeadphoneCurveSparkline(
    gains31Db: List<Float>,
    profileName: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOrbitColors.current
    val sparklineCd = stringResource(R.string.autoeq_sparkline_cd_fmt, profileName)
    val xs = remember { FloatArray(31) }
    val ys = remember { FloatArray(31) }
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }

    val maxAbsDb = remember(gains31Db) {
        var peak = 6f
        for (i in 0 until minOf(31, gains31Db.size)) {
            val v = gains31Db[i]
            if (v.isFinite()) {
                val mag = abs(v).coerceAtMost(15f)
                if (mag > peak) peak = mag
            }
        }
        peak
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.background.copy(alpha = 0.55f))
            .border(1.dp, colors.borderHairline, RoundedCornerShape(8.dp))
            .testTag("headphone_curve_sparkline")
            .semantics {
                contentDescription = sparklineCd
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val padX = 4.dp.toPx()
        val padY = 4.dp.toPx()
        val plotW = (w - padX * 2f).coerceAtLeast(1f)
        val plotH = (h - padY * 2f).coerceAtLeast(1f)
        val zeroY = padY + plotH * 0.5f

        for (i in 0 until 31) {
            xs[i] = padX + ISO_31_LOG_FRACTIONS[i] * plotW
            val raw = gains31Db.getOrElse(i) { 0f }
            val safeDb = if (raw.isFinite()) raw.coerceIn(-maxAbsDb, maxAbsDb) else 0f
            val norm = ((maxAbsDb - safeDb) / (2f * maxAbsDb)).coerceIn(0f, 1f)
            ys[i] = padY + norm * plotH
        }

        buildCatmullRomPath(
            xs = xs,
            ys = ys,
            minY = padY,
            maxY = h - padY,
            outPath = curvePath,
        )
        fillPath.reset()
        fillPath.addPath(curvePath)
        fillPath.lineTo(xs[30], zeroY)
        fillPath.lineTo(xs[0], zeroY)
        fillPath.close()

        drawLine(
            color = colors.gridMajor,
            start = Offset(padX, zeroY),
            end = Offset(w - padX, zeroY),
            strokeWidth = 0.75.dp.toPx(),
        )
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.24f),
                    Color.Transparent,
                ),
                startY = padY,
                endY = h - padY,
            ),
        )
        drawPath(
            path = curvePath,
            color = accentColor,
            style = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
internal fun AutoEqImportDialog(
    onDismiss: () -> Unit,
    onSelectCatalogEntry: (CatalogHeadphoneEntry) -> Unit,
    onPickFile: () -> Unit,
    onImportPastedText: (String, String) -> AutoEqParseResult,
    onlineAutoEqEntries: List<OnlineAutoEqEntry> = emptyList(),
    isRefreshingOnlineIndex: Boolean = false,
    isDownloadingOnlineProfile: Boolean = false,
    onRefreshOnlineAutoEqIndex: () -> Unit = {},
    onImportOnlineAutoEqEntry: (OnlineAutoEqEntry, (Boolean) -> Unit) -> Unit = { _, _ -> },
) {
    val colors = LocalOrbitColors.current
    var selectedTab by rememberSaveable { mutableStateOf(AutoEqImportTab.CATALOG) }
    var useOnlineCatalog by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var rawTextInput by rememberSaveable { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val selectedCategory = remember(selectedCategoryName) {
        selectedCategoryName?.let { name ->
            CatalogCategory.entries.firstOrNull { it.name == name }
        }
    }
    val filteredCatalogEntries = remember(searchQuery, selectedCategory) {
        AutoEqCatalog.filter(searchQuery, selectedCategory)
    }
    val filteredOnlineEntries = remember(onlineAutoEqEntries, searchQuery, useOnlineCatalog) {
        if (!useOnlineCatalog || onlineAutoEqEntries.isEmpty()) {
            emptyList()
        } else {
            AutoEqOnlineIndex.search(onlineAutoEqEntries, searchQuery, limit = 60)
        }
    }

    val emptyNameError = stringResource(R.string.autoeq_error_empty_name)
    val invalidFormatError = stringResource(R.string.autoeq_error_invalid_format)

    val tabs = listOf(
        AutoEqImportTab.CATALOG to stringResource(R.string.autoeq_tab_catalog),
        AutoEqImportTab.FILE to stringResource(R.string.autoeq_tab_file),
        AutoEqImportTab.PASTE to stringResource(R.string.autoeq_tab_paste),
    )
    val categoryFilters = listOf(
        null to stringResource(R.string.autoeq_cat_all),
        CatalogCategory.Q30 to stringResource(R.string.autoeq_cat_q30),
        CatalogCategory.OVER_EAR to stringResource(R.string.autoeq_cat_over_ear),
        CatalogCategory.TWS to stringResource(R.string.autoeq_cat_tws),
        CatalogCategory.IEM to stringResource(R.string.autoeq_cat_iem),
        CatalogCategory.STUDIO to stringResource(R.string.autoeq_cat_studio),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = stringResource(R.string.autoeq_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(
                    color = colors.textPrimary,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tabs.forEach { (tab, label) ->
                        val selected = tab == selectedTab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.primaryAccent else colors.surface)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.borderActive else colors.borderHairline,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .selectable(
                                    selected = selected,
                                    role = Role.Tab,
                                    onClick = {
                                        selectedTab = tab
                                        errorMessage = null
                                    },
                                )
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                                ),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Keep validation feedback pinned above scroll area so it remains visible with IME open
                val currentError = errorMessage
                if (selectedTab == AutoEqImportTab.PASTE && !currentError.isNullOrBlank()) {
                    Text(
                        text = currentError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("autoeq_paste_error"),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = colors.danger,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }

                when (selectedTab) {
                    AutoEqImportTab.CATALOG -> {
                        val clearSearchCd = stringResource(R.string.autoeq_catalog_clear_search_cd)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val curatedSelected = !useOnlineCatalog
                            val onlineSelected = useOnlineCatalog

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("catalog_source_curated")
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (curatedSelected) colors.primaryAccent else colors.surface)
                                    .border(
                                        width = 1.dp,
                                        color = if (curatedSelected) colors.borderActive else colors.borderHairline,
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .selectable(
                                        selected = curatedSelected,
                                        role = Role.Tab,
                                        onClick = { useOnlineCatalog = false },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.autoeq_tab_curated),
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (curatedSelected) colors.onPrimaryAccent else colors.textSecondary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("catalog_source_online")
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (onlineSelected) colors.primaryAccent else colors.surface)
                                    .border(
                                        width = 1.dp,
                                        color = if (onlineSelected) colors.borderActive else colors.borderHairline,
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .selectable(
                                        selected = onlineSelected,
                                        role = Role.Tab,
                                        onClick = { useOnlineCatalog = true },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.autoeq_tab_online_fmt,
                                        onlineAutoEqEntries.size,
                                    ),
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (onlineSelected) colors.onPrimaryAccent else colors.textSecondary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { if (it.length <= 60) searchQuery = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.autoeq_catalog_search_hint),
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(
                                                role = Role.Button,
                                                onClick = { searchQuery = "" },
                                            )
                                            .semantics {
                                                contentDescription = clearSearchCd
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = OrbitIcons.Close,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("catalog_search_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                focusedBorderColor = colors.ionAccent,
                                unfocusedBorderColor = colors.borderHairline,
                                cursorColor = colors.ionAccent,
                            ),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!useOnlineCatalog) {
                                Text(
                                    text = stringResource(R.string.autoeq_catalog_hint),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.textSecondary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .selectableGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    categoryFilters.forEach { (category, label) ->
                                        val selected = category == selectedCategory
                                        val chipTag = "catalog_cat_${category?.name?.lowercase(Locale.ROOT) ?: "all"}"
                                        Box(
                                            modifier = Modifier
                                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                .testTag(chipTag)
                                                .selectable(
                                                    selected = selected,
                                                    role = Role.RadioButton,
                                                    onClick = { selectedCategoryName = category?.name },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (selected) colors.primaryAccent else colors.surface)
                                                    .border(
                                                        width = 1.dp,
                                                        color = if (selected) colors.borderActive else colors.borderHairline,
                                                        shape = RoundedCornerShape(999.dp),
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = SpaceMonoTabularStyle.copy(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (selected) colors.onPrimaryAccent else colors.textSecondary,
                                                    ),
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.autoeq_catalog_count_fmt, filteredCatalogEntries.size),
                                    style = SpaceMonoTabularStyle.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textMuted,
                                    ),
                                    maxLines = 1,
                                )

                                if (filteredCatalogEntries.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.autoeq_catalog_empty),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = colors.textSecondary,
                                        ),
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                } else {
                                    filteredCatalogEntries.forEach { entry ->
                                        val categoryLabel = catalogCategoryLabel(entry.category)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("catalog_entry_${entry.catalogId}")
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(colors.surface)
                                                .border(1.dp, colors.borderHairline, RoundedCornerShape(12.dp))
                                                .clickable(
                                                    role = Role.Button,
                                                    onClick = { onSelectCatalogEntry(entry) },
                                                )
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = entry.name,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colors.textPrimary,
                                                    ),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${entry.brand} · $categoryLabel",
                                                    style = SpaceMonoTabularStyle.copy(
                                                        fontSize = 10.sp,
                                                        color = colors.textMuted,
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = OrbitIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = colors.ionAccent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onRefreshOnlineAutoEqIndex,
                                    enabled = !isRefreshingOnlineIndex,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("autoeq_online_refresh_btn"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colors.borderActive),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = OrbitIcons.Reset,
                                        contentDescription = null,
                                        tint = colors.ionAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isRefreshingOnlineIndex) {
                                            stringResource(R.string.autoeq_online_refreshing)
                                        } else {
                                            stringResource(R.string.autoeq_online_refresh_btn)
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontSize = 12.sp,
                                            color = colors.textPrimary,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                if (isDownloadingOnlineProfile) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.primaryAccent.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, colors.borderActive),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.autoeq_online_loading_profile),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.ionAccent,
                                            ),
                                        )
                                    }
                                }

                                if (onlineAutoEqEntries.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.autoeq_online_empty),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = colors.textSecondary,
                                        ),
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                } else {
                                    Text(
                                        text = stringResource(
                                            R.string.autoeq_catalog_count_fmt,
                                            filteredOnlineEntries.size,
                                        ),
                                        style = SpaceMonoTabularStyle.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textMuted,
                                        ),
                                        maxLines = 1,
                                    )

                                    if (filteredOnlineEntries.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.autoeq_catalog_empty),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = colors.textSecondary,
                                            ),
                                            modifier = Modifier.padding(vertical = 12.dp),
                                        )
                                    } else {
                                        filteredOnlineEntries.forEach { entry ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .testTag("online_catalog_entry_${entry.id}")
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(colors.surface)
                                                    .border(1.dp, colors.borderHairline, RoundedCornerShape(12.dp))
                                                    .clickable(
                                                        enabled = !isDownloadingOnlineProfile,
                                                        role = Role.Button,
                                                        onClick = {
                                                            onImportOnlineAutoEqEntry(entry) { ok ->
                                                                if (ok) onDismiss()
                                                            }
                                                        },
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Text(
                                                        text = entry.name,
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.textPrimary,
                                                        ),
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    OrbitStatusChip(
                                                        text = entry.source,
                                                        accentColor = colors.ionAccent,
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Icon(
                                                    imageVector = OrbitIcons.ChevronRight,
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
                    }

                    AutoEqImportTab.FILE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.autoeq_file_hint),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = colors.textSecondary,
                                ),
                            )
                            Button(
                                onClick = onPickFile,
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
                                    imageVector = OrbitIcons.Import,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.autoeq_file_pick_btn),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    AutoEqImportTab.PASTE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.autoeq_paste_helper),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = colors.textSecondary,
                                ),
                            )

                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = {
                                    if (it.length <= 60) {
                                        nameInput = it
                                        errorMessage = null
                                    }
                                },
                                singleLine = true,
                                label = {
                                    Text(text = stringResource(R.string.autoeq_name_label))
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.autoeq_name_hint),
                                        color = colors.textMuted,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedBorderColor = colors.ionAccent,
                                    unfocusedBorderColor = colors.borderHairline,
                                    focusedLabelColor = colors.ionAccent,
                                    unfocusedLabelColor = colors.textSecondary,
                                    cursorColor = colors.ionAccent,
                                ),
                            )

                            OutlinedTextField(
                                value = rawTextInput,
                                onValueChange = {
                                    rawTextInput = it
                                    errorMessage = null
                                },
                                minLines = 4,
                                maxLines = 7,
                                label = {
                                    Text(text = stringResource(R.string.autoeq_text_label))
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.autoeq_text_hint),
                                        color = colors.textMuted,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedBorderColor = colors.ionAccent,
                                    unfocusedBorderColor = colors.borderHairline,
                                    focusedLabelColor = colors.ionAccent,
                                    unfocusedLabelColor = colors.textSecondary,
                                    cursorColor = colors.ionAccent,
                                ),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (selectedTab == AutoEqImportTab.PASTE) {
                Button(
                    onClick = {
                        val trimmedName = nameInput.trim()
                        if (trimmedName.isEmpty()) {
                            errorMessage = emptyNameError
                            return@Button
                        }
                        val result = onImportPastedText(trimmedName, rawTextInput)
                        if (result is AutoEqParseResult.Error) {
                            errorMessage = invalidFormatError
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryAccent,
                        contentColor = colors.onPrimaryAccent,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.autoeq_import_save),
                        maxLines = 1,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.autoeq_import_cancel),
                    color = colors.textSecondary,
                )
            }
        },
    )
}

@Composable
internal fun catalogCategoryLabel(category: CatalogCategory): String = when (category) {
    CatalogCategory.Q30 -> stringResource(R.string.autoeq_cat_q30)
    CatalogCategory.OVER_EAR -> stringResource(R.string.autoeq_cat_over_ear)
    CatalogCategory.TWS -> stringResource(R.string.autoeq_cat_tws)
    CatalogCategory.IEM -> stringResource(R.string.autoeq_cat_iem)
    CatalogCategory.STUDIO -> stringResource(R.string.autoeq_cat_studio)
}
