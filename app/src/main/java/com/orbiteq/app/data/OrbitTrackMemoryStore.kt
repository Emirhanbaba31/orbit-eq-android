package com.orbiteq.app.data

import com.orbiteq.app.model.TrackAcousticSignature

internal class OrbitTrackMemoryStore {

    private val cache: MutableMap<String, TrackAcousticSignature> = LinkedHashMap()

    fun get(trackKey: String): TrackAcousticSignature? {
        val trimmed = trackKey.trim()
        if (trimmed.isEmpty()) return null
        return cache[trimmed]
    }

    fun mergePersisted(persisted: Map<String, TrackAcousticSignature>) {
        for ((k, v) in persisted) {
            if (!cache.containsKey(k)) {
                cache[k] = v
            }
        }
    }

    fun saveAndSnapshot(signature: TrackAcousticSignature): Map<String, TrackAcousticSignature>? {
        val key = signature.trackKey.trim()
        if (key.isEmpty()) return null
        cache[key] = signature.copy(trackKey = key)
        if (cache.size > HistoryCodec.MAX_TRACK_ACOUSTIC_CACHE) {
            val pruned = cache.values
                .sortedByDescending { it.updatedAtMs }
                .take(HistoryCodec.MAX_TRACK_ACOUSTIC_CACHE)
            cache.clear()
            for (item in pruned) {
                cache[item.trackKey] = item
            }
        }
        return LinkedHashMap(cache)
    }

    fun clear() {
        cache.clear()
    }
}
