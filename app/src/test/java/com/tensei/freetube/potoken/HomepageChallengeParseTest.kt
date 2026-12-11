package com.tensei.freetube.potoken

import org.junit.Assert.*
import org.junit.Test

class HomepageChallengeParseTest {

    @Test fun extractsYtcfgWithEventId() {
        val html = """
            <script>ytcfg.set('SOME_FLAG', true);</script>
            <script>ytcfg.set({"EVENT_ID":"abc123","VISITOR_DATA":"xyz",
              "INNERTUBE_CONTEXT":{"client":{"clientName":"WEB","hl":"en"}}});</script>
        """.trimIndent()
        val ytcfg = extractYtcfg(html)
        assertNotNull(ytcfg)
        assertEquals("abc123", ytcfg!!.optString("EVENT_ID"))
        assertEquals("xyz", ytcfg.optString("VISITOR_DATA"))
    }

    @Test fun ytcfgWithoutEventIdIsRejected() {
        val html = """<script>ytcfg.set({"VISITOR_DATA":"xyz"});</script>"""
        assertNull(extractYtcfg(html))
        assertNull(extractYtcfg("<html>no config here</html>"))
    }

    @Test fun extractsHomepageBgChallengeFromLooseJs() {
        // Unquoted keys, single quotes, a \x escape, braces inside a string
        // and trailing commas: the shape window.ytAtN actually ships.
        val html = """
            <script>window.ytAtN({R:{bgChallenge:{
              program:'prog\x7dram{',
              globalName:'trayride',
              interpreterUrl:{privateDoNotAccessOrElseTrustedResourceUrlWrappedValue:'//www.google.com/js/th/abc.js',},
            },},});</script>
        """.trimIndent()
        val challenge = extractHomepageBgChallenge(html)
        assertNotNull(challenge)
        assertEquals("prog}ram{", challenge!!.optString("program"))
        assertEquals("trayride", challenge.optString("globalName"))
        assertEquals("//www.google.com/js/th/abc.js", bgChallengeInterpreterUrl(challenge))
    }

    @Test fun extractsBgChallengeWhenRIsAJsonString() {
        val html = """<script>window.ytAtN({R:'{"bgChallenge":{"program":"p","globalName":"g","interpreterUrl":{"privateDoNotAccessOrElseTrustedResourceUrlWrappedValue":"//www.google.com/js/th/x.js"}}}'});</script>"""
        val challenge = extractHomepageBgChallenge(html)
        assertNotNull(challenge)
        assertEquals("g", challenge!!.optString("globalName"))
    }

    @Test fun incompleteBgChallengeIsRejected() {
        val html = """<script>window.ytAtN({R:{bgChallenge:{program:'p'}}});</script>"""
        assertNull(extractHomepageBgChallenge(html))
        assertNull(extractHomepageBgChallenge("<html>nothing</html>"))
    }

    @Test fun parsesTvConfigChallenge() {
        val body = """)]}'
            {"challengeRequestKey":"tv-key-1","challengeParams":{"R":"{\"bgChallenge\":{\"program\":\"p\",\"globalName\":\"g\",\"interpreterUrl\":{\"privateDoNotAccessOrElseTrustedResourceUrlWrappedValue\":\"//www.google.com/js/th/tv.js\"}}}"}}
        """.trimIndent()
        val parsed = parseTvConfigChallenge(body)
        assertNotNull(parsed)
        assertEquals("tv-key-1", parsed!!.second)
        assertEquals("//www.google.com/js/th/tv.js", bgChallengeInterpreterUrl(parsed.first))
    }

    @Test fun tvConfigWithoutRequestKeyIsRejected() {
        assertNull(parseTvConfigChallenge("""{"challengeParams":{"R":"{}"}}"""))
        assertNull(parseTvConfigChallenge("not json"))
    }
}
