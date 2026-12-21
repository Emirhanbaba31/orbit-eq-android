package com.orbiteq.app.data

import com.orbiteq.app.dsp.AppRuleResolver
import com.orbiteq.app.dsp.AutoProfileReason
import com.orbiteq.app.dsp.ParametricFilterType
import com.orbiteq.app.model.AppRule
import com.orbiteq.app.model.AppRuleAction
import com.orbiteq.app.model.BluetoothCodecMode
import com.orbiteq.app.model.CustomHeadphoneProfile
import com.orbiteq.app.model.CustomPreset
import com.orbiteq.app.model.DeEsserMode
import com.orbiteq.app.model.DeviceDspBundle
import com.orbiteq.app.model.HeadphoneProfile
import com.orbiteq.app.model.MbcMode
import com.orbiteq.app.model.PersonalTaste
import com.orbiteq.app.model.PleasureMode
import com.orbiteq.app.model.TrackAcousticSignature
import com.orbiteq.app.model.TrackActivityEntry
import com.orbiteq.app.model.UserParametricBand
import org.json.JSONArray
import org.json.JSONObject

object HistoryCodec {

    const val MAX_HISTORY_ITEMS = 50
    const val MAX_USER_PEQ_BANDS = 6
    const val MAX_TRACK_ACOUSTIC_CACHE = 240
    const val PRE_EQ_BAND_COUNT = 31
    private const val BAND_COUNT = 10
    private const val MIN_GAIN_DB = -15f
    private const val MAX_GAIN_DB = 15f

    fun appendHistory(
        existing: List<TrackActivityEntry>,
        newEntry: TrackActivityEntry,
        maxItems: Int = MAX_HISTORY_ITEMS,
    ): List<TrackActivityEntry> {
        if (maxItems <= 0) return emptyList()
        val newKey = AppRuleResolver.trackKey(newEntry.packageName, newEntry.trackTitle)
        val result = ArrayList<TrackActivityEntry>(minOf(existing.size + 1, maxItems))
        val seenKeys = HashSet<String>(minOf(existing.size + 1, maxItems))
        result.add(newEntry)
        seenKeys.add(newKey)

        for (entry in existing) {
            if (result.size >= maxItems) break
            val key = AppRuleResolver.trackKey(entry.packageName, entry.trackTitle)
            if (seenKeys.add(key)) {
                result.add(entry)
            }
        }
        return result
    }

    fun encodeHistory(items: List<TrackActivityEntry>): String {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("packageName", item.packageName)
            obj.put("appName", item.appName)
            obj.put("trackTitle", item.trackTitle)
            obj.put("artist", item.artist)
            obj.put("modeUsed", item.modeUsed.name)
            obj.put("spectralTag", item.spectralTag)
            obj.put("timestampMs", item.timestampMs)
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeHistory(json: String?): List<TrackActivityEntry> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return try {
            val array = JSONArray(trimmed)
            val result = ArrayList<TrackActivityEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.safeString("id")
                val packageName = obj.safeString("packageName")
                val trackTitle = obj.safeString("trackTitle")
                if (packageName.isBlank() || trackTitle.isBlank()) continue
                val modeUsed = parseEnum<PleasureMode>(obj.safeString("modeUsed")) ?: PleasureMode.NOVA
                result.add(
                    TrackActivityEntry(
                        id = id.ifEmpty { "$packageName|$trackTitle|$i" },
                        packageName = packageName,
                        appName = obj.safeString("appName", packageName),
                        trackTitle = trackTitle,
                        artist = obj.safeString("artist"),
                        modeUsed = modeUsed,
                        spectralTag = obj.safeString("spectralTag", "Balanced").ifEmpty { "Balanced" },
                        timestampMs = obj.optLong("timestampMs", 0L),
                    ),
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodePinnedTracks(map: Map<String, PleasureMode>): String = encodeEnumMap(map)

    fun decodePinnedTracks(json: String?): Map<String, PleasureMode> = decodeEnumMap(json)

    fun encodeAppRules(map: Map<String, AppRule>): String {
        val root = JSONObject()
        for ((key, rule) in map) {
            if (key.isBlank() || rule.packageName.isBlank()) continue
            val obj = JSONObject()
            obj.put("packageName", rule.packageName)
            obj.put("displayName", rule.displayName)
            obj.put("action", rule.action.name)
            obj.put("mode", rule.mode.name)
            root.put(key, obj)
        }
        return root.toString()
    }

    fun decodeAppRules(json: String?): Map<String, AppRule> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        return try {
            val root = JSONObject(trimmed)
            val result = LinkedHashMap<String, AppRule>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val packageName = obj.safeString("packageName", key)
                if (key.isBlank() || packageName.isBlank()) continue
                val action = parseEnum<AppRuleAction>(obj.safeString("action")) ?: continue
                val mode = parseEnum<PleasureMode>(obj.safeString("mode")) ?: continue
                val displayName = obj.safeString("displayName", packageName).ifEmpty { packageName }
                result[key] = AppRule(
                    packageName = packageName,
                    displayName = displayName,
                    action = action,
                    mode = mode,
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun encodeDeviceProfiles(map: Map<String, HeadphoneProfile>): String = encodeEnumMap(map)

    fun decodeDeviceProfiles(json: String?): Map<String, HeadphoneProfile> = decodeEnumMap(json)

    fun encodeDeviceModes(map: Map<String, PleasureMode>): String = encodeEnumMap(map)

    fun decodeDeviceModes(json: String?): Map<String, PleasureMode> = decodeEnumMap(json)

    fun encodeStringMap(map: Map<String, String>): String {
        val root = JSONObject()
        for ((key, value) in map) {
            if (key.isNotBlank() && value.isNotBlank()) {
                root.put(key, value)
            }
        }
        return root.toString()
    }

    fun decodeStringMap(json: String?): Map<String, String> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        return try {
            val root = JSONObject(trimmed)
            val result = LinkedHashMap<String, String>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) continue
                val value = (root.opt(key) as? String)?.takeIf { it.isNotBlank() } ?: continue
                result[key] = value
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun encodeCustomPresets(list: List<CustomPreset>): String {
        val array = JSONArray()
        for (preset in list) {
            if (preset.id.isBlank() || preset.name.isBlank()) continue
            val obj = JSONObject()
            obj.put("id", preset.id)
            obj.put("name", preset.name)
            obj.put("mode", preset.mode.name)
            obj.put("intensity", preset.intensity.coerceIn(0, 100))
            obj.put("bassMacroDb", finiteOrZero(preset.bassMacroDb).toDouble())
            obj.put("airMacroDb", finiteOrZero(preset.airMacroDb).toDouble())
            obj.put("trimsDb", floatListToJsonArray(normalizeTrims(preset.trimsDb)))
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeCustomPresets(json: String?): List<CustomPreset> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return try {
            val array = JSONArray(trimmed)
            val result = ArrayList<CustomPreset>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.safeString("id")
                val name = obj.safeString("name")
                val mode = parseEnum<PleasureMode>(obj.safeString("mode")) ?: continue
                if (id.isBlank() || name.isBlank()) continue
                result.add(
                    CustomPreset(
                        id = id,
                        name = name,
                        mode = mode,
                        intensity = obj.optInt("intensity", 78).coerceIn(0, 100),
                        bassMacroDb = obj.safeFloat("bassMacroDb"),
                        airMacroDb = obj.safeFloat("airMacroDb"),
                        trimsDb = jsonArrayToFloatList(obj.optJSONArray("trimsDb"), BAND_COUNT),
                    ),
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeCustomHeadphoneProfiles(list: List<CustomHeadphoneProfile>): String {
        val array = JSONArray()
        for (profile in list) {
            if (profile.id.isBlank() || profile.name.isBlank()) continue
            val obj = JSONObject()
            obj.put("id", profile.id)
            obj.put("name", profile.name)
            obj.put("gains31Db", floatListToJsonArray(normalizeGains31(profile.gains31Db)))
            obj.put("extraHeadroomDb", sanitizeHeadroom(profile.extraHeadroomDb).toDouble())
            obj.put("sourceLabel", profile.sourceLabel.trim().ifEmpty { "AutoEQ" })
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeCustomHeadphoneProfiles(json: String?): List<CustomHeadphoneProfile> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return try {
            val array = JSONArray(trimmed)
            val result = ArrayList<CustomHeadphoneProfile>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.safeString("id")
                val name = obj.safeString("name")
                if (id.isBlank() || name.isBlank()) continue
                result.add(
                    CustomHeadphoneProfile(
                        id = id,
                        name = name,
                        gains31Db = jsonArrayToFloatList(
                            array = obj.optJSONArray("gains31Db"),
                            count = PRE_EQ_BAND_COUNT,
                            minValue = MIN_GAIN_DB,
                            maxValue = MAX_GAIN_DB,
                        ),
                        extraHeadroomDb = sanitizeHeadroom(obj.safeFloat("extraHeadroomDb")),
                        sourceLabel = obj.safeString("sourceLabel", "AutoEQ").trim().ifEmpty { "AutoEQ" },
                    ),
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeTrims(trims: List<Float>): String = floatListToJsonArray(normalizeTrims(trims)).toString()

    fun decodeTrims(json: String?): List<Float> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return zeroList(BAND_COUNT)
        return try {
            jsonArrayToFloatList(JSONArray(trimmed), BAND_COUNT)
        } catch (_: Exception) {
            zeroList(BAND_COUNT)
        }
    }

    fun normalizeTrims(trims: List<Float>): List<Float> =
        List(BAND_COUNT) { index -> finiteOrZero(trims.getOrElse(index) { 0f }) }

    fun normalizeGains31(gains: List<Float>): List<Float> =
        List(PRE_EQ_BAND_COUNT) { index ->
            sanitizeClampedFinite(gains.getOrElse(index) { 0f }, MIN_GAIN_DB, MAX_GAIN_DB)
        }

    fun encodeFloatList(values: List<Float>): String = floatListToJsonArray(values).toString()

    fun decodeFloatList(
        json: String?,
        minValue: Float = -48f,
        maxValue: Float = 15f,
    ): List<Float> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return try {
            val array = JSONArray(trimmed)
            List(array.length()) { idx ->
                val raw = array.optDouble(idx, Double.NaN).toFloat()
                sanitizeClampedFinite(raw, minValue, maxValue)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeUserParametricBands(bands: List<UserParametricBand>): String {
        val array = JSONArray()
        for (band in bands.take(MAX_USER_PEQ_BANDS)) {
            if (band.id.isBlank()) continue
            val obj = JSONObject()
            obj.put("id", band.id)
            obj.put("enabled", band.enabled)
            obj.put("type", band.type.name)
            obj.put("freqHz", sanitizeClampedFinite(band.freqHz, 20f, 18000f).toDouble())
            obj.put("gainDb", sanitizeClampedFinite(band.gainDb, -12f, 12f).toDouble())
            obj.put("q", sanitizeClampedFinite(band.q, 0.3f, 10f).toDouble())
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeUserParametricBands(json: String?): List<UserParametricBand> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return try {
            val array = JSONArray(trimmed)
            val result = ArrayList<UserParametricBand>(minOf(array.length(), MAX_USER_PEQ_BANDS))
            val seenIds = HashSet<String>()
            for (i in 0 until array.length()) {
                if (result.size >= MAX_USER_PEQ_BANDS) break
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.safeString("id").trim()
                if (id.isEmpty() || !seenIds.add(id)) continue
                val type = parseEnum<ParametricFilterType>(obj.safeString("type")) ?: ParametricFilterType.PK
                val freq = sanitizeClampedFinite(obj.safeFloat("freqHz", 1000f), 20f, 18000f)
                val gain = sanitizeClampedFinite(obj.safeFloat("gainDb", 0f), -12f, 12f)
                val q = sanitizeClampedFinite(obj.safeFloat("q", 1.41f), 0.3f, 10f)
                result.add(
                    UserParametricBand(
                        id = id,
                        enabled = obj.optBoolean("enabled", true),
                        type = type,
                        freqHz = if (freq < 20f) 1000f else freq,
                        gainDb = gain,
                        q = if (q < 0.3f) 1.41f else q,
                    ),
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Bass, vocals and treble in dB, separated by spaces. */
    fun encodePersonalTaste(taste: PersonalTaste): String =
        taste.sanitized().run { "$bassDb $vocalDb $trebleDb" }

    fun decodePersonalTaste(text: String?): PersonalTaste? {
        val values = text?.trim()?.split(' ')?.map { it.toFloatOrNull() ?: return null } ?: return null
        return if (values.size == 3) PersonalTaste(values[0], values[1], values[2]).sanitized() else null
    }

    fun encodeTrackAcousticCache(cache: Map<String, TrackAcousticSignature>): String {
        val capped = cache.values
            .filter { it.trackKey.isNotBlank() }
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_TRACK_ACOUSTIC_CACHE)
        val array = JSONArray()
        for (sig in capped) {
            val obj = JSONObject()
            obj.put("trackKey", sig.trackKey)
            obj.put("lockedMode", sig.lockedMode.name)
            obj.put("reason", sig.reason.name)
            obj.put("toneTiltDbPerOct", sanitizeClampedFinite(sig.toneTiltDbPerOct, -1.5f, 1.5f).toDouble())
            obj.put("vocalClarityDb", sanitizeClampedFinite(sig.vocalClarityDb, 0f, 4f).toDouble())
            obj.put("bassMacroDb", sanitizeClampedFinite(sig.bassMacroDb, -3f, 4f).toDouble())
            obj.put("airMacroDb", sanitizeClampedFinite(sig.airMacroDb, -3f, 4f).toDouble())
            obj.put("deEsserMode", sig.deEsserMode.name)
            obj.put("mbcMode", sig.mbcMode.name)
            obj.put("updatedAtMs", sig.updatedAtMs)
            if (sig.spectrumMemory.isNotEmpty()) {
                val spectrum = JSONArray()
                for (v in sig.spectrumMemory) spectrum.put(Math.round(sanitizeClampedFinite(v, -120f, 0f) * 10))
                obj.put("spectrum", spectrum)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeTrackAcousticCache(json: String?): Map<String, TrackAcousticSignature> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        return try {
            val array = JSONArray(trimmed)
            val result = LinkedHashMap<String, TrackAcousticSignature>()
            for (i in 0 until array.length()) {
                if (result.size >= MAX_TRACK_ACOUSTIC_CACHE) break
                val obj = array.optJSONObject(i) ?: continue
                val key = obj.safeString("trackKey").trim()
                if (key.isEmpty()) continue
                val mode = parseEnum<PleasureMode>(obj.safeString("lockedMode")) ?: continue
                val reason = parseEnum<AutoProfileReason>(obj.safeString("reason")) ?: AutoProfileReason.BALANCED_MIX
                val deEsser = parseEnum<DeEsserMode>(obj.safeString("deEsserMode")) ?: DeEsserMode.OFF
                val mbc = parseEnum<MbcMode>(obj.safeString("mbcMode")) ?: MbcMode.OFF
                result[key] = TrackAcousticSignature(
                    trackKey = key,
                    lockedMode = mode,
                    reason = reason,
                    toneTiltDbPerOct = sanitizeClampedFinite(obj.safeFloat("toneTiltDbPerOct", 0f), -1.5f, 1.5f),
                    vocalClarityDb = sanitizeClampedFinite(obj.safeFloat("vocalClarityDb", 0f), 0f, 4f),
                    bassMacroDb = sanitizeClampedFinite(obj.safeFloat("bassMacroDb", 0f), -3f, 4f),
                    airMacroDb = sanitizeClampedFinite(obj.safeFloat("airMacroDb", 0f), -3f, 4f),
                    deEsserMode = deEsser,
                    mbcMode = mbc,
                    updatedAtMs = obj.optLong("updatedAtMs", 0L),
                    spectrumMemory = obj.optJSONArray("spectrum")?.let { spectrum ->
                        List(spectrum.length()) { spectrum.optDouble(it, Double.NaN).toFloat() / 10f }
                            .takeIf { values -> values.all { it.isFinite() } }
                    }.orEmpty(),
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun encodeDeviceDspBundle(bundle: DeviceDspBundle): String {
        return JSONObject().apply {
            put("safeDspMode", bundle.safeDspMode)
            put("btCodecMode", bundle.btCodecMode.name)
            put("manualPreampDb", sanitizeClampedFinite(bundle.manualPreampDb, -6f, 0f).toDouble())
            put("autoProfileEnabled", bundle.autoProfileEnabled)
            put("nightModeEnabled", bundle.nightModeEnabled)
            put("trueHeadroomMode", bundle.trueHeadroomMode)
        }.toString()
    }

    fun decodeDeviceDspBundle(json: String?): DeviceDspBundle? {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val obj = JSONObject(trimmed)
            val codecMode = parseEnum<BluetoothCodecMode>(obj.safeString("btCodecMode"))
                ?: BluetoothCodecMode.AUTO
            DeviceDspBundle(
                safeDspMode = (obj.opt("safeDspMode") as? Boolean) ?: false,
                btCodecMode = codecMode,
                manualPreampDb = sanitizeClampedFinite(obj.safeFloat("manualPreampDb", 0f), -6f, 0f),
                autoProfileEnabled = (obj.opt("autoProfileEnabled") as? Boolean) ?: false,
                nightModeEnabled = (obj.opt("nightModeEnabled") as? Boolean) ?: false,
                trueHeadroomMode = (obj.opt("trueHeadroomMode") as? Boolean) ?: false,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeDeviceDspBundles(bundles: Map<String, DeviceDspBundle>): String {
        val root = JSONObject()
        for ((key, bundle) in bundles) {
            val trimmed = key.trim()
            if (trimmed.isEmpty()) continue
            val obj = JSONObject().apply {
                put("safeDspMode", bundle.safeDspMode)
                put("btCodecMode", bundle.btCodecMode.name)
                put("manualPreampDb", sanitizeClampedFinite(bundle.manualPreampDb, -6f, 0f).toDouble())
                put("autoProfileEnabled", bundle.autoProfileEnabled)
                put("nightModeEnabled", bundle.nightModeEnabled)
                put("trueHeadroomMode", bundle.trueHeadroomMode)
            }
            root.put(trimmed, obj)
        }
        return root.toString()
    }

    fun decodeDeviceDspBundles(json: String?): Map<String, DeviceDspBundle> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        return try {
            val root = JSONObject(trimmed)
            val result = LinkedHashMap<String, DeviceDspBundle>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) continue
                val obj = root.optJSONObject(key) ?: continue
                val codecMode = parseEnum<BluetoothCodecMode>(obj.safeString("btCodecMode"))
                    ?: BluetoothCodecMode.AUTO
                result[key.trim()] = DeviceDspBundle(
                    safeDspMode = (obj.opt("safeDspMode") as? Boolean) ?: false,
                    btCodecMode = codecMode,
                    manualPreampDb = sanitizeClampedFinite(obj.safeFloat("manualPreampDb", 0f), -6f, 0f),
                    autoProfileEnabled = (obj.opt("autoProfileEnabled") as? Boolean) ?: false,
                    nightModeEnabled = (obj.opt("nightModeEnabled") as? Boolean) ?: false,
                    trueHeadroomMode = (obj.opt("trueHeadroomMode") as? Boolean) ?: false,
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun floatListToJsonArray(values: List<Float>): JSONArray {
        val array = JSONArray()
        for (value in values) {
            array.put(finiteOrZero(value).toDouble())
        }
        return array
    }

    private fun jsonArrayToFloatList(
        array: JSONArray?,
        count: Int,
        minValue: Float? = null,
        maxValue: Float? = null,
    ): List<Float> {
        if (array == null) return zeroList(count)
        return List(count) { index ->
            if (index >= array.length() || array.isNull(index)) {
                0f
            } else {
                val raw = array.optDouble(index, Double.NaN).toFloat()
                if (!raw.isFinite()) {
                    0f
                } else if (minValue != null && maxValue != null) {
                    val clamped = raw.coerceIn(minValue, maxValue)
                    if (clamped == 0f) 0f else clamped
                } else {
                    if (raw == 0f) 0f else raw
                }
            }
        }
    }

    private fun zeroList(count: Int): List<Float> = List(count) { 0f }

    private fun finiteOrZero(value: Float): Float =
        if (value.isFinite()) (if (value == 0f) 0f else value) else 0f

    private fun sanitizeClampedFinite(value: Float, min: Float, max: Float): Float {
        if (!value.isFinite()) return 0f
        val clamped = value.coerceIn(min, max)
        return if (clamped == 0f) 0f else clamped
    }

    private fun sanitizeHeadroom(value: Float): Float =
        sanitizeClampedFinite(value, 0f, MAX_GAIN_DB)

    private fun <E : Enum<E>> encodeEnumMap(map: Map<String, E>): String {
        val root = JSONObject()
        for ((key, value) in map) {
            if (key.isNotBlank()) {
                root.put(key, value.name)
            }
        }
        return root.toString()
    }

    private inline fun <reified E : Enum<E>> decodeEnumMap(json: String?): Map<String, E> {
        val trimmed = json?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        return try {
            val root = JSONObject(trimmed)
            val result = LinkedHashMap<String, E>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isBlank()) continue
                val enumValue = parseEnum<E>(root.safeString(key)) ?: continue
                result[key] = enumValue
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private inline fun <reified E : Enum<E>> parseEnum(raw: String): E? {
        if (raw.isEmpty()) return null
        return enumValues<E>().firstOrNull { it.name == raw }
    }

    private fun JSONObject.safeString(key: String, default: String = ""): String =
        (opt(key) as? String) ?: default

    private fun JSONObject.safeFloat(key: String, default: Float = 0f): Float {
        if (isNull(key)) return default
        val raw = optDouble(key, default.toDouble()).toFloat()
        return if (raw.isFinite()) raw else default
    }
}
