package com.orbiteq.app.dsp

import androidx.compose.runtime.Immutable
import com.orbiteq.app.model.CustomHeadphoneProfile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Immutable
data class OnlineAutoEqEntry(
    val id: String,
    val name: String,
    val source: String,
    val relativePath: String,
)

sealed interface OnlineIndexRefreshResult {
    data class Success(
        val entries: List<OnlineAutoEqEntry>,
        val fromCache: Boolean,
    ) : OnlineIndexRefreshResult

    data class Error(
        val message: String,
    ) : OnlineIndexRefreshResult
}

sealed interface OnlineProfileFetchResult {
    data class Success(
        val profile: CustomHeadphoneProfile,
    ) : OnlineProfileFetchResult

    data class Error(
        val message: String,
    ) : OnlineProfileFetchResult
}

object AutoEqOnlineIndex {

    const val DEFAULT_INDEX_URL =
        "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md"
    const val RAW_RESULTS_BASE_URL =
        "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/"

    private const val ALLOWED_HOST = "raw.githubusercontent.com"
    private const val MAX_INDEX_BYTES = 8 * 1024 * 1024
    private const val MAX_PROFILE_BYTES = 1024 * 1024
    private const val IO_BUFFER_SIZE = 8192
    private const val USER_AGENT = "OrbitEQ-Android/1.0"
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val BY_PREFIX_REGEX = Regex("^by\\s+(.+)$", RegexOption.IGNORE_CASE)

    fun parseIndexMarkdown(markdown: String): List<OnlineAutoEqEntry> {
        if (markdown.isBlank()) return emptyList()

        val seenCanonicalPaths = HashSet<String>()
        val entries = ArrayList<OnlineAutoEqEntry>()

        for (rawLine in markdown.lineSequence()) {
            val line = rawLine.trim()
            if (line.length < 6) continue
            val bulletStripped = when {
                line.startsWith("- ") -> line.substring(2).trimStart()
                line.startsWith("* ") -> line.substring(2).trimStart()
                else -> continue
            }
            if (!bulletStripped.startsWith("[")) continue

            val parsed = parseMarkdownLinkLine(bulletStripped) ?: continue
            val (rawName, rawTarget, trailing) = parsed

            val cleanedPath = normalizeRelativePath(rawTarget) ?: continue
            val canonicalPath = cleanedPath
                .split('/')
                .filter { it.isNotEmpty() }
                .joinToString("/") { decodePercentSegment(it).lowercase(Locale.ROOT) }
            if (canonicalPath.isEmpty() || !seenCanonicalPaths.add(canonicalPath)) continue

            val cleanName = sanitizeField(rawName)
            if (cleanName.isEmpty()) continue

            val sourceFromTrailing = BY_PREFIX_REGEX.matchEntire(trailing)
                ?.groupValues
                ?.get(1)
                ?.let { sanitizeField(it) }
                ?.takeIf { it.isNotEmpty() }

            val cleanSource = sourceFromTrailing
                ?: decodePercentSegment(cleanedPath.substringBefore('/')).let { sanitizeField(it) }
                    .takeIf { it.isNotEmpty() }
                ?: "AutoEQ"

            val stableId = "online_${fnv1a64Hex(canonicalPath)}"
            entries.add(
                OnlineAutoEqEntry(
                    id = stableId,
                    name = cleanName,
                    source = cleanSource,
                    relativePath = cleanedPath,
                ),
            )
        }

        return entries
    }

    fun buildGraphicEqUrl(entry: OnlineAutoEqEntry): String {
        val cleanedPath = normalizeRelativePath(entry.relativePath)
            ?: throw IllegalArgumentException("Invalid AutoEQ relative path")
        val segments = cleanedPath.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) {
            throw IllegalArgumentException("Invalid AutoEQ relative path")
        }
        val encodedSegments = segments.map { segment ->
            encodePathSegment(decodePercentSegment(segment))
        }
        val encodedPath = encodedSegments.joinToString("/")
        val encodedModel = encodedSegments.last()
        return "$RAW_RESULTS_BASE_URL$encodedPath/$encodedModel%20GraphicEQ.txt"
    }

    fun encodeTsvCache(entries: List<OnlineAutoEqEntry>): String {
        if (entries.isEmpty()) return ""
        val sb = StringBuilder(entries.size * 64)
        for ((index, entry) in entries.withIndex()) {
            if (index > 0) sb.append('\n')
            sb.append(sanitizeField(entry.id))
            sb.append('\t')
            sb.append(sanitizeField(entry.name))
            sb.append('\t')
            sb.append(sanitizeField(entry.source))
            sb.append('\t')
            sb.append(sanitizeField(entry.relativePath))
        }
        return sb.toString()
    }

    fun decodeTsvCache(tsv: String): List<OnlineAutoEqEntry> {
        if (tsv.isBlank()) return emptyList()
        val entries = ArrayList<OnlineAutoEqEntry>()
        for (rawLine in tsv.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val parts = line.split('\t')
            if (parts.size != 4) continue
            val id = parts[0].trim()
            val name = parts[1].trim()
            val source = parts[2].trim().ifEmpty { "AutoEQ" }
            val relativePath = normalizeRelativePath(parts[3]) ?: continue
            if (id.isEmpty() || name.isEmpty()) continue
            entries.add(
                OnlineAutoEqEntry(
                    id = id,
                    name = name,
                    source = source,
                    relativePath = relativePath,
                ),
            )
        }
        return entries
    }

    fun search(
        entries: List<OnlineAutoEqEntry>,
        query: String,
        limit: Int = 80,
    ): List<OnlineAutoEqEntry> {
        if (entries.isEmpty() || limit <= 0) return emptyList()

        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        if (normalizedQuery.isEmpty()) {
            return entries
                .sortedWith(
                    compareByDescending<OnlineAutoEqEntry> { sourcePreferenceRank(it.source) }
                        .thenBy { it.name.lowercase(Locale.ROOT) },
                )
                .take(limit)
        }

        val tokens = normalizedQuery.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return entries.take(limit)

        val scored = ArrayList<ScoredEntry>()
        for (entry in entries) {
            val nameLower = entry.name.lowercase(Locale.ROOT)
            val sourceLower = entry.source.lowercase(Locale.ROOT)

            var allMatch = true
            var nameTokenHits = 0
            var nameWordPrefixHits = 0
            var sourceOnlyHits = 0

            for (token in tokens) {
                val inName = nameLower.contains(token)
                val inSource = sourceLower.contains(token)
                if (!inName && !inSource) {
                    allMatch = false
                    break
                }
                if (inName) {
                    nameTokenHits++
                    if (isWordPrefixMatch(nameLower, token)) {
                        nameWordPrefixHits++
                    }
                } else {
                    sourceOnlyHits++
                }
            }

            if (!allMatch) continue

            val score = when {
                nameLower == normalizedQuery -> 10_000
                nameLower.startsWith(normalizedQuery) -> 8_000
                nameLower.contains(normalizedQuery) -> 6_000
                sourceOnlyHits == 0 -> 4_000
                else -> 2_000
            } + nameTokenHits * 120 + nameWordPrefixHits * 80 - sourceOnlyHits * 40

            scored.add(
                ScoredEntry(
                    entry = entry,
                    score = score,
                    sourceRank = sourcePreferenceRank(entry.source),
                    nameLower = nameLower,
                ),
            )
        }

        scored.sortWith(
            compareByDescending<ScoredEntry> { it.score }
                .thenByDescending { it.sourceRank }
                .thenBy { it.nameLower.length }
                .thenBy { it.nameLower },
        )

        val resultSize = minOf(limit, scored.size)
        return List(resultSize) { scored[it].entry }
    }

    fun loadCachedEntries(cacheFile: File): List<OnlineAutoEqEntry> {
        if (!cacheFile.exists() || !cacheFile.isFile) return emptyList()
        return runCatching {
            decodeTsvCache(cacheFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    fun saveCachedEntries(cacheFile: File, entries: List<OnlineAutoEqEntry>) {
        val parent = cacheFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val payload = encodeTsvCache(entries)
        val tmpFile = File(parent ?: File("."), "${cacheFile.name}.tmp")
        tmpFile.writeText(payload, Charsets.UTF_8)
        if (!tmpFile.renameTo(cacheFile)) {
            if (cacheFile.exists() && cacheFile.delete() && tmpFile.renameTo(cacheFile)) {
                return
            }
            cacheFile.writeText(payload, Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    fun refreshIndexFromNetwork(
        cacheFile: File,
        indexUrl: String = DEFAULT_INDEX_URL,
        timeoutMs: Int = 12_000,
    ): OnlineIndexRefreshResult {
        return try {
            val body = downloadUtf8Text(
                urlString = indexUrl,
                timeoutMs = timeoutMs,
                maxBytes = MAX_INDEX_BYTES,
            )
            val entries = parseIndexMarkdown(body)
            if (entries.isEmpty()) {
                OnlineIndexRefreshResult.Error("AutoEQ index contained no valid headphone entries")
            } else {
                saveCachedEntries(cacheFile, entries)
                OnlineIndexRefreshResult.Success(entries = entries, fromCache = false)
            }
        } catch (e: Exception) {
            OnlineIndexRefreshResult.Error(e.message ?: e::class.java.simpleName)
        }
    }

    fun fetchProfileFromNetwork(
        entry: OnlineAutoEqEntry,
        timeoutMs: Int = 10_000,
    ): OnlineProfileFetchResult {
        return try {
            val url = buildGraphicEqUrl(entry)
            val body = downloadUtf8Text(
                urlString = url,
                timeoutMs = timeoutMs,
                maxBytes = MAX_PROFILE_BYTES,
            )
            when (val parsed = AutoEqParser.parse(body)) {
                is AutoEqParseResult.Success -> {
                    val profile = CustomHeadphoneProfile(
                        id = entry.id,
                        name = "${entry.name} (${entry.source})",
                        gains31Db = parsed.gains31Db,
                        extraHeadroomDb = 0f,
                        sourceLabel = "AutoEQ Online · ${entry.source}",
                    )
                    OnlineProfileFetchResult.Success(profile)
                }

                is AutoEqParseResult.Error -> OnlineProfileFetchResult.Error(parsed.reason)
            }
        } catch (e: Exception) {
            OnlineProfileFetchResult.Error(e.message ?: e::class.java.simpleName)
        }
    }

    private data class ScoredEntry(
        val entry: OnlineAutoEqEntry,
        val score: Int,
        val sourceRank: Int,
        val nameLower: String,
    )

    private fun parseMarkdownLinkLine(text: String): Triple<String, String, String>? {
        val splitIdx = text.indexOf("](", startIndex = 1)
        if (splitIdx <= 1) return null
        val name = text.substring(1, splitIdx).trim()
        val pathStart = splitIdx + 2
        if (pathStart >= text.length) return null

        var depth = 1
        var closeParen = -1
        for (i in pathStart until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) {
                        closeParen = i
                        break
                    }
                }
            }
        }
        if (closeParen <= pathStart) return null

        val target = text.substring(pathStart, closeParen).trim()
        val trailing = text.substring(closeParen + 1).trim()
        return Triple(name, target, trailing)
    }

    private fun normalizeRelativePath(rawPath: String): String? {
        var path = rawPath.trim()
        if (path.isEmpty() || path.contains('\u0000') || path.contains('\\')) return null
        val lower = path.lowercase(Locale.ROOT)
        if (lower.contains("://") || lower.startsWith("//") || lower.startsWith("#") || lower.startsWith("?")) {
            return null
        }
        if (path.startsWith('/')) return null
        path = path.substringBefore('#').substringBefore('?')
        while (path.startsWith("./")) {
            path = path.removePrefix("./")
        }
        path = path.trimEnd('/')
        if (path.isEmpty()) return null

        val segments = path.split('/')
        for (segment in segments) {
            if (segment.isEmpty() || segment == "." || segment == "..") {
                return null
            }
            val decoded = decodePercentSegment(segment)
            if (decoded.isEmpty() ||
                decoded == "." ||
                decoded == ".." ||
                decoded.contains('/') ||
                decoded.contains('\\') ||
                decoded.contains('\u0000')
            ) {
                return null
            }
        }
        return segments.joinToString("/")
    }

    private fun decodePercentSegment(segment: String): String {
        if (!segment.contains('%')) return segment
        val bytes = ByteArrayOutputStream(segment.length)
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            if (ch == '%' && i + 2 < segment.length) {
                val hi = hexDigit(segment[i + 1])
                val lo = hexDigit(segment[i + 2])
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
            bytes.write(utf8)
            i++
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private fun encodePathSegment(segment: String): String {
        val utf8 = segment.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(utf8.size * 2)
        for (b in utf8) {
            val code = b.toInt() and 0xFF
            if (isUnreservedOrSafePathChar(code)) {
                sb.append(code.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_CHARS[code ushr 4])
                sb.append(HEX_CHARS[code and 0x0F])
            }
        }
        return sb.toString()
    }

    private fun isUnreservedOrSafePathChar(code: Int): Boolean =
        (code in 'A'.code..'Z'.code) ||
            (code in 'a'.code..'z'.code) ||
            (code in '0'.code..'9'.code) ||
            code == '-'.code ||
            code == '_'.code ||
            code == '.'.code ||
            code == '~'.code ||
            code == '('.code ||
            code == ')'.code

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private fun sanitizeField(value: String): String =
        value.replace('\t', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()

    private fun sourcePreferenceRank(source: String): Int {
        val lower = source.lowercase(Locale.ROOT)
        return when {
            lower.contains("oratory1990") -> 2
            lower.contains("crinacle") -> 1
            else -> 0
        }
    }

    private fun isWordPrefixMatch(text: String, token: String): Boolean {
        var idx = text.indexOf(token)
        while (idx >= 0) {
            if (idx == 0 || !text[idx - 1].isLetterOrDigit()) return true
            idx = text.indexOf(token, startIndex = idx + 1)
        }
        return false
    }

    private fun fnv1a64Hex(value: String): String {
        var hash = -3750763034362895579L // 0xcbf29ce484222325
        val prime = 1099511628211L       // 0x100000001b3
        for (b in value.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (b.toLong() and 0xFFL)
            hash *= prime
        }
        return java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0')
    }

    internal fun validateDownloadUrl(urlString: String): URL {
        val url = URL(urlString.trim())
        if (!url.protocol.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("Only HTTPS AutoEQ URLs are allowed")
        }
        if (!url.host.equals(ALLOWED_HOST, ignoreCase = true)) {
            throw IllegalArgumentException("Disallowed AutoEQ host: ${url.host}")
        }
        if (url.userInfo != null) {
            throw IllegalArgumentException("URL userInfo is not allowed")
        }
        if (url.port != -1 && url.port != 443) {
            throw IllegalArgumentException("Disallowed AutoEQ port: ${url.port}")
        }
        return url
    }

    private fun downloadUtf8Text(
        urlString: String,
        timeoutMs: Int,
        maxBytes: Int,
    ): String {
        val url = validateDownloadUrl(urlString)
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/plain, text/markdown, */*")
        }
        return try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException("HTTP $status fetching $urlString")
            }
            connection.inputStream.use { stream ->
                readLimitedUtf8(stream, maxBytes)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimitedUtf8(stream: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("Response exceeded safe limit of $maxBytes bytes")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'A', 'B', 'C', 'D', 'E', 'F',
    )
}
