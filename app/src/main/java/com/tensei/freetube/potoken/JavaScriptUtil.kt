package com.tensei.freetube.potoken

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject





fun parseChallengeData(rawChallengeData: String): String {
    val scrambled = JSONArray(rawChallengeData)

    val challengeData = if (scrambled.length() > 1 && scrambled.optString(1).isNotEmpty()) {
        val descrambled = descramble(scrambled.getString(1))
        JSONArray(descrambled)
    } else {
        scrambled.getJSONArray(0)
    }

    val messageId = challengeData.getString(0)
    val interpreterHash = challengeData.getString(3)
    val program = challengeData.getString(4)
    val globalName = challengeData.getString(5)
    val clientExperimentsStateBlob = challengeData.getString(7)

    var privateDoNotAccessOrElseSafeScriptWrappedValue: Any? = JSONObject.NULL
    var privateDoNotAccessOrElseTrustedResourceUrlWrappedValue: Any? = JSONObject.NULL

    if (!challengeData.isNull(1)) {
        val arr = challengeData.optJSONArray(1)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                if (arr.get(i) is String) {
                    privateDoNotAccessOrElseSafeScriptWrappedValue = arr.getString(i)
                    break
                }
            }
        }
    }
    if (!challengeData.isNull(2)) {
        val arr = challengeData.optJSONArray(2)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                if (arr.get(i) is String) {
                    privateDoNotAccessOrElseTrustedResourceUrlWrappedValue = arr.getString(i)
                    break
                }
            }
        }
    }

    val interp = JSONObject()
    interp.put("privateDoNotAccessOrElseSafeScriptWrappedValue", privateDoNotAccessOrElseSafeScriptWrappedValue)
    interp.put("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue", privateDoNotAccessOrElseTrustedResourceUrlWrappedValue)

    val result = JSONObject()
    result.put("messageId", messageId)
    result.put("interpreterJavascript", interp)
    result.put("interpreterHash", interpreterHash)
    result.put("program", program)
    result.put("globalName", globalName)
    result.put("clientExperimentsStateBlob", clientExperimentsStateBlob)

    return result.toString()
}






fun parseIntegrityTokenData(rawIntegrityTokenData: String): Pair<String, Long> {
    val integrityTokenData = JSONArray(rawIntegrityTokenData)
    return base64ToU8(integrityTokenData.getString(0)) to integrityTokenData.getLong(1)
}





fun stringToU8(identifier: String): String {
    return newUint8Array(identifier.toByteArray(Charsets.UTF_8))
}






fun u8ToBase64(poToken: String): String {
    val bytes = poToken.split(",")
        .filter { it.isNotBlank() }
        .map { it.trim().toInt().toByte() }
        .toByteArray()
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}


private fun descramble(scrambledChallenge: String): String {
    val bytes = base64ToByteArray(scrambledChallenge)
    val descrambled = ByteArray(bytes.size) { (bytes[it] + 97).toByte() }
    return String(descrambled, Charsets.UTF_8)
}





private fun base64ToU8(base64: String): String {
    return newUint8Array(base64ToByteArray(base64))
}

private fun newUint8Array(contents: ByteArray): String {
    return "new Uint8Array([" + contents.joinToString(separator = ",") { (it.toInt() and 0xFF).toString() } + "])"
}


private fun base64ToByteArray(base64: String): ByteArray {
    val base64Mod = base64.replace('-', '+').replace('_', '/').replace('.', '=')
    return Base64.decode(base64Mod, Base64.DEFAULT)
}


// ---- Homepage / TV BotGuard challenge extraction (2026 minting flow) ----
//
// Tokens minted from a bare jnn/v1/Create challenge are no longer accepted on
// gated googlevideo URLs: the challenge must come from a real page so BotGuard
// sees yt.config_.EVENT_ID. The homepage embeds both halves of the pair —
// ytcfg.set({...}) with EVENT_ID, and window.ytAtN({...}).R.bgChallenge — and
// they must be taken from the same page load. The TV config endpoint carries
// an equivalent challenge that does not need EVENT_ID yet.

/** The ytcfg object carrying EVENT_ID from a youtube.com page, if present. */
fun extractYtcfg(html: String): JSONObject? {
    var from = 0
    while (true) {
        val marker = html.indexOf("ytcfg.set(", from)
        if (marker < 0) return null
        val start = html.indexOf('{', marker)
        if (start < 0) return null
        val end = balancedObjectEnd(html, start)
        if (end > start) {
            val parsed = runCatching { JSONObject(html.substring(start, end)) }.getOrNull()
            if (parsed != null && parsed.optString("EVENT_ID").isNotBlank()) return parsed
        }
        from = marker + 1
    }
}

/** The bgChallenge embedded in a youtube.com homepage, if present. */
fun extractHomepageBgChallenge(html: String): JSONObject? {
    var from = 0
    while (true) {
        val marker = html.indexOf("ytAtN(", from)
        if (marker < 0) return null
        val start = html.indexOf('{', marker)
        if (start < 0) return null
        val end = balancedObjectEnd(html, start)
        if (end > start) {
            val parsed = runCatching { LooseJsonParser(html.substring(start, end)).parse() }.getOrNull()
            val challenge = (parsed as? JSONObject)?.let { bgChallengeFrom(it.opt("R")) }
            if (challenge != null) return challenge
        }
        from = marker + 1
    }
}

/** bgChallenge and its GenerateIT request key from a tv_config response body. */
fun parseTvConfigChallenge(body: String): Pair<JSONObject, String>? {
    val json = body.trim().removePrefix(")]}'").trim()
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    val requestKey = root.optString("challengeRequestKey").takeIf { it.isNotBlank() } ?: return null
    val params = root.optJSONObject("challengeParams") ?: return null
    val challenge = bgChallengeFrom(params.opt("R")) ?: return null
    return challenge to requestKey
}

private fun bgChallengeFrom(r: Any?): JSONObject? {
    val holder = when (r) {
        is JSONObject -> r
        is String -> runCatching { JSONObject(r) }.getOrNull()
            ?: runCatching { LooseJsonParser(r).parse() as? JSONObject }.getOrNull()
        else -> null
    } ?: return null
    val challenge = holder.optJSONObject("bgChallenge") ?: return null
    return challenge.takeIf { isUsableBgChallenge(it) }
}

fun isUsableBgChallenge(challenge: JSONObject): Boolean =
    challenge.optString("program").isNotBlank() &&
        challenge.optString("globalName").isNotBlank() &&
        bgChallengeInterpreterUrl(challenge) != null

/** The interpreter script URL wrapped inside a bgChallenge, if present. */
fun bgChallengeInterpreterUrl(challenge: JSONObject): String? =
    challenge.optJSONObject("interpreterUrl")
        ?.optString("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue")
        ?.takeIf { it.isNotBlank() }

/** Index just past the '}' matching the '{' at [start], ignoring braces inside strings; -1 if unbalanced. */
private fun balancedObjectEnd(text: String, start: Int): Int {
    var depth = 0
    var quote: Char? = null
    var i = start
    while (i < text.length) {
        val c = text[i]
        when {
            quote != null -> {
                if (c == '\\') i++
                else if (c == quote) quote = null
            }
            c == '"' || c == '\'' -> quote = c
            c == '{' -> depth++
            c == '}' -> {
                depth--
                if (depth == 0) return i + 1
            }
        }
        i++
    }
    return -1
}

/**
 * Minimal parser for the JS object literal inside window.ytAtN({...}):
 * unquoted keys, single-quoted strings, \xNN escapes and trailing commas
 * all occur there, so strict JSON parsing is not enough. Produces
 * JSONObject / JSONArray / String / Double / Boolean / JSONObject.NULL.
 */
private class LooseJsonParser(private val text: String) {
    private var pos = 0

    fun parse(): Any? {
        val value = value()
        skipWhitespace()
        check(pos == text.length) { "Trailing characters at $pos" }
        return value
    }

    private fun value(): Any? {
        skipWhitespace()
        if (pos >= text.length) error("Unexpected end of input")
        return when (text[pos]) {
            '{' -> obj()
            '[' -> array()
            '"', '\'' -> string()
            else -> literal()
        }
    }

    private fun obj(): JSONObject {
        expect('{')
        val result = JSONObject()
        skipWhitespace()
        if (consume('}')) return result
        while (true) {
            skipWhitespace()
            val key = if (pos < text.length && (text[pos] == '"' || text[pos] == '\'')) {
                string()
            } else {
                identifier()
            }
            expect(':')
            result.put(key, value() ?: JSONObject.NULL)
            skipWhitespace()
            if (consume('}')) return result
            expect(',')
            skipWhitespace()
            if (consume('}')) return result // trailing comma
        }
    }

    private fun array(): JSONArray {
        expect('[')
        val result = JSONArray()
        skipWhitespace()
        if (consume(']')) return result
        while (true) {
            result.put(value() ?: JSONObject.NULL)
            skipWhitespace()
            if (consume(']')) return result
            expect(',')
            skipWhitespace()
            if (consume(']')) return result // trailing comma
        }
    }

    private fun string(): String {
        val quote = text[pos++]
        val sb = StringBuilder()
        while (pos < text.length) {
            val c = text[pos++]
            when {
                c == quote -> return sb.toString()
                c == '\\' -> {
                    if (pos >= text.length) break
                    when (val e = text[pos++]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'x' -> {
                            sb.append(text.substring(pos, pos + 2).toInt(16).toChar())
                            pos += 2
                        }
                        'u' -> {
                            sb.append(text.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(e)
                    }
                }
                else -> sb.append(c)
            }
        }
        error("Unterminated string")
    }

    private fun identifier(): String {
        val start = pos
        while (pos < text.length &&
            (text[pos].isLetterOrDigit() || text[pos] == '_' || text[pos] == '$')
        ) {
            pos++
        }
        check(pos > start) { "Expected key at $pos" }
        return text.substring(start, pos)
    }

    private fun literal(): Any? {
        val start = pos
        while (pos < text.length && text[pos] !in ",}] \t\n\r") pos++
        val token = text.substring(start, pos)
        return when (token) {
            "true" -> true
            "false" -> false
            "null", "undefined" -> null
            else -> token.toDoubleOrNull() ?: error("Unknown literal: $token")
        }
    }

    private fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    private fun consume(c: Char): Boolean {
        if (pos < text.length && text[pos] == c) {
            pos++
            return true
        }
        return false
    }

    private fun expect(c: Char) {
        skipWhitespace()
        check(pos < text.length && text[pos] == c) { "Expected '$c' at $pos" }
        pos++
    }
}
