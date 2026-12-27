package com.lowkey.music

import com.lowkey.music.adblock.LowkeyShieldEngine
import com.lowkey.music.adblock.ShieldConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowkeyShieldEngineTest {

    @Test
    fun shieldScriptIncludesDocumentStartTrapsAndZeroFrameAdMask() {
        val js = LowkeyShieldEngine.buildShieldInjectionScript(ShieldConfig())
        assertTrue(js.contains("ytInitialPlayerResponse"))
        assertTrue(js.contains("ytcfg"))
        assertTrue(js.contains("embedded_player_response"))
        assertTrue(js.contains("/youtubei/v1/player"))
        assertTrue(js.contains("XMLHttpRequest"))
        assertTrue(js.contains("window.fetch"))
        assertTrue(js.contains("lowkey-shield-ad-mask"))
        assertTrue(js.contains("ad-showing video.html5-main-video"))
        assertTrue(js.contains("__lowkeyAdActive"))
        assertFalse(js.contains("Date.now() + 180"))
        assertTrue(js.contains("attributeFilter: ['class']"))
        assertTrue(js.contains("setInterval(neutraliseAds, 80)"))
    }

    @Test
    fun bridgeScriptSuppressesProgressDuringAdAndSmoothsTransitions() {
        val bridgeJs = LowkeyShieldEngine.buildChromeFreePlayerBridgeScript(
            initialVolume = 0.85f,
            startPaused = false,
            audioOnlyMode = false
        )
        assertTrue(bridgeJs.contains("isAdSuppressing"))
        assertTrue(bridgeJs.contains("effectivePlaying"))
        assertTrue(bridgeJs.contains("__lowkeyLastPlayingAt"))
        assertTrue(bridgeJs.contains("isBufferingOrPlaying"))
        assertTrue(bridgeJs.contains("__lowkeyWasAudioOnly"))

        val maskJs = LowkeyShieldEngine.buildEmbedChromeMaskScript()
        assertTrue(maskJs.contains("lowkey-chrome-hide"))
        assertTrue(maskJs.contains(".html5-video-player > :not(.html5-video-container)"))
    }

    @Test
    fun blocksAdStreamsAndAllowsRegularVideoPlayback() {
        val cfg = ShieldConfig()
        assertTrue(
            LowkeyShieldEngine.shouldBlockRequest(
                "https://www.youtube.com/youtubei/v1/player/ad_break?key=123",
                cfg
            ).blocked
        )
        assertTrue(
            LowkeyShieldEngine.shouldBlockRequest(
                "https://rr1---sn.googlevideo.com/videoplayback?expire=1&oad=1&ad_flags=1",
                cfg
            ).blocked
        )
        assertFalse(
            LowkeyShieldEngine.shouldBlockRequest(
                "https://rr1---sn.googlevideo.com/videoplayback?expire=1&itag=251&mime=audio/webm",
                cfg
            ).blocked
        )
    }
}
