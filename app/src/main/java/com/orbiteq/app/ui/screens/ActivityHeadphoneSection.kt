package com.orbiteq.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.orbiteq.app.ui.OrbitStatusChip
import com.orbiteq.app.ui.SectionLabelText
import com.orbiteq.app.ui.components.ISO_31_LOG_FRACTIONS
import com.orbiteq.app.ui.components.PlaneShape
import com.orbiteq.app.ui.components.TiniSection
import com.orbiteq.app.ui.components.WordButton
import com.orbiteq.app.ui.components.WordChoiceRow
import com.orbiteq.app.ui.icons.OrbitIcons
import com.orbiteq.app.ui.resolveOutputDeviceName
import com.orbiteq.app.ui.theme.LocalOrbitColors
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

    TiniSection(highlighted = uiState.connectedDevice.isSoundcoreQ30) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    accentColor = colors.primaryAccent,
                )
            }
        }

        AnimatedVisibility(visible = showQ30Banner) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.q30_tip_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.primaryAccent,
                )
                Text(
                    text = stringResource(R.string.q30_tip_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                WordButton(
                    text = stringResource(R.string.q30_tip_dismiss),
                    onClick = onDismissQ30Tip,
                )
                HorizontalDivider(color = colors.borderHairline)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .selectableGroup(),
        ) {
            profiles.forEachIndexed { index, (profile, title, desc) ->
                if (index > 0) HorizontalDivider(color = colors.borderHairline)
                val selected = uiState.activeCustomHeadphoneProfile == null &&
                    uiState.activeHeadphoneProfile == profile
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelectProfile(profile) },
                        )
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selected) colors.primaryAccent else colors.textPrimary,
                    )
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }

            uiState.settings.customHeadphoneProfiles.forEach { custom ->
                HorizontalDivider(color = colors.borderHairline)
                val selected = uiState.activeCustomHeadphoneProfile?.id == custom.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelectCustomProfile(custom.id) },
                        )
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = custom.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) colors.primaryAccent else colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OrbitStatusChip(
                            text = stringResource(R.string.autoeq_custom_badge, custom.sourceLabel),
                            accentColor = if (selected) colors.primaryAccent else colors.textSecondary,
                        )
                        if (selected && custom.gains31Db.size == 31) {
                            HeadphoneCurveSparkline(
                                gains31Db = custom.gains31Db,
                                profileName = custom.name,
                                accentColor = colors.primaryAccent,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable(role = Role.Button, onClick = { onDeleteCustomProfile(custom.id) })
                            .semantics { contentDescription = "$deleteCd ${custom.name}" },
                        contentAlignment = Alignment.CenterEnd,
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

        HorizontalDivider(color = colors.borderHairline)

        WordButton(
            text = stringResource(R.string.autoeq_import_btn),
            onClick = onOpenAutoEqImport,
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider(color = colors.borderHairline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.device_bundle_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasSavedBundle) {
                    OrbitStatusChip(
                        text = stringResource(R.string.widget_status_active),
                        accentColor = colors.primaryAccent,
                    )
                }
            }

            Text(
                text = if (hasSavedBundle) {
                    stringResource(R.string.device_bundle_desc_saved, outputDeviceName)
                } else {
                    stringResource(R.string.device_bundle_desc_unsaved, outputDeviceName)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WordButton(
                    text = stringResource(R.string.device_bundle_save_btn),
                    onClick = onSaveCurrentDeviceBundle,
                    modifier = Modifier.testTag("device_bundle_save_btn"),
                )
                if (hasSavedBundle) {
                    WordButton(
                        text = stringResource(R.string.device_bundle_clear_btn),
                        onClick = onClearCurrentDeviceBundle,
                        modifier = Modifier.testTag("device_bundle_clear_btn"),
                        color = colors.danger,
                    )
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
            .height(32.dp)
            .testTag("headphone_curve_sparkline")
            .semantics { contentDescription = sparklineCd },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas

        val padY = 4.dp.toPx()
        val plotH = (h - padY * 2f).coerceAtLeast(1f)
        val zeroY = padY + plotH * 0.5f

        for (i in 0 until 31) {
            xs[i] = ISO_31_LOG_FRACTIONS[i] * w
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

        drawLine(
            color = colors.gridMajor,
            start = Offset(0f, zeroY),
            end = Offset(w, zeroY),
            strokeWidth = 1.dp.toPx(),
        )
        drawPath(
            path = curvePath,
            color = accentColor,
            style = Stroke(
                width = 1.8.dp.toPx(),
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
    val sourceOptions = listOf(
        false to stringResource(R.string.autoeq_tab_curated),
        true to stringResource(R.string.autoeq_tab_online_fmt, onlineAutoEqEntries.size),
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
        shape = PlaneShape,
        title = {
            Text(
                text = stringResource(R.string.autoeq_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WordChoiceRow(
                    options = tabs,
                    selectedOption = selectedTab,
                    onSelect = { tab ->
                        selectedTab = tab
                        errorMessage = null
                    },
                    role = Role.Tab,
                )

                val currentError = errorMessage
                if (selectedTab == AutoEqImportTab.PASTE && !currentError.isNullOrBlank()) {
                    Text(
                        text = currentError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("autoeq_paste_error"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                }

                when (selectedTab) {
                    AutoEqImportTab.CATALOG -> {
                        val clearSearchCd = stringResource(R.string.autoeq_catalog_clear_search_cd)

                        WordChoiceRow(
                            options = sourceOptions,
                            selectedOption = useOnlineCatalog,
                            onSelect = { useOnlineCatalog = it },
                            optionTestTag = { online ->
                                if (online) "catalog_source_online" else "catalog_source_curated"
                            },
                            role = Role.Tab,
                        )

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
                                            .clickable(role = Role.Button, onClick = { searchQuery = "" })
                                            .semantics { contentDescription = clearSearchCd },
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
                                focusedBorderColor = colors.primaryAccent,
                                unfocusedBorderColor = colors.borderHairline,
                                cursorColor = colors.primaryAccent,
                            ),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!useOnlineCatalog) {
                                Text(
                                    text = stringResource(R.string.autoeq_catalog_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .selectableGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    categoryFilters.forEach { (category, label) ->
                                        val selected = category == selectedCategory
                                        val chipTag = "catalog_cat_${category?.name?.lowercase(Locale.ROOT) ?: "all"}"
                                        Box(
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag(chipTag)
                                                .selectable(
                                                    selected = selected,
                                                    role = Role.RadioButton,
                                                    onClick = { selectedCategoryName = category?.name },
                                                )
                                                .drawBehind {
                                                    val stroke = if (selected) 3.dp.toPx() else 1.dp.toPx()
                                                    drawLine(
                                                        color = if (selected) colors.primaryAccent else colors.gridMajor,
                                                        start = Offset(0f, size.height - 2.dp.toPx()),
                                                        end = Offset(size.width, size.height - 2.dp.toPx()),
                                                        strokeWidth = stroke,
                                                    )
                                                }
                                                .padding(horizontal = 4.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                ),
                                                color = if (selected) colors.textPrimary else colors.textSecondary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.autoeq_catalog_count_fmt, filteredCatalogEntries.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                )

                                if (filteredCatalogEntries.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.autoeq_catalog_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                } else {
                                    filteredCatalogEntries.forEachIndexed { index, entry ->
                                        if (index > 0) HorizontalDivider(color = colors.borderHairline)
                                        val categoryLabel = catalogCategoryLabel(entry.category)
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .testTag("catalog_entry_${entry.catalogId}")
                                                .clickable(role = Role.Button, onClick = { onSelectCatalogEntry(entry) })
                                                .padding(vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = entry.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colors.textPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${entry.brand} · $categoryLabel",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            } else {
                                SectionActionText(
                                    text = if (isRefreshingOnlineIndex) {
                                        stringResource(R.string.autoeq_online_refreshing)
                                    } else {
                                        stringResource(R.string.autoeq_online_refresh_btn)
                                    },
                                    enabled = !isRefreshingOnlineIndex,
                                    onClick = onRefreshOnlineAutoEqIndex,
                                    modifier = Modifier.testTag("autoeq_online_refresh_btn"),
                                )

                                if (isDownloadingOnlineProfile) {
                                    Text(
                                        text = stringResource(R.string.autoeq_online_loading_profile),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.primaryAccent,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                }

                                if (onlineAutoEqEntries.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.autoeq_online_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.autoeq_catalog_count_fmt, filteredOnlineEntries.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted,
                                        maxLines = 1,
                                    )

                                    if (filteredOnlineEntries.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.autoeq_catalog_empty),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary,
                                            modifier = Modifier.padding(vertical = 12.dp),
                                        )
                                    } else {
                                        filteredOnlineEntries.forEachIndexed { index, entry ->
                                            if (index > 0) HorizontalDivider(color = colors.borderHairline)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .testTag("online_catalog_entry_${entry.id}")
                                                    .clickable(
                                                        enabled = !isDownloadingOnlineProfile,
                                                        role = Role.Button,
                                                        onClick = {
                                                            onImportOnlineAutoEqEntry(entry) { ok ->
                                                                if (ok) onDismiss()
                                                            }
                                                        },
                                                    )
                                                    .padding(vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = entry.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = colors.textPrimary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                OrbitStatusChip(
                                                    text = entry.source,
                                                    accentColor = colors.primaryAccent,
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
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.autoeq_file_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                            Button(
                                onClick = onPickFile,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                shape = PlaneShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryAccent,
                                    contentColor = colors.onPrimaryAccent,
                                ),
                            ) {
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
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.autoeq_paste_helper),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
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
                                label = { Text(text = stringResource(R.string.autoeq_name_label)) },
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
                                    focusedBorderColor = colors.primaryAccent,
                                    unfocusedBorderColor = colors.borderHairline,
                                    focusedLabelColor = colors.primaryAccent,
                                    unfocusedLabelColor = colors.textSecondary,
                                    cursorColor = colors.primaryAccent,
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
                                label = { Text(text = stringResource(R.string.autoeq_text_label)) },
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
                                    focusedBorderColor = colors.primaryAccent,
                                    unfocusedBorderColor = colors.borderHairline,
                                    focusedLabelColor = colors.primaryAccent,
                                    unfocusedLabelColor = colors.textSecondary,
                                    cursorColor = colors.primaryAccent,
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
                    shape = PlaneShape,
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
            WordButton(
                text = stringResource(R.string.autoeq_import_cancel),
                onClick = onDismiss,
                color = colors.textSecondary,
            )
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

private fun buildCatmullRomPath(
    xs: FloatArray,
    ys: FloatArray,
    minY: Float,
    maxY: Float,
    outPath: Path,
) {
    outPath.reset()
    val count = minOf(xs.size, ys.size)
    if (count == 0) return
    outPath.moveTo(xs[0], ys[0].coerceIn(minY, maxY))
    if (count == 1) return

    for (i in 0 until count - 1) {
        val p0x = xs[(i - 1).coerceAtLeast(0)]
        val p0y = ys[(i - 1).coerceAtLeast(0)]
        val p1x = xs[i]
        val p1y = ys[i]
        val p2x = xs[i + 1]
        val p2y = ys[i + 1]
        val p3x = xs[(i + 2).coerceAtMost(count - 1)]
        val p3y = ys[(i + 2).coerceAtMost(count - 1)]

        val cp1x = p1x + (p2x - p0x) / 6f
        val cp1y = (p1y + (p2y - p0y) / 6f).coerceIn(minY, maxY)
        val cp2x = p2x - (p3x - p1x) / 6f
        val cp2y = (p2y - (p3y - p1y) / 6f).coerceIn(minY, maxY)
        outPath.cubicTo(cp1x, cp1y, cp2x, cp2y, p2x, p2y.coerceIn(minY, maxY))
    }
}
