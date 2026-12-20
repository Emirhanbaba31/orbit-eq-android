package com.orbiteq.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbiteq.app.R
import com.orbiteq.app.data.HistoryCodec
import com.orbiteq.app.dsp.ParametricBiquadEvaluator
import com.orbiteq.app.dsp.ParametricFilter
import com.orbiteq.app.dsp.ParametricFilterType
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.UserParametricBand
import com.orbiteq.app.ui.theme.LocalOrbitColors
import com.orbiteq.app.ui.theme.ReadoutStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

private const val PEQ_MIN_HZ = 20f
private const val PEQ_MAX_HZ = 18000f
private const val PEQ_MIN_GAIN_DB = -12f
private const val PEQ_MAX_GAIN_DB = 12f
private const val PEQ_MIN_Q = 0.3f
private const val PEQ_MAX_Q = 10.0f

private fun freqToLogUnit(freqHz: Float): Float {
    val clamped = freqHz.coerceIn(PEQ_MIN_HZ, PEQ_MAX_HZ)
    return ((log2(clamped) - log2(PEQ_MIN_HZ)) / (log2(PEQ_MAX_HZ) - log2(PEQ_MIN_HZ))).coerceIn(0f, 1f)
}

private fun logUnitToFreq(unit: Float): Float {
    val t = unit.coerceIn(0f, 1f)
    return (PEQ_MIN_HZ * (PEQ_MAX_HZ / PEQ_MIN_HZ).pow(t)).coerceIn(PEQ_MIN_HZ, PEQ_MAX_HZ)
}

private fun formatFreqCompact(freqHz: Float): String = if (freqHz >= 1000f) {
    String.format(Locale.getDefault(), "%.2fk", freqHz / 1000f).replace(Regex("[.,]00k"), "k")
} else {
    "${freqHz.roundToInt()} Hz"
}

@Composable
fun ParametricEqEditorDialog(
    enabled: Boolean,
    bands: List<UserParametricBand>,
    onEnabledChange: (Boolean) -> Unit,
    onBandsChange: (List<UserParametricBand>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val haptic = LocalHapticFeedback.current
    var selectedBandId by remember(bands) {
        mutableStateOf(bands.firstOrNull()?.id)
    }
    val selectedBand = bands.firstOrNull { it.id == selectedBandId } ?: bands.firstOrNull()

    fun updateBand(updated: UserParametricBand) {
        onBandsChange(bands.map { if (it.id == updated.id) updated else it })
    }

    fun addBand(
        type: ParametricFilterType = ParametricFilterType.PK,
        freqHz: Float = 1000f,
        gainDb: Float = -2.0f,
        q: Float = 2.0f,
    ) {
        if (bands.size >= HistoryCodec.MAX_USER_PEQ_BANDS) return
        val newBand = UserParametricBand(
            id = UUID.randomUUID().toString(),
            enabled = true,
            type = type,
            freqHz = freqHz,
            gainDb = gainDb,
            q = q,
        )
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onBandsChange(bands + newBand)
        selectedBandId = newBand.id
        if (!enabled) onEnabledChange(true)
    }

    fun deleteBand(id: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val remaining = bands.filterNot { it.id == id }
        onBandsChange(remaining)
        selectedBandId = remaining.firstOrNull()?.id
    }

    val curve31 = remember(bands, enabled) {
        if (!enabled || bands.isEmpty()) {
            List(31) { 0f }
        } else {
            val activeFilters = bands
                .filter { it.enabled && abs(it.gainDb) >= 0.05f }
                .map {
                    ParametricFilter(
                        type = it.type,
                        freqHz = it.freqHz.toDouble(),
                        gainDb = it.gainDb.toDouble(),
                        q = it.q.toDouble(),
                    )
                }
            if (activeFilters.isEmpty()) List(31) { 0f } else ParametricBiquadEvaluator.evaluateOnIso31(activeFilters)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = ControlShape,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.peq_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.peq_band_count_fmt, bands.size, HistoryCodec.MAX_USER_PEQ_BANDS),
                        style = ReadoutStyle.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        ),
                        color = colors.primaryAccent,
                    )
                }
                AppSwitch(
                    checked = enabled,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onEnabledChange(it)
                    },
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.peq_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )

                var draggingId by remember { mutableStateOf<String?>(null) }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .padding(vertical = 8.dp)
                        .pointerInput(bands) {
                            detectTapGestures { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val hit = bands.minByOrNull { band ->
                                    val bx = freqToLogUnit(band.freqHz) * w
                                    val by = (0.5f - (band.gainDb / (PEQ_MAX_GAIN_DB * 2f))) * h
                                    hypot(offset.x - bx, offset.y - by)
                                }
                                if (hit != null) {
                                    val bx = freqToLogUnit(hit.freqHz) * w
                                    val by = (0.5f - (hit.gainDb / (PEQ_MAX_GAIN_DB * 2f))) * h
                                    if (hypot(offset.x - bx, offset.y - by) <= 52f) {
                                        selectedBandId = hit.id
                                    }
                                }
                            }
                        }
                        .pointerInput(bands) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val hit = bands.minByOrNull { band ->
                                        val bx = freqToLogUnit(band.freqHz) * w
                                        val by = (0.5f - (band.gainDb / (PEQ_MAX_GAIN_DB * 2f))) * h
                                        hypot(startOffset.x - bx, startOffset.y - by)
                                    }
                                    if (hit != null) {
                                        val bx = freqToLogUnit(hit.freqHz) * w
                                        val by = (0.5f - (hit.gainDb / (PEQ_MAX_GAIN_DB * 2f))) * h
                                        if (hypot(startOffset.x - bx, startOffset.y - by) <= 64f) {
                                            draggingId = hit.id
                                            selectedBandId = hit.id
                                        }
                                    }
                                },
                                onDragEnd = { draggingId = null },
                                onDragCancel = { draggingId = null },
                                onDrag = { change, _ ->
                                    val targetId = draggingId ?: return@detectDragGestures
                                    val current = bands.firstOrNull { it.id == targetId } ?: return@detectDragGestures
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val xFrac = (change.position.x / w).coerceIn(0f, 1f)
                                    val yFrac = (change.position.y / h).coerceIn(0f, 1f)
                                    val nextFreq = logUnitToFreq(xFrac)
                                    val rawGain = ((0.5f - yFrac) * (PEQ_MAX_GAIN_DB * 2f))
                                        .coerceIn(PEQ_MIN_GAIN_DB, PEQ_MAX_GAIN_DB)
                                    val snappedGain = ((rawGain * 10f).roundToInt() / 10f)
                                    updateBand(
                                        current.copy(
                                            freqHz = nextFreq,
                                            gainDb = if (abs(snappedGain) < 0.15f) 0f else snappedGain,
                                        ),
                                    )
                                },
                            )
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.5f

                    drawLine(
                        color = colors.gridMajor,
                        start = Offset(0f, midY),
                        end = Offset(w, midY),
                        strokeWidth = 1.dp.toPx(),
                    )

                    val path = Path()
                    val iso31 = PleasureProfiles.ISO_31_FREQUENCIES_HZ
                    iso31.forEachIndexed { idx, freq ->
                        val x = freqToLogUnit(freq) * w
                        val db = curve31.getOrElse(idx) { 0f }.coerceIn(PEQ_MIN_GAIN_DB, PEQ_MAX_GAIN_DB)
                        val y = (0.5f - db / (PEQ_MAX_GAIN_DB * 2f)) * h
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }

                    drawPath(
                        path = path,
                        color = if (enabled) colors.primaryAccent else colors.textMuted,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    bands.forEach { band ->
                        val x = freqToLogUnit(band.freqHz) * w
                        val y = (0.5f - band.gainDb / (PEQ_MAX_GAIN_DB * 2f)) * h
                        val isSelected = band.id == selectedBand?.id
                        val nodeColor = when {
                            !enabled || !band.enabled -> colors.textMuted
                            isSelected -> colors.textPrimary
                            else -> colors.primaryAccent
                        }
                        drawCircle(
                            color = nodeColor,
                            radius = if (isSelected) 7.dp.toPx() else 5.dp.toPx(),
                            center = Offset(x, y),
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    bands.forEachIndexed { index, band ->
                        val isSelected = band.id == selectedBand?.id
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) { selectedBandId = band.id }
                                .drawBehind {
                                    drawLine(
                                        color = if (isSelected) colors.primaryAccent else colors.gridMajor,
                                        start = Offset(0f, size.height - 2.dp.toPx()),
                                        end = Offset(size.width, size.height - 2.dp.toPx()),
                                        strokeWidth = if (isSelected) 3.dp.toPx() else 1.dp.toPx(),
                                    )
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "#${index + 1} ${formatFreqCompact(band.freqHz)} ${
                                    String.format(Locale.getDefault(), "%+.1f", band.gainDb)
                                }",
                                style = ReadoutStyle.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = when {
                                    !band.enabled -> colors.textMuted
                                    isSelected -> colors.primaryAccent
                                    else -> colors.textPrimary
                                },
                            )
                        }
                    }

                    if (bands.size < HistoryCodec.MAX_USER_PEQ_BANDS) {
                        TonalButton(
                            text = stringResource(R.string.peq_add_band_btn),
                            onClick = { addBand() },
                        )
                    }
                }

                if (selectedBand != null) {
                    HorizontalDivider(color = colors.borderHairline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SegmentedRow(
                            options = listOf(
                                ParametricFilterType.PK to stringResource(R.string.peq_type_pk),
                                ParametricFilterType.LS to stringResource(R.string.peq_type_ls),
                                ParametricFilterType.HS to stringResource(R.string.peq_type_hs),
                            ),
                            selectedOption = selectedBand.type,
                            onSelect = { updateBand(selectedBand.copy(type = it)) },
                            modifier = Modifier.weight(1f),
                        )
                        TonalButton(
                            text = stringResource(R.string.peq_delete_band_btn),
                            onClick = { deleteBand(selectedBand.id) },
                            color = colors.danger,
                        )
                    }

                    PeqParamSlider(
                        label = stringResource(R.string.peq_param_freq),
                        valueText = formatFreqCompact(selectedBand.freqHz),
                        value = freqToLogUnit(selectedBand.freqHz),
                        valueRange = 0f..1f,
                        onValueChange = { unit ->
                            updateBand(selectedBand.copy(freqHz = logUnitToFreq(unit)))
                        },
                    )

                    PeqParamSlider(
                        label = stringResource(R.string.peq_param_gain),
                        valueText = String.format(Locale.getDefault(), "%+.1f dB", selectedBand.gainDb),
                        value = selectedBand.gainDb,
                        valueRange = PEQ_MIN_GAIN_DB..PEQ_MAX_GAIN_DB,
                        onValueChange = { raw ->
                            val qGain = ((raw * 10f).roundToInt() / 10f).coerceIn(PEQ_MIN_GAIN_DB, PEQ_MAX_GAIN_DB)
                            updateBand(selectedBand.copy(gainDb = if (abs(qGain) < 0.1f) 0f else qGain))
                        },
                    )

                    PeqParamSlider(
                        label = stringResource(R.string.peq_param_q),
                        valueText = String.format(Locale.getDefault(), "Q %.2f", selectedBand.q),
                        value = selectedBand.q,
                        valueRange = PEQ_MIN_Q..PEQ_MAX_Q,
                        onValueChange = { raw ->
                            val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(PEQ_MIN_Q, PEQ_MAX_Q)
                            updateBand(selectedBand.copy(q = snapped))
                        },
                    )
                }

                HorizontalDivider(color = colors.borderHairline)

                Text(
                    text = stringResource(R.string.peq_surgical_presets_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SurgicalPresetWord(
                        label = stringResource(R.string.peq_preset_harsh_notch),
                        enabled = bands.size < HistoryCodec.MAX_USER_PEQ_BANDS,
                        onClick = { addBand(ParametricFilterType.PK, 6400f, -3.0f, 4.5f) },
                    )
                    SurgicalPresetWord(
                        label = stringResource(R.string.peq_preset_mud_cut),
                        enabled = bands.size < HistoryCodec.MAX_USER_PEQ_BANDS,
                        onClick = { addBand(ParametricFilterType.PK, 250f, -2.5f, 1.8f) },
                    )
                    SurgicalPresetWord(
                        label = stringResource(R.string.peq_preset_tight_sub),
                        enabled = bands.size < HistoryCodec.MAX_USER_PEQ_BANDS,
                        onClick = { addBand(ParametricFilterType.LS, 48f, 2.5f, 0.9f) },
                    )
                    if (bands.isNotEmpty()) {
                        SurgicalPresetWord(
                            label = stringResource(R.string.peq_clear_all_btn),
                            enabled = true,
                            isDestructive = true,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onBandsChange(emptyList())
                                selectedBandId = null
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent,
                ),
                shape = ControlShape,
            ) {
                Text(text = stringResource(R.string.tool_test_close))
            }
        },
    )
}

@Composable
private fun PeqParamSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    val colors = LocalOrbitColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = valueText,
                style = ReadoutStyle.copy(
                    fontSize = MaterialTheme.typography.titleSmall.fontSize,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = colors.primaryAccent,
            )
        }
        AppSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
        )
    }
}

@Composable
private fun SurgicalPresetWord(
    label: String,
    enabled: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalOrbitColors.current
    val fg = when {
        !enabled -> colors.textMuted
        isDestructive -> colors.danger
        else -> colors.textPrimary
    }
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
        )
    }
}
