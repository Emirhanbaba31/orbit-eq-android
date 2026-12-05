package com.orbiteq.app.dsp

import androidx.compose.runtime.Immutable
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.LiveAudioTelemetry
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.OrbitSettings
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

    private const val TILT_THRESHOLD_DB_PER_OCT = 0.05f
    private const val CLARITY_THRESHOLD_DB = 0.1f
    private const val MACRO_THRESHOLD_DB = 0.15f
    private const val PREAMP_THRESHOLD_DB = 0.1f
    private const val PEQ_GAIN_THRESHOLD_DB = 0.05f
    private const val EAR_CAL_THRESHOLD_DB = 0.1f

    fun build(
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        activeMode: PleasureMode,
        isTurkish: Boolean,
    ): WhyThisSoundReport {
        val (lowPct, midPct, highPct) = computeTriBandPercentages(telemetry)
        val (headline, summary) = buildHeadlineAndSummary(telemetry, settings, activeMode, isTurkish)
        val items = ArrayList<SoundExplanationItem>()

        if (telemetry.dspControlLost) {
            items.add(
                if (isTurkish) {
                    SoundExplanationItem(
                        title = "DSP kontrolü başka bir uygulamaya geçti",
                        detail = "Başka bir ses efekti veya sistem ekolayzırı bu ses oturumunu devraldı. ORBIT EQ işlemesini geri almak için motoru yeniden bağlayın.",
                        badge = "UYARI",
                        tone = ExplanationTone.WARNING,
                    )
                } else {
                    SoundExplanationItem(
                        title = "DSP control taken by another effect",
                        detail = "Another audio effect or system equalizer claimed this audio session. Re-engage the engine to restore ORBIT EQ processing.",
                        badge = "WARNING",
                        tone = ExplanationTone.WARNING,
                    )
                },
            )
        }

        if (settings.autoProfileEnabled && telemetry.profileOnlyTier) {
            items.add(
                if (isTurkish) {
                    SoundExplanationItem(
                        title = "Arka plan bekleme modu (Tier 2)",
                        detail = "Canlı FFT analizi pil ve kararlılık için arka planda duraklatıldı; Parça Akustik Belleği aktif kalmaya devam eder. Canlı FFT için uygulamayı açın.",
                        badge = "TIER 2",
                        tone = ExplanationTone.WARNING,
                    )
                } else {
                    SoundExplanationItem(
                        title = "Background standby (Tier 2)",
                        detail = "Live FFT capture is paused in the background; Track Acoustic Memory remains active. Open the app to resume live FFT tracking.",
                        badge = "TIER 2",
                        tone = ExplanationTone.WARNING,
                    )
                },
            )
        }

        if (telemetry.autoFromTrackCache) {
            items.add(
                if (isTurkish) {
                    SoundExplanationItem(
                        title = "Parça Akustik Belleği anında eşleşti",
                        detail = "Bu parça için kayıtlı akustik imza yeniden analiz beklemeden 0 saniyede geri yüklendi.",
                        badge = "0s CACHE",
                        tone = ExplanationTone.POSITIVE,
                    )
                } else {
                    SoundExplanationItem(
                        title = "Track Acoustic Memory instant hit",
                        detail = "The learned acoustic signature for this track was recalled in 0s without waiting for re-analysis.",
                        badge = "0s CACHE",
                        tone = ExplanationTone.POSITIVE,
                    )
                },
            )
        }

        addToneTiltItem(items, telemetry, settings, isTurkish)
        addVocalClarityItem(items, telemetry, settings, isTurkish)
        addMacroItems(items, telemetry, settings, isTurkish)
        addDeEsserItem(items, telemetry, settings, isTurkish)
        addMbcItem(items, telemetry, settings, isTurkish)
        addBtTrebleGuardItem(items, telemetry, isTurkish)
        addEarCalibrationItem(items, settings, isTurkish)
        addSurgicalPeqItem(items, settings, isTurkish)
        addPreampHeadroomItem(items, telemetry, isTurkish)

        return WhyThisSoundReport(
            headline = headline,
            summary = summary,
            lowPct = lowPct,
            midPct = midPct,
            highPct = highPct,
            items = items,
        )
    }

    private fun computeTriBandPercentages(telemetry: LiveAudioTelemetry): Triple<Int, Int, Int> {
        val rawLow = telemetry.autoLowEnergyRatio.takeIf { it.isFinite() && it >= 0f } ?: 0.33f
        val rawMid = telemetry.autoMidEnergyRatio.takeIf { it.isFinite() && it >= 0f } ?: 0.34f
        val rawHigh = telemetry.autoHighEnergyRatio.takeIf { it.isFinite() && it >= 0f } ?: 0.33f
        val sum = rawLow + rawMid + rawHigh
        if (sum <= 1e-4f) return Triple(33, 34, 33)
        val lowPct = ((rawLow / sum) * 100f).roundToInt().coerceIn(0, 100)
        val midPct = ((rawMid / sum) * 100f).roundToInt().coerceIn(0, 100 - lowPct)
        val highPct = (100 - lowPct - midPct).coerceIn(0, 100)
        return Triple(lowPct, midPct, highPct)
    }

    private fun buildHeadlineAndSummary(
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        activeMode: PleasureMode,
        isTurkish: Boolean,
    ): Pair<String, String> {
        val modeName = activeMode.name
        if (settings.bypassed) {
            return if (isTurkish) {
                "Bypass aktif — ham sinyal çalıyor" to
                    "ORBIT EQ ses işleme zinciri geçici olarak devre dışı bırakıldı."
            } else {
                "Bypass active — unprocessed signal" to
                    "ORBIT EQ processing is temporarily bypassed for direct A/B reference."
            }
        }

        if (!settings.autoProfileEnabled) {
            return if (isTurkish) {
                "Manuel $modeName ses profili aktif" to
                    "Otopilot kapalı. Sistem şu anda seçili $modeName hedef eğrisini ve aktif DSP katmanlarını uyguluyor."
            } else {
                "Manual $modeName sound profile active" to
                    "Autopilot is off. The engine is applying the selected $modeName target curve with your active DSP stages."
            }
        }

        return when (telemetry.autoProfileReason) {
            AutoProfileReason.SUB_RHYTHMIC -> if (isTurkish) {
                "Derin bas ve ritim odaklı karakter" to
                    "Alt frekans ve ritim enerjisi baskın. Otopilot, basları kontrollü tutup vokalleri temiz bırakmak için $modeName profilini uyguluyor."
            } else {
                "Deep sub-bass and rhythmic character" to
                    "Low-frequency weight and rhythmic drive lead the mix. Autopilot applies $modeName to keep bass tight while preserving vocal clarity."
            }

            AutoProfileReason.VOCAL_SPEECH -> if (isTurkish) {
                "Vokal ve konuşma odaklı karakter" to
                    "Orta frekanslarda insan sesi belirgin. Otopilot, anlaşılırlığı öne çıkarmak ve alt çamuru temizlemek için $modeName profilini seçti."
            } else {
                "Vocal and speech-forward character" to
                    "Midrange voice presence leads the track. Autopilot selected $modeName to lift vocal intelligibility and keep lower mids clean."
            }

            AutoProfileReason.AIRY_STAGE -> if (isTurkish) {
                "Ferah sahne ve yüksek detay karakteri" to
                    "Üst frekans uzantısı ve enstrüman ayrımı güçlü. Otopilot, sahne açıklığını sertlik yaratmadan korumak için $modeName profilini kullanıyor."
            } else {
                "Open soundstage and airy detail" to
                    "Upper-frequency extension and spatial detail stand out. Autopilot pairs the mix with $modeName to preserve stage width without harshness."
            }

            AutoProfileReason.WARM_MELLOW -> if (isTurkish) {
                "Sıcak ve yumuşak akustik karakter" to
                    "Alt-orta sıcaklık önde ve tizler sakin. Otopilot, uzun dinlemede yormayan dengeli bir ton için $modeName profilini devreye aldı."
            } else {
                "Warm and mellow acoustic character" to
                    "Lower-mid warmth leads with relaxed treble. Autopilot engaged $modeName for a smooth, fatigue-free presentation."
            }

            AutoProfileReason.BALANCED_MIX -> if (isTurkish) {
                "Dengeli tam spektrum miks" to
                    "Bas, orta ve tiz enerjisi dengeli dağılıyor. Otopilot, doğal tonal bütünlüğü koruyarak $modeName profilini uyguluyor."
            } else {
                "Balanced full-spectrum mix" to
                    "Bass, midrange, and treble energy sit in even proportion. Autopilot applies $modeName to maintain cohesive tonal balance."
            }

            AutoProfileReason.ANALYZING -> if (isTurkish) {
                "Canlı akustik analiz sürüyor" to
                    "Otopilot çalan parçanın spektrumunu örnekliyor; kararlı kilitleme tamamlanana kadar $modeName profili temel alınıyor."
            } else {
                "Analyzing live acoustic signature" to
                    "Autopilot is sampling the track spectrum and holding $modeName as the baseline until profile lock stabilizes."
            }
        }
    }

    private fun addToneTiltItem(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        val useAuto = settings.autoProfileEnabled && abs(telemetry.autoToneTiltDbPerOct) >= TILT_THRESHOLD_DB_PER_OCT
        val tilt = if (useAuto) telemetry.autoToneTiltDbPerOct else settings.toneTiltDbPerOct
        if (!tilt.isFinite() || abs(tilt) < TILT_THRESHOLD_DB_PER_OCT) return

        val badge = "${formatSignedDb(tilt, decimals = 2)}/oct"
        val warmer = tilt < 0f
        items.add(
            if (isTurkish) {
                val source = if (useAuto) "Otopilot" else "Manuel"
                val direction = if (warmer) "daha sıcak ve yumuşak" else "daha parlak ve açık"
                SoundExplanationItem(
                    title = "Ton Eğimi ($source)",
                    detail = "Spektrum eğimi $badge olarak ayarlandı; genel karakter $direction yöne taşındı.",
                    badge = badge,
                    tone = ExplanationTone.NEUTRAL,
                )
            } else {
                val source = if (useAuto) "Autopilot" else "Manual"
                val direction = if (warmer) "warmer and smoother" else "brighter and more open"
                SoundExplanationItem(
                    title = "Tone Tilt ($source)",
                    detail = "Spectral tilt is set to $badge, gently shifting overall balance toward a $direction signature.",
                    badge = badge,
                    tone = ExplanationTone.NEUTRAL,
                )
            },
        )
    }

    private fun addVocalClarityItem(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        val useAuto = settings.autoProfileEnabled && abs(telemetry.autoVocalClarityDb) >= CLARITY_THRESHOLD_DB
        val clarity = if (useAuto) telemetry.autoVocalClarityDb else settings.vocalClarityDb
        if (!clarity.isFinite() || abs(clarity) < CLARITY_THRESHOLD_DB) return

        val badge = formatSignedDb(clarity)
        items.add(
            if (isTurkish) {
                val source = if (useAuto) "Otopilot" else "Manuel"
                SoundExplanationItem(
                    title = "Vokal Netliği ($source)",
                    detail = "Orta-üst vokal varlığı $badge ile desteklenerek insan sesi ve detay ayrımı belirginleştirildi.",
                    badge = badge,
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                val source = if (useAuto) "Autopilot" else "Manual"
                SoundExplanationItem(
                    title = "Vocal Clarity ($source)",
                    detail = "Upper-mid vocal presence is lifted by $badge to bring voice detail forward cleanly.",
                    badge = badge,
                    tone = ExplanationTone.POSITIVE,
                )
            },
        )
    }

    private fun addMacroItems(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        val bass = if (settings.autoProfileEnabled) telemetry.autoBassMacroDb else settings.bassMacroDb
        if (bass.isFinite() && abs(bass) >= MACRO_THRESHOLD_DB) {
            val badge = formatSignedDb(bass)
            val isBoost = bass > 0f
            items.add(
                if (isTurkish) {
                    SoundExplanationItem(
                        title = "Sub-Bas Makrosu",
                        detail = if (isBoost) {
                            "Alt bas gövdesi $badge ile dolgunlaştırıldı."
                        } else {
                            "Fazla bas yığılmasını önlemek için alt frekanslar $badge sıkılaştırıldı."
                        },
                        badge = badge,
                        tone = ExplanationTone.NEUTRAL,
                    )
                } else {
                    SoundExplanationItem(
                        title = "Sub-Bass Macro",
                        detail = if (isBoost) {
                            "Sub-bass body is reinforced by $badge for deeper low-end weight."
                        } else {
                            "Low-end energy is trimmed by $badge to prevent boominess."
                        },
                        badge = badge,
                        tone = ExplanationTone.NEUTRAL,
                    )
                },
            )
        }

        val air = if (settings.autoProfileEnabled) telemetry.autoAirMacroDb else settings.airMacroDb
        if (air.isFinite() && abs(air) >= MACRO_THRESHOLD_DB) {
            val badge = formatSignedDb(air)
            val isBoost = air > 0f
            items.add(
                if (isTurkish) {
                    SoundExplanationItem(
                        title = "Hava (Air) Makrosu",
                        detail = if (isBoost) {
                            "Üst tiz parlaklığı ve sahne ferahlığı $badge ile açıldı."
                        } else {
                            "Keskinliği azaltmak için en üst frekanslar $badge yumuşatıldı."
                        },
                        badge = badge,
                        tone = ExplanationTone.NEUTRAL,
                    )
                } else {
                    SoundExplanationItem(
                        title = "Air Macro",
                        detail = if (isBoost) {
                            "Upper-treble extension and sparkle are lifted by $badge."
                        } else {
                            "Top-end sheen is attenuated by $badge to keep highs smooth."
                        },
                        badge = badge,
                        tone = ExplanationTone.NEUTRAL,
                    )
                },
            )
        }
    }

    private fun addDeEsserItem(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        val mode = if (settings.autoProfileEnabled) telemetry.autoDeEsserMode else settings.deEsserMode
        if (mode == DeEsserMode.OFF) return

        val badge = mode.name
        items.add(
            if (isTurkish) {
                val strength = if (mode == DeEsserMode.STRONG) "güçlü" else "nazik"
                SoundExplanationItem(
                    title = "De-Esser Aktif",
                    detail = "Keskin 's/ş' ıslıklamalarını yumuşatmak için $strength de-esser koruması devrede.",
                    badge = badge,
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                val strength = if (mode == DeEsserMode.STRONG) "strong" else "gentle"
                SoundExplanationItem(
                    title = "De-Esser Active",
                    detail = "Applying $strength sibilance control to tame harsh vocal and cymbal peaks.",
                    badge = badge,
                    tone = ExplanationTone.POSITIVE,
                )
            },
        )
    }

    private fun addMbcItem(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        val mode = when {
            settings.autoProfileEnabled -> telemetry.autoMbcMode
            settings.mbcEnabled -> settings.mbcMode
            else -> MbcMode.OFF
        }
        if (mode == MbcMode.OFF) return

        val badge = mode.name
        items.add(
            if (isTurkish) {
                SoundExplanationItem(
                    title = "Çok Bantlı Dinamik Kontrol (MBC)",
                    detail = "${telemetry.mbcBandCount} bantlı dinamik sıkıştırma ($badge) geçişleri dengeliyor.",
                    badge = badge,
                    tone = ExplanationTone.NEUTRAL,
                )
            } else {
                SoundExplanationItem(
                    title = "Multi-Band Dynamics (MBC)",
                    detail = "${telemetry.mbcBandCount}-band dynamic control ($badge) is stabilizing dense transients.",
                    badge = badge,
                    tone = ExplanationTone.NEUTRAL,
                )
            },
        )
    }

    private fun addBtTrebleGuardItem(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        isTurkish: Boolean,
    ) {
        if (!telemetry.btCodecTrebleGuardActive) return
        items.add(
            if (isTurkish) {
                SoundExplanationItem(
                    title = "Bluetooth Kodek Tiz Koruması",
                    detail = "Kayıplı Bluetooth kodeklerinde (AAC/SBC) sıkıştırma bozulmasını önlemek için üst tiz artışı sınırlandırıldı.",
                    badge = "BT GUARD",
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                SoundExplanationItem(
                    title = "Bluetooth Codec Treble Guard",
                    detail = "Upper-treble boost is constrained for lossy Bluetooth codecs (AAC/SBC) to prevent compression harshness.",
                    badge = "BT GUARD",
                    tone = ExplanationTone.POSITIVE,
                )
            },
        )
    }

    private fun addEarCalibrationItem(
        items: MutableList<SoundExplanationItem>,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        if (!settings.earCalibrationEnabled) return
        val activeBands = settings.earCalibrationGains31Db.count { it.isFinite() && abs(it) >= EAR_CAL_THRESHOLD_DB }
        if (activeBands == 0) return

        items.add(
            if (isTurkish) {
                SoundExplanationItem(
                    title = "Kişisel Kulak Kalibrasyonu",
                    detail = "$activeBands frekans bandında kişisel işitme telafisi aktif eğriye eklendi.",
                    badge = "EAR CAL",
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                SoundExplanationItem(
                    title = "Personal Ear Calibration",
                    detail = "Personalized hearing compensation is active across $activeBands frequency bands.",
                    badge = "EAR CAL",
                    tone = ExplanationTone.POSITIVE,
                )
            },
        )
    }

    private fun addSurgicalPeqItem(
        items: MutableList<SoundExplanationItem>,
        settings: OrbitSettings,
        isTurkish: Boolean,
    ) {
        if (!settings.userPeqEnabled) return
        val activeCount = settings.userParametricBands.count {
            it.enabled && it.gainDb.isFinite() && abs(it.gainDb) >= PEQ_GAIN_THRESHOLD_DB
        }
        if (activeCount == 0) return

        items.add(
            if (isTurkish) {
                SoundExplanationItem(
                    title = "Cerrahi Parametrik EQ",
                    detail = "$activeCount adet aktif parametrik filtre hassas frekans düzeltmesi uyguluyor.",
                    badge = "$activeCount PEQ",
                    tone = ExplanationTone.NEUTRAL,
                )
            } else {
                SoundExplanationItem(
                    title = "Surgical Parametric EQ",
                    detail = "$activeCount active parametric filter(s) are sculpting targeted frequencies.",
                    badge = "$activeCount PEQ",
                    tone = ExplanationTone.NEUTRAL,
                )
            },
        )
    }

    private fun addPreampHeadroomItem(
        items: MutableList<SoundExplanationItem>,
        telemetry: LiveAudioTelemetry,
        isTurkish: Boolean,
    ) {
        val raw = telemetry.preampAttenuationDb
        if (!raw.isFinite() || abs(raw) < PREAMP_THRESHOLD_DB) return

        val attenuationDb = -abs(raw)
        val badge = formatSignedDb(attenuationDb)
        items.add(
            if (isTurkish) {
                SoundExplanationItem(
                    title = "Preamp Headroom Koruması",
                    detail = "Dijital kırpılmayı (clipping) önlemek için giriş kazancı $badge düşürüldü.",
                    badge = badge,
                    tone = ExplanationTone.POSITIVE,
                )
            } else {
                SoundExplanationItem(
                    title = "Preamp Headroom Protection",
                    detail = "Input gain is attenuated by $badge to preserve peak headroom without digital clipping.",
                    badge = badge,
                    tone = ExplanationTone.POSITIVE,
                )
            },
        )
    }

    private fun formatSignedDb(value: Float, decimals: Int = 1): String {
        val formatted = String.format(Locale.US, "%+.${decimals}f", value)
        return "$formatted dB"
    }
}
