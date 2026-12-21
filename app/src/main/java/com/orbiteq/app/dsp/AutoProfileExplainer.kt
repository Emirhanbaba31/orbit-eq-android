package com.orbiteq.app.dsp

import androidx.compose.runtime.Immutable
import com.orbiteq.app.model.AutopilotTaste
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ExplanationTone {
    NEUTRAL,
    POSITIVE,
    WARNING,
}

@Immutable
data class SoundExplanationItem(
    val title: String,
    val detail: String,
    val badge: String,
    val tone: ExplanationTone = ExplanationTone.NEUTRAL,
)

@Immutable
data class WhyThisSoundReport(
    val headline: String,
    val summary: String,
    val lowPct: Int,
    val midPct: Int,
    val highPct: Int,
    val items: List<SoundExplanationItem>,
)

object AutoProfileExplainer {

    private const val TILT_THRESHOLD = 0.05f
    private const val BAND_THRESHOLD_DB = 0.15f
    private const val PREAMP_THRESHOLD_DB = 0.1f
    private const val FILTER_THRESHOLD_DB = 0.05f
    private const val EAR_CAL_THRESHOLD_DB = 0.1f
    private val TR_LOCALE = Locale.forLanguageTag("tr-TR")

    fun build(
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        activeMode: PleasureMode,
        isTurkish: Boolean,
    ): WhyThisSoundReport {
        val (lowPct, midPct, highPct) = bandPercentages(telemetry)
        val (headline, summary) = headlineAndSummary(telemetry, settings, activeMode, isTurkish)
        val items = mutableListOf<SoundExplanationItem>()

        if (telemetry.dspControlLost) {
            items += if (isTurkish) {
                SoundExplanationItem(
                    title = "Başka bir ses efekti etkin",
                    detail = "Kontrol başka bir uygulamada. Tını için o efekti kapatın.",
                    badge = "Uyarı",
                    tone = ExplanationTone.WARNING,
                )
            } else {
                SoundExplanationItem(
                    title = "Another audio effect is active",
                    detail = "Control moved to another app. Turn it off to restore Tını.",
                    badge = "Alert",
                    tone = ExplanationTone.WARNING,
                )
            }
        }

        if (settings.autoProfileEnabled && telemetry.profileOnlyTier) {
            items += if (isTurkish) {
                SoundExplanationItem(
                    title = "Canlı analiz arka planda durdu",
                    detail = "Canlı dengeleme için uygulamayı açın.",
                    badge = "Bekliyor",
                    tone = ExplanationTone.WARNING,
                )
            } else {
                SoundExplanationItem(
                    title = "Live analysis paused in background",
                    detail = "Open the app to resume live balancing.",
                    badge = "Paused",
                    tone = ExplanationTone.WARNING,
                )
            }
        }

        if (telemetry.autoFromTrackCache) {
            items += if (isTurkish) {
                SoundExplanationItem(
                    title = "Kayıtlı şarkı",
                    detail = "Bu şarkının önceki ayarı hatırlandı.",
                    badge = "Kayıtlı",
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                SoundExplanationItem(
                    title = "Saved song",
                    detail = "This song's previous setting was recalled.",
                    badge = "Saved",
                    tone = ExplanationTone.POSITIVE,
                )
            }
        }

        val auto = settings.autoProfileEnabled
        // The readouts hold song and taste together; here each gets its own line.
        val taste = settings.personalTaste.takeIf { auto && settings.autopilotTaste == AutopilotTaste.PERSONAL } ?: PersonalTaste()
        addTasteItem(items, taste, isTurkish)
        addTiltItem(items, if (auto) telemetry.autoToneTiltDbPerOct else settings.toneTiltDbPerOct, isTurkish)
        addChangeItem(
            items = items,
            valueDb = if (auto) telemetry.autoBassMacroDb - taste.bassDb else settings.bassMacroDb,
            trTitle = "Bas",
            enTitle = "Bass",
            trCut = "Bu kayıtta bas fazla, %s kısıldı.",
            trBoost = "Bu kayıtta bas hafif, %s açıldı.",
            enCut = "Bass is heavy in this track, cut by %s.",
            enBoost = "Bass is light in this track, lifted by %s.",
            trManual = "Bas %s ayarlandı.",
            enManual = "Bass set to %s.",
            isAuto = auto,
            isTurkish = isTurkish,
        )
        addChangeItem(
            items = items,
            valueDb = if (auto) telemetry.autoVocalClarityDb - taste.vocalDb else settings.vocalClarityDb,
            trTitle = "Vokal",
            enTitle = "Vocals",
            trCut = "Bu kayıtta orta sesler baskın, %s kısıldı.",
            trBoost = "Bu kayıtta vokal geride, %s açıldı.",
            enCut = "Midrange is strong in this track, cut by %s.",
            enBoost = "Vocals sit back in this track, lifted by %s.",
            trManual = "Vokal netliği %s ayarlandı.",
            enManual = "Vocal clarity set to %s.",
            isAuto = auto,
            isTurkish = isTurkish,
        )
        addChangeItem(
            items = items,
            valueDb = if (auto) telemetry.autoAirMacroDb - taste.trebleDb else settings.airMacroDb,
            trTitle = "Tiz",
            enTitle = "Treble",
            trCut = "Bu kayıtta tiz sert, %s kısıldı.",
            trBoost = "Bu kayıtta tiz kapalı, %s açıldı.",
            enCut = "Treble is sharp in this track, cut by %s.",
            enBoost = "Treble is dull in this track, lifted by %s.",
            trManual = "Tiz %s ayarlandı.",
            enManual = "Treble set to %s.",
            isAuto = auto,
            isTurkish = isTurkish,
        )
        addDeEsserItem(items, if (auto) telemetry.autoDeEsserMode else settings.deEsserMode, isTurkish)
        addCompressionItem(
            items = items,
            mode = when {
                auto -> telemetry.autoMbcMode
                settings.mbcEnabled -> settings.mbcMode
                else -> MbcMode.OFF
            },
            bandCount = telemetry.mbcBandCount,
            isTurkish = isTurkish,
        )
        if (telemetry.btCodecTrebleGuardActive) {
            items += if (isTurkish) {
                SoundExplanationItem(
                    title = "Bluetooth tiz sınırı",
                    detail = "AAC/SBC bağlantısında sertliği önlemek için üst tizler sınırlandı.",
                    badge = "AAC/SBC",
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                SoundExplanationItem(
                    title = "Bluetooth treble limit",
                    detail = "Top treble is limited on AAC/SBC to prevent harshness.",
                    badge = "AAC/SBC",
                    tone = ExplanationTone.POSITIVE,
                )
            }
        }
        if (settings.earCalibrationEnabled) {
            val count = settings.earCalibrationGains31Db.count { it.isFinite() && abs(it) >= EAR_CAL_THRESHOLD_DB }
            if (count > 0) {
                items += if (isTurkish) {
                    SoundExplanationItem(
                        title = "Kulak kalibrasyonu",
                        detail = "Kişisel işitme düzeltmesi $count bantta etkin.",
                        badge = "$count bant",
                        tone = ExplanationTone.POSITIVE,
                    )
                } else {
                    SoundExplanationItem(
                        title = "Ear calibration",
                        detail = "Hearing correction is active on $count bands.",
                        badge = "$count bands",
                        tone = ExplanationTone.POSITIVE,
                    )
                }
            }
        }
        if (settings.userPeqEnabled) {
            val count = settings.userParametricBands.count {
                it.enabled && it.gainDb.isFinite() && abs(it.gainDb) >= FILTER_THRESHOLD_DB
            }
            if (count > 0) {
                items += if (isTurkish) {
                    SoundExplanationItem(
                        title = "İnce filtreler",
                        detail = "$count özel filtre uygulanıyor.",
                        badge = "$count bant",
                    )
                } else {
                    SoundExplanationItem(
                        title = "Fine filters",
                        detail = "$count custom filters are active.",
                        badge = "$count bands",
                    )
                }
            }
        }
        val preamp = telemetry.preampAttenuationDb
        if (preamp.isFinite() && abs(preamp) >= PREAMP_THRESHOLD_DB) {
            val cut = abs(preamp)
            val signed = formatDb(-cut, isTurkish, signed = true)
            val plain = formatDb(cut, isTurkish, signed = false)
            items += if (isTurkish) {
                SoundExplanationItem(
                    title = "Seviye koruması",
                    detail = "Bozulmayı önlemek için ses $plain kısıldı.",
                    badge = signed,
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                SoundExplanationItem(
                    title = "Level protection",
                    detail = "Level is lowered by $plain to prevent distortion.",
                    badge = signed,
                    tone = ExplanationTone.POSITIVE,
                )
            }
        }

        return WhyThisSoundReport(headline, summary, lowPct, midPct, highPct, items)
    }

    private fun headlineAndSummary(
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        activeMode: PleasureMode,
        isTurkish: Boolean,
    ): Pair<String, String> {
        if (settings.bypassed) {
            return if (isTurkish) "Efekt kapalı" to "Ham ses çalıyor."
            else "Effect off" to "Unprocessed sound is playing."
        }
        if (!settings.autoProfileEnabled) {
            val name = modeLabel(activeMode, isTurkish)
            return if (isTurkish) {
                "Manuel profil: $name" to "Otopilot kapalı; seçtiğiniz $name eğrisi uygulanıyor."
            } else {
                "Manual profile: $name" to "Autopilot is off; your selected $name curve is applied."
            }
        }

        val conf = telemetry.autoProfileConfidence.coerceIn(0, 100)
        val reason = telemetry.autoProfileReason
        if (conf == 0 || reason == AutoProfileReason.ANALYZING) {
            return if (isTurkish) {
                "Otopilot şarkıyı ölçüyor" to "Dengeyi ölçmek için birkaç saniye müzik gerekiyor."
            } else {
                "Autopilot is measuring the song" to "A few seconds of music are needed to read its balance."
            }
        }
        val charLabel = reasonLabel(reason, isTurkish)
        return if (isTurkish) {
            val state = if (conf >= 100) "Denge oturdu" else "Ölçüm sürüyor (%$conf)"
            "Otopilot · $charLabel" to "$state. Mod eğrisi eklenmez; yalnız sapmalar düzeltilir."
        } else {
            val state = if (conf >= 100) "Balance settled" else "Measuring ($conf%)"
            "Autopilot · $charLabel" to "$state. No mode curve is added; only deviations are corrected."
        }
    }

    private fun addTiltItem(
        items: MutableList<SoundExplanationItem>,
        tilt: Float,
        isTurkish: Boolean,
    ) {
        if (!tilt.isFinite() || abs(tilt) < TILT_THRESHOLD) return
        val formatted = formatDb(tilt, isTurkish, signed = true, decimals = 2) + "/okt"
        val enFormatted = formatDb(tilt, false, signed = true, decimals = 2) + "/oct"
        items += if (isTurkish) {
            val dir = if (tilt < 0f) "sıcak" else "parlak"
            SoundExplanationItem("Ton eğimi", "Genel ses daha $dir yöne eğildi ($formatted).", formatted)
        } else {
            val dir = if (tilt < 0f) "warmer" else "brighter"
            SoundExplanationItem("Tone tilt", "Overall sound leans $dir ($enFormatted).", enFormatted)
        }
    }

    private fun addTasteItem(items: MutableList<SoundExplanationItem>, taste: PersonalTaste, isTurkish: Boolean) {
        if (taste == PersonalTaste()) return
        fun db(v: Float) = formatDb(v, isTurkish, signed = true)
        items += if (isTurkish) {
            SoundExplanationItem(
                title = "Sizin dengeniz",
                detail = "Her şarkıya eklenir: bas ${db(taste.bassDb)}, vokal ${db(taste.vocalDb)}, tiz ${db(taste.trebleDb)}.",
                badge = "Bana göre",
                tone = ExplanationTone.POSITIVE,
            )
        } else {
            SoundExplanationItem(
                title = "Your balance",
                detail = "Added to every song: bass ${db(taste.bassDb)}, vocals ${db(taste.vocalDb)}, treble ${db(taste.trebleDb)}.",
                badge = "Mine",
                tone = ExplanationTone.POSITIVE,
            )
        }
    }

    private fun addChangeItem(
        items: MutableList<SoundExplanationItem>,
        valueDb: Float,
        trTitle: String,
        enTitle: String,
        trCut: String,
        trBoost: String,
        enCut: String,
        enBoost: String,
        trManual: String,
        enManual: String,
        isAuto: Boolean,
        isTurkish: Boolean,
    ) {
        if (!valueDb.isFinite() || abs(valueDb) < BAND_THRESHOLD_DB) return
        val badge = formatDb(valueDb, isTurkish, signed = true)
        val amount = formatDb(abs(valueDb), isTurkish, signed = false)
        val detail = if (isTurkish) {
            if (!isAuto) trManual.format(badge) else if (valueDb < 0f) trCut.format(amount) else trBoost.format(amount)
        } else {
            if (!isAuto) enManual.format(badge) else if (valueDb < 0f) enCut.format(amount) else enBoost.format(amount)
        }
        items += SoundExplanationItem(
            title = if (isTurkish) trTitle else enTitle,
            detail = detail,
            badge = badge,
            tone = if (valueDb > 0f) ExplanationTone.POSITIVE else ExplanationTone.NEUTRAL,
        )
    }

    private fun addDeEsserItem(
        items: MutableList<SoundExplanationItem>,
        mode: DeEsserMode,
        isTurkish: Boolean,
    ) {
        if (mode == DeEsserMode.OFF) return
        val strong = mode == DeEsserMode.STRONG
        items += if (isTurkish) {
            val label = if (strong) "Güçlü" else "Yumuşak"
            SoundExplanationItem("S sesi yumuşatma", "Keskin S ve zil sesleri azaltılıyor.", label, ExplanationTone.POSITIVE)
        } else {
            val label = if (strong) "Strong" else "Gentle"
            SoundExplanationItem("S-sound smoothing", "Sharp S and cymbal peaks are softened.", label, ExplanationTone.POSITIVE)
        }
    }

    private fun addCompressionItem(
        items: MutableList<SoundExplanationItem>,
        mode: MbcMode,
        bandCount: Int,
        isTurkish: Boolean,
    ) {
        if (mode == MbcMode.OFF) return
        val strong = mode == MbcMode.PUNCHY
        val bands = bandCount.coerceAtLeast(0)
        items += if (isTurkish) {
            val label = if (strong) "Güçlü" else "Doğal"
            val detail = if (bands > 0) "$bands bantta yüksek ve kısık yerler dengeleniyor."
            else "Yüksek ve kısık yerler dengeleniyor."
            SoundExplanationItem("Sıkıştırma", detail, label)
        } else {
            val label = if (strong) "Strong" else "Natural"
            val detail = if (bands > 0) "Loud and quiet parts are evened across $bands bands."
            else "Loud and quiet parts are evened out."
            SoundExplanationItem("Compression", detail, label)
        }
    }

    private fun bandPercentages(telemetry: LiveAudioTelemetry): Triple<Int, Int, Int> {
        val l = telemetry.autoLowEnergyRatio.takeIf { it.isFinite() && it >= 0f } ?: 0.33f
        val m = telemetry.autoMidEnergyRatio.takeIf { it.isFinite() && it >= 0f } ?: 0.34f
        val h = telemetry.autoHighEnergyRatio.takeIf { it.isFinite() && it >= 0f } ?: 0.33f
        val sum = l + m + h
        if (sum <= 1e-4f) return Triple(33, 34, 33)
        val low = ((l / sum) * 100f).roundToInt().coerceIn(0, 100)
        val mid = ((m / sum) * 100f).roundToInt().coerceIn(0, 100 - low)
        return Triple(low, mid, (100 - low - mid).coerceIn(0, 100))
    }

    private fun modeLabel(mode: PleasureMode, isTurkish: Boolean): String = if (isTurkish) {
        when (mode) {
            PleasureMode.NOVA -> "Dengeli"
            PleasureMode.GRAVITY -> "Bas"
            PleasureMode.HORIZON -> "Detay"
            PleasureMode.ECLIPSE -> "Yumuşak"
            PleasureMode.COMMS -> "Vokal"
        }
    } else {
        when (mode) {
            PleasureMode.NOVA -> "Balanced"
            PleasureMode.GRAVITY -> "Bass"
            PleasureMode.HORIZON -> "Detail"
            PleasureMode.ECLIPSE -> "Soft"
            PleasureMode.COMMS -> "Vocal"
        }
    }

    private fun reasonLabel(reason: AutoProfileReason, isTurkish: Boolean): String = if (isTurkish) {
        when (reason) {
            AutoProfileReason.SUB_RHYTHMIC -> "ritmik"
            AutoProfileReason.VOCAL_SPEECH -> "vokal önde"
            AutoProfileReason.AIRY_STAGE -> "açık tizli"
            AutoProfileReason.WARM_MELLOW -> "yumuşak"
            AutoProfileReason.BALANCED_MIX -> "dengeli"
            AutoProfileReason.ANALYZING -> "ölçülüyor"
        }
    } else {
        when (reason) {
            AutoProfileReason.SUB_RHYTHMIC -> "rhythmic"
            AutoProfileReason.VOCAL_SPEECH -> "vocal-forward"
            AutoProfileReason.AIRY_STAGE -> "open treble"
            AutoProfileReason.WARM_MELLOW -> "mellow"
            AutoProfileReason.BALANCED_MIX -> "balanced"
            AutoProfileReason.ANALYZING -> "measuring"
        }
    }

    private fun formatDb(
        value: Float,
        isTurkish: Boolean,
        signed: Boolean,
        decimals: Int = 1,
    ): String {
        val locale = if (isTurkish) TR_LOCALE else Locale.US
        val pattern = if (signed) "%+.${decimals}f" else "%.${decimals}f"
        return "${String.format(locale, pattern, value)} dB"
    }
}
