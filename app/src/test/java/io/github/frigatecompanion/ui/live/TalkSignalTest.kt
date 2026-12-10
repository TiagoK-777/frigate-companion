package io.github.frigatecompanion.ui.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TalkSignalTest {
    @Test
    fun parsesGo2rtcMessages() {
        assertEquals(TalkSignal.Answer("v=0\r\n"), parseTalkSignal("""{"type":"webrtc/answer","value":"v=0\r\n"}"""))
        assertEquals(
            TalkSignal.Candidate("candidate:1 1 udp 2130706431 192.168.1.153 8555 typ host"),
            parseTalkSignal("""{"type":"webrtc/candidate","value":"candidate:1 1 udp 2130706431 192.168.1.153 8555 typ host"}"""),
        )
        assertEquals(TalkSignal.Error("no backchannel"), parseTalkSignal("""{"type":"error","value":"no backchannel"}"""))
    }

    @Test
    fun ignoresOtherMessages() {
        assertNull(parseTalkSignal("""{"type":"mse","value":"avc1"}"""))
        assertNull(parseTalkSignal("not json"))
        assertNull(parseTalkSignal("[]"))
    }
}
