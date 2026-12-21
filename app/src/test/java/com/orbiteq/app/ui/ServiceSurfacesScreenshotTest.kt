package com.orbiteq.app.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.orbiteq.app.R
import com.orbiteq.app.dsp.PleasureProfiles
import com.orbiteq.app.model.ColorMode
import com.orbiteq.app.model.ConnectedOutputDevice
import com.orbiteq.app.model.EngineStatus
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.NowPlayingInfo
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.OrbitUiState
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.service.EqCurveBitmap
import com.orbiteq.app.service.FgsTier
import com.orbiteq.app.service.NotificationLogic
import com.orbiteq.app.service.OrbitNotificationRenderer
import com.orbiteq.app.service.OrbitWidgetProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Inflates real RemoteViews for collapsed notification, expanded notification and home-screen widget,
 * verifies height limits, plain localized labels, touch targets and curve byte budgets,
 * and saves PNGs to app/build/screens for visual inspection.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "tr-w411dp-h914dp-xxhdpi", application = Application::class)
class ServiceSurfacesScreenshotTest {

    private fun localizedContext(fontScale: Float = 1.0f): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("tr"))
            this.fontScale = fontScale
        }
        return base.createConfigurationContext(config)
    }

    private fun sampleState(
        mode: PleasureMode = PleasureMode.GRAVITY,
        colorMode: ColorMode = ColorMode.SOLID,
        accentColor: Int = 0xFFFF8A3D.toInt(),
    ): OrbitUiState = OrbitUiState(
        settings = OrbitSettings(
            powerEnabled = true,
            selectedMode = mode,
            autoProfileEnabled = true,
            colorMode = colorMode,
            accentColor = accentColor,
        ),
        activeMode = mode,
        connectedDevice = ConnectedOutputDevice(
            name = "soundcore Life Q30",
            isBluetooth = true,
            isSpeaker = false,
            isSoundcoreQ30 = true,
        ),
        nowPlaying = NowPlayingInfo(
            packageName = "com.spotify.music",
            appName = "Spotify",
            trackTitle = "Şımarık Gölge",
            artist = "Örnek Sanatçı",
            isPlaying = true,
        ),
    )

    private fun sampleTelemetry(mode: PleasureMode = PleasureMode.GRAVITY): LiveAudioTelemetry =
        LiveAudioTelemetry(
            engineStatus = EngineStatus.AUTO_FFT_LOCKED,
            spectrumBins36 = List(36) { (0.8f - it * 0.015f) * (0.55f + 0.45f * abs(sin(it * 1.7f))) },
            liveEqCurve31Db = PleasureProfiles.interpolate10To31(PleasureProfiles.targetCurveFor(mode)).toList(),
            autoBassMacroDb = -1.4f,
            autoAirMacroDb = 2.1f,
        )

    private fun renderAndSave(
        view: View,
        widthDp: Float,
        fixedHeightDp: Float?,
        density: Float,
        backdropColor: Int,
        fileName: String,
    ): Pair<Int, Int> {
        val widthPx = (widthDp * density).roundToInt()
        val heightSpec = if (fixedHeightDp != null) {
            View.MeasureSpec.makeMeasureSpec((fixedHeightDp * density).roundToInt(), View.MeasureSpec.EXACTLY)
        } else {
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            heightSpec,
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

        val pad = (12f * density).roundToInt()
        val canvasW = view.measuredWidth + pad * 2
        val canvasH = view.measuredHeight + pad * 2
        val bitmap = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(backdropColor)
        canvas.save()
        canvas.translate(pad.toFloat(), pad.toFloat())
        view.draw(canvas)
        canvas.restore()

        val dir = File("build/screens").apply { mkdirs() }
        File(dir, fileName).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return view.measuredWidth to view.measuredHeight
    }

    @Test
    fun renderNotificationAndWidgetSurfaces() {
        val ctx = localizedContext(fontScale = 1.0f)
        val density = ctx.resources.displayMetrics.density
        val state = sampleState(mode = PleasureMode.GRAVITY)
        val telemetry = sampleTelemetry(mode = PleasureMode.GRAVITY)
        val intents = OrbitNotificationRenderer.buildActionIntents(ctx)

        // Verify combined collapsed + expanded notification bitmaps stay under 300 KB at 2x, 3x, 3.5x, 4x.
        for (d in floatArrayOf(2.0f, 3.0f, 3.5f, 4.0f)) {
            val collapsedBmp = EqCurveBitmap.render(
                curve31Db = telemetry.liveEqCurve31Db,
                widthDp = EqCurveBitmap.COLLAPSED_CURVE_WIDTH_DP,
                heightDp = EqCurveBitmap.COLLAPSED_CURVE_HEIGHT_DP,
                density = d,
                accentColor = state.settings.effectiveAccentColor,
                maxBytes = EqCurveBitmap.NOTIFICATION_COLLAPSED_MAX_BYTES,
            )
            val expandedBmp = EqCurveBitmap.render(
                curve31Db = telemetry.liveEqCurve31Db,
                widthDp = EqCurveBitmap.EXPANDED_CURVE_WIDTH_DP,
                heightDp = EqCurveBitmap.EXPANDED_CURVE_HEIGHT_DP,
                density = d,
                accentColor = state.settings.effectiveAccentColor,
                spectrumBins36 = telemetry.spectrumBins36,
                showSpectrumBars = true,
                maxBytes = EqCurveBitmap.NOTIFICATION_EXPANDED_MAX_BYTES,
            )
            val combined = collapsedBmp.byteCount + expandedBmp.byteCount
            assertTrue(
                "Combined notification byteCount at ${d}x = $combined > ${EqCurveBitmap.NOTIFICATION_TOTAL_MAX_BYTES}",
                combined <= EqCurveBitmap.NOTIFICATION_TOTAL_MAX_BYTES,
            )
            assertTrue("Combined notification byteCount at ${d}x = $combined >= 300_000", combined < 300_000)
        }

        // 1. Collapsed notification (dark shade backdrop).
        val collapsedRv = OrbitNotificationRenderer.buildCollapsedViews(
            context = ctx,
            state = state,
            telemetry = telemetry,
            hideBypassHint = false,
            effectiveBypass = false,
            intents = intents,
        )
        val collapsedView = collapsedRv.apply(ctx, FrameLayout(ctx))
        val (_, collapsedH) = renderAndSave(
            view = collapsedView,
            widthDp = 360f,
            fixedHeightDp = null,
            density = density,
            backdropColor = 0xFF141517.toInt(),
            fileName = "notif-collapsed.png",
        )
        val collapsedHeightDp = collapsedH / density
        assertTrue("Collapsed notification too tall: ${collapsedHeightDp}dp", collapsedHeightDp <= 48.5f)
        val collapsedTitle = collapsedView.findViewById<TextView>(R.id.notif_title).text.toString()
        assertFalse("Internal enum leaked: $collapsedTitle", collapsedTitle.contains("GRAVITY"))
        assertTrue(collapsedTitle.contains(ctx.getString(R.string.mode_gravity_name)))
        assertTrue(collapsedView.findViewById<View>(R.id.notif_power_btn).measuredHeight / density >= 44f)

        // 2. Expanded notification (normal font, dark shade backdrop).
        val expandedRv = OrbitNotificationRenderer.buildExpandedViews(
            context = ctx,
            state = state,
            telemetry = telemetry,
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
            intents = intents,
        )
        val expandedView = expandedRv.apply(ctx, FrameLayout(ctx))
        val (_, expandedH) = renderAndSave(
            view = expandedView,
            widthDp = 360f,
            fixedHeightDp = null,
            density = density,
            backdropColor = 0xFF141517.toInt(),
            fileName = "notif-expanded.png",
        )
        val expandedHeightDp = expandedH / density
        assertTrue("Expanded notification too tall: ${expandedHeightDp}dp", expandedHeightDp <= 204f)
        assertTrue(expandedView.findViewById<View>(R.id.notif_power_btn).measuredHeight / density >= 44f)
        for (chipId in intArrayOf(
            R.id.notif_mode_nova,
            R.id.notif_mode_gravity,
            R.id.notif_mode_horizon,
            R.id.notif_mode_eclipse,
            R.id.notif_mode_comms,
        )) {
            assertTrue("Chip $chipId < 44dp", expandedView.findViewById<View>(chipId).measuredHeight / density >= 44f)
        }
        assertTrue(expandedView.findViewById<View>(R.id.notif_action_ab).measuredHeight / density >= 44f)
        assertTrue(expandedView.findViewById<View>(R.id.notif_action_autopilot).measuredHeight / density >= 44f)
        assertTrue(expandedView.findViewById<View>(R.id.notif_action_crackle).measuredHeight / density >= 44f)
        val expandedStatus = expandedView.findViewById<TextView>(R.id.notif_status).text.toString()
        assertTrue("Unexpected autopilot status: $expandedStatus", expandedStatus.contains("Otopilot:"))

        // 3. Home-screen widget.
        val widgetRv = OrbitWidgetProvider.buildWidgetViews(
            context = ctx,
            state = state,
            telemetry = telemetry,
            bypassOverride = null,
        )
        val widgetView = widgetRv.apply(ctx, FrameLayout(ctx))
        renderAndSave(
            view = widgetView,
            widthDp = 340f,
            fixedHeightDp = 148f,
            density = density,
            backdropColor = 0xFF12151C.toInt(),
            fileName = "widget.png",
        )
        val widgetMode = widgetView.findViewById<TextView>(R.id.widget_mode_name).text.toString()
        assertFalse("Internal enum leaked in widget: $widgetMode", widgetMode.contains("GRAVITY"))
        assertTrue(widgetMode == ctx.getString(NotificationLogic.modeNameRes(PleasureMode.GRAVITY)))
        assertTrue(widgetView.findViewById<View>(R.id.btn_widget_power).measuredHeight / density >= 40f)
        assertTrue(widgetView.findViewById<View>(R.id.btn_widget_bypass).measuredHeight / density >= 40f)
        assertTrue(widgetView.findViewById<View>(R.id.btn_widget_next_mode).measuredHeight / density >= 40f)

        // 4. Extra sanity shots: expanded 1.3x font scale + light shade backdrop + RGB gradient.
        val ctx13 = localizedContext(fontScale = 1.3f)
        val expanded13Rv = OrbitNotificationRenderer.buildExpandedViews(
            context = ctx13,
            state = sampleState(mode = PleasureMode.ECLIPSE, colorMode = ColorMode.RGB, accentColor = 0xFF5884FF.toInt()),
            telemetry = sampleTelemetry(mode = PleasureMode.ECLIPSE),
            status = EngineStatus.AUTO_FFT_LOCKED,
            tier = FgsTier.TIER1_LIVE_FFT,
            controlLost = false,
            effectiveBypass = false,
            hideBypassHint = false,
            intents = OrbitNotificationRenderer.buildActionIntents(ctx13),
        )
        val expanded13View = expanded13Rv.apply(ctx13, FrameLayout(ctx13))
        val (_, expanded13H) = renderAndSave(
            view = expanded13View,
            widthDp = 360f,
            fixedHeightDp = null,
            density = density,
            backdropColor = 0xFFF2F3F5.toInt(),
            fileName = "notif-expanded-13x-light-rgb.png",
        )
        assertTrue("1.3x expanded notification too tall: ${expanded13H / density}dp", expanded13H / density <= 212f)
        for (textId in intArrayOf(
            R.id.notif_title,
            R.id.notif_status,
            R.id.notif_mode_nova,
            R.id.notif_mode_gravity,
            R.id.notif_mode_horizon,
            R.id.notif_mode_eclipse,
            R.id.notif_mode_comms,
            R.id.notif_action_ab,
            R.id.notif_action_autopilot,
            R.id.notif_action_crackle,
        )) {
            val tv = expanded13View.findViewById<TextView>(textId)
            assertTrue(
                "View ${ctx13.resources.getResourceEntryName(textId)} (${tv.text}) ellipsized at 1.3x font scale",
                (tv.layout?.getEllipsisCount(0) ?: 0) == 0,
            )
            assertTrue(
                "View ${ctx13.resources.getResourceEntryName(textId)} vertically clipped at 1.3x font scale",
                (tv.layout?.height ?: 0) <= tv.measuredHeight - tv.compoundPaddingTop - tv.compoundPaddingBottom,
            )
        }

        // Verify collapsed notification also has no clipping at 1.3x font scale.
        val collapsed13Rv = OrbitNotificationRenderer.buildCollapsedViews(
            context = ctx13,
            state = sampleState(mode = PleasureMode.ECLIPSE),
            telemetry = sampleTelemetry(mode = PleasureMode.ECLIPSE),
            hideBypassHint = false,
            effectiveBypass = false,
            intents = OrbitNotificationRenderer.buildActionIntents(ctx13),
        )
        val collapsed13View = collapsed13Rv.apply(ctx13, FrameLayout(ctx13))
        val (_, collapsed13H) = renderAndSave(
            view = collapsed13View,
            widthDp = 360f,
            fixedHeightDp = null,
            density = density,
            backdropColor = 0xFFF2F3F5.toInt(),
            fileName = "notif-collapsed-13x-light.png",
        )
        assertTrue("1.3x collapsed notification too tall: ${collapsed13H / density}dp", collapsed13H / density <= 48.5f)
        for (textId in intArrayOf(R.id.notif_title, R.id.notif_device)) {
            val tv = collapsed13View.findViewById<TextView>(textId)
            assertTrue(
                "Collapsed ${ctx13.resources.getResourceEntryName(textId)} (${tv.text}) ellipsized at 1.3x font scale",
                (tv.layout?.getEllipsisCount(0) ?: 0) == 0,
            )
            assertTrue(
                "Collapsed ${ctx13.resources.getResourceEntryName(textId)} vertically clipped at 1.3x font scale",
                (tv.layout?.height ?: 0) <= tv.measuredHeight - tv.compoundPaddingTop - tv.compoundPaddingBottom,
            )
        }
    }
}
