package com.example.ssh

import com.example.model.PlayerParseResult
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses common Minecraft player list script outputs (vanilla /list, Paper/Spigot,
 * JSON, CSV, or newline-delimited player lists) while stripping ANSI & Minecraft color codes.
 */
object PlayerOutputParser {

    private val ANSI_CSI_REGEX = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")
    private val ANSI_OSC_REGEX = Regex("\u001B\\][^\u0007\u001B]*(?:\u0007|\u001B\\\\)")
    private val ANSI_ESC_REGEX = Regex("\u001B[@-Z\\\\-_]")
    private val CONTROL_CHARS_REGEX = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val MC_COLOR_REGEX = Regex("§[0-9A-FK-ORa-fk-or]")
    private val MC_LIST_REGEX = Regex(
        """there\s+are\s+(\d+)\s+(?:of\s+a\s+max(?:\s+of)?\s+|/\s*)(\d+)\s+players?\s+online:?\s*(.*)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val TIMESTAMPED_PLAYERS_ONLINE_REGEX = Regex(
        """(?:^|\s)(?:\[\d{1,2}:\d{2}(?::\d{2})?[^\]]*\]\s*)?(\d+)\s+player(?:\(s\)|s)?\s+online\s*:?\s*(.*)$""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val NO_PLAYERS_ONLINE_REGEX = Regex(
        """(?:^|\s)(?:\[\d{1,2}:\d{2}(?::\d{2})?[^\]]*\]\s*)?(?:no\s+players?(?:\s+are)?\s+online|nobody(?:\s+is)?\s+online)\s*[:.!]?\s*$""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val SERVER_NOT_RUNNING_REGEX = Regex(
        """(?:\bserver\s+is\s+(?:not\s+running|offline|stopped|down)\b|\bnot\s+running\b|\bserver\s+(?:offline|stopped|down)\b|\bno\s+screen\s+session\b|\btmux\s+session\s+not\s+found\b|\bservice\s+is\s+inactive\b|\bcannot\s+connect\s+to\s+rcon\b)""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val COUNT_HEADER_REGEX = Regex(
        """(?:online|players?)\s*\((\d+)(?:\s*/\s*(\d+))?\)\s*:?\s*(.*)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val LABEL_PREFIX_REGEX = Regex(
        """^(?:online\s+players?|players?\s+online|online|players?)\s*:\s*(.*)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val EMPTY_PHRASES = setOf(
        "none",
        "no players",
        "no players online",
        "0 players",
        "0 players online",
        "nobody online",
        "empty",
    )

    fun parse(rawOutput: String): PlayerParseResult {
        val cleaned = stripFormatting(rawOutput).trim()
        if (cleaned.isEmpty()) {
            return PlayerParseResult(
                players = emptyList(),
                onlineCount = 0,
                maxPlayers = null,
                summary = "0 players online",
            )
        }

        // 1. Try JSON array or object
        tryParseJson(cleaned)?.let { return it }

        // 2. Detect explicit server-not-running / offline messages before player matching
        tryParseServerNotRunning(cleaned)?.let { return it }

        // 3. Try standard Minecraft /list format (must run before generic 'x player(s) online' check)
        MC_LIST_REGEX.find(cleaned)?.let { match ->
            val count = match.groupValues[1].toIntOrNull() ?: 0
            val max = match.groupValues[2].toIntOrNull()
            val remainder = match.groupValues[3].trim()
            val players = if (count == 0) emptyList() else splitPlayerTokens(remainder)
            val summary = if (max != null) {
                "$count / $max players online"
            } else {
                formatCountSummary(count)
            }
            return PlayerParseResult(
                players = players,
                onlineCount = count,
                maxPlayers = max,
                summary = summary,
                matchedKnownFormat = true,
            )
        }

        // 4. Try '[hh:mm:ss] x player(s) online: playerName1, playerName2' format
        tryParseTimestampedPlayersLine(cleaned)?.let { return it }

        // 5. Try Paper/Spigot header format e.g. "Online (3/20): Steve, Alex"
        COUNT_HEADER_REGEX.find(cleaned)?.let { match ->
            val count = match.groupValues[1].toIntOrNull() ?: 0
            val max = match.groupValues[2].toIntOrNull()
            val remainder = match.groupValues[3].trim()
            val players = if (count == 0) emptyList() else splitPlayerTokens(remainder)
            val summary = if (max != null) {
                "$count / $max players online"
            } else {
                formatCountSummary(count)
            }
            return PlayerParseResult(
                players = players,
                onlineCount = count,
                maxPlayers = max,
                summary = summary,
                matchedKnownFormat = true,
            )
        }

        // 6. Try simple empty phrases
        if (cleaned.lowercase() in EMPTY_PHRASES) {
            return PlayerParseResult(
                players = emptyList(),
                onlineCount = 0,
                maxPlayers = null,
                summary = "0 players online",
                matchedKnownFormat = true,
            )
        }

        // 7. Try label prefix e.g. "Players: Steve, Alex"
        val labelMatch = LABEL_PREFIX_REGEX.matchEntire(cleaned)
        val normalizedBody = labelMatch?.groupValues?.get(1)?.trim() ?: cleaned

        if (normalizedBody.isEmpty() || normalizedBody.lowercase() in EMPTY_PHRASES) {
            return PlayerParseResult(
                players = emptyList(),
                onlineCount = 0,
                maxPlayers = null,
                summary = "0 players online",
                matchedKnownFormat = labelMatch != null,
            )
        }

        // 8. Fallback: comma or newline delimited list (skipping status sentences)
        val players = splitPlayerTokens(normalizedBody, strictUsernameFilter = labelMatch == null)
        return PlayerParseResult(
            players = players,
            onlineCount = players.size,
            maxPlayers = null,
            summary = formatCountSummary(players.size),
            matchedKnownFormat = labelMatch != null,
        )
    }

    private fun tryParseServerNotRunning(cleaned: String): PlayerParseResult? {
        val matchingLine = cleaned.lines()
            .map { it.trim() }
            .lastOrNull { line -> line.isNotEmpty() && SERVER_NOT_RUNNING_REGEX.containsMatchIn(line) }
            ?: return null

        return PlayerParseResult(
            players = emptyList(),
            onlineCount = 0,
            maxPlayers = null,
            summary = matchingLine,
            isServerRunning = false,
        )
    }

    private fun tryParseTimestampedPlayersLine(cleaned: String): PlayerParseResult? {
        val lines = cleaned.lines()
        var matchedIndex = -1
        var matchedResult: MatchResult? = null
        var matchedNoPlayers = false

        lines.forEachIndexed { index, line ->
            val trimmed = line.trim()
            if (NO_PLAYERS_ONLINE_REGEX.containsMatchIn(trimmed)) {
                matchedIndex = index
                matchedResult = null
                matchedNoPlayers = true
            } else {
                val match = TIMESTAMPED_PLAYERS_ONLINE_REGEX.find(trimmed)
                if (match != null) {
                    matchedIndex = index
                    matchedResult = match
                    matchedNoPlayers = false
                }
            }
        }

        if (matchedNoPlayers) {
            return PlayerParseResult(
                players = emptyList(),
                onlineCount = 0,
                maxPlayers = null,
                summary = "0 players online",
                matchedKnownFormat = true,
            )
        }

        val match = matchedResult ?: return null
        val count = match.groupValues[1].toIntOrNull() ?: 0
        if (count == 0) {
            return PlayerParseResult(
                players = emptyList(),
                onlineCount = 0,
                maxPlayers = null,
                summary = "0 players online",
                matchedKnownFormat = true,
            )
        }

        val inlineNames = match.groupValues[2].trim()
        val players = if (inlineNames.isNotEmpty()) {
            splitPlayerTokens(inlineNames)
        } else {
            val followingLines = lines
                .drop(matchedIndex + 1)
                .takeWhile { next ->
                    val t = next.trim()
                    t.isNotEmpty() && !t.startsWith("[")
                }
                .joinToString("\n")
            splitPlayerTokens(followingLines)
        }

        return PlayerParseResult(
            players = players,
            onlineCount = count,
            maxPlayers = null,
            summary = formatCountSummary(count),
            matchedKnownFormat = true,
        )
    }

    fun stripFormatting(input: String): String {
        return input
            .replace(ANSI_OSC_REGEX, "")
            .replace(ANSI_CSI_REGEX, "")
            .replace(ANSI_ESC_REGEX, "")
            .replace(MC_COLOR_REGEX, "")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(CONTROL_CHARS_REGEX, "")
    }

    private fun tryParseJson(text: String): PlayerParseResult? {
        if (!text.startsWith("[") && !text.startsWith("{")) return null
        return runCatching {
            if (text.startsWith("[")) {
                val array = JSONArray(text)
                val players = extractJsonPlayers(array)
                PlayerParseResult(
                    players = players,
                    onlineCount = players.size,
                    maxPlayers = null,
                    summary = formatCountSummary(players.size),
                    matchedKnownFormat = true,
                )
            } else {
                val obj = JSONObject(text)
                val playersArray = obj.optJSONArray("players")
                    ?: obj.optJSONArray("online_players")
                    ?: obj.optJSONArray("list")
                val players = if (playersArray != null) extractJsonPlayers(playersArray) else emptyList()
                val count = if (obj.has("online")) obj.optInt("online", players.size) else players.size
                val max = when {
                    obj.has("max") -> obj.optInt("max").takeIf { it > 0 }
                    obj.has("max_players") -> obj.optInt("max_players").takeIf { it > 0 }
                    else -> null
                }
                val resolvedCount = maxOf(count, players.size)
                val summary = if (max != null) {
                    "$resolvedCount / $max players online"
                } else {
                    formatCountSummary(resolvedCount)
                }
                PlayerParseResult(
                    players = players,
                    onlineCount = resolvedCount,
                    maxPlayers = max,
                    summary = summary,
                    matchedKnownFormat = true,
                )
            }
        }.getOrNull()
    }

    private fun extractJsonPlayers(array: JSONArray): List<String> {
        val result = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            val item = array.opt(i)
            val name = when (item) {
                is String -> item.trim()
                is JSONObject -> (item.optString("name").ifBlank { item.optString("username") }).trim()
                else -> ""
            }
            if (name.isNotBlank()) result.add(name)
        }
        return result.toList()
    }

    private fun splitPlayerTokens(
        text: String,
        strictUsernameFilter: Boolean = false,
    ): List<String> {
        if (text.isBlank()) return emptyList()
        val result = LinkedHashSet<String>()
        text.split('\n', ',')
            .map { raw ->
                raw.trim()
                    .removePrefix("-")
                    .removePrefix("*")
                    .removePrefix("•")
                    .trim()
            }
            .filter { token ->
                token.isNotBlank() &&
                    token.lowercase() !in EMPTY_PHRASES &&
                    !token.all { it == '-' || it == '=' } &&
                    (!strictUsernameFilter || looksLikePlayerName(token))
            }
            .forEach { result.add(it) }
        return result.toList()
    }

    private fun looksLikePlayerName(token: String): Boolean {
        if (token.endsWith(".") || token.endsWith("!") || token.endsWith(":")) return false
        val words = token.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size > 2) return false
        return token.length <= 32
    }

    private fun formatCountSummary(count: Int): String = when (count) {
        0 -> "0 players online"
        1 -> "1 player online"
        else -> "$count players online"
    }
}
