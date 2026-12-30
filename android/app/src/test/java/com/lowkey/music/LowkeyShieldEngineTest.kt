package com.lowkey.music

import com.lowkey.music.adblock.LowkeyShieldEngine
import com.lowkey.music.adblock.ShieldConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowkeyShieldEngineTest {

    @Test
    fun shieldScriptUsesEventDrivenHooksAndSmoothVolumeRamps() {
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
        assertTrue(js.contains("__lowkeyRampVolume"))
        assertTrue(js.contains("__lowkeyAdEventsBound"))
        assertFalse(js.contains("Date.now() + 180"))
        assertFalse(js.contains("setInterval(neutraliseAds, 80)"))
        assertTrue(js.contains("attributeFilter: ['class']"))
    }

    @Test
    fun bridgeScriptIncludesPrewarmingDuckingSponsorSkipAndSoftRamp() {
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
        assertTrue(bridgeJs.contains("__lowkeySetPrewarming"))
        assertTrue(bridgeJs.contains("__lowkeyPreCueShadow"))
        assertTrue(bridgeJs.contains("__lowkeyPreCueing"))
        assertTrue(bridgeJs.contains("__lowkeySetDuckFactor"))
        assertTrue(bridgeJs.contains("__lowkeySetSkipSegments"))
        assertTrue(bridgeJs.contains("__lowkeyRamping"))
        assertTrue(bridgeJs.contains("__lowkeyFadeInDone"))
        assertTrue(bridgeJs.contains("__lowkeyUpgradeHd"))
        assertTrue(bridgeJs.contains("setPlaybackQualityRange"))

        val av1OnlyJs = LowkeyShieldEngine.buildCodecPreferenceScript(
            preferH264 = false,
            disableAv1Only = true
        )
        assertTrue(av1OnlyJs.contains("av01"))
        assertTrue(av1OnlyJs.contains("__lowkeyDisableAv1Only"))
        assertFalse(av1OnlyJs.contains("vp09"))

        val reenableCodecsJs = LowkeyShieldEngine.buildCodecPreferenceScript(
            preferH264 = false,
            disableAv1Only = false
        )
        assertTrue(reenableCodecsJs.contains("__lowkeyDisableAv1Only = false"))

        val maskJs = LowkeyShieldEngine.buildEmbedChromeMaskScript()
        assertTrue(maskJs.contains("lowkey-chrome-hide"))
        assertTrue(maskJs.contains("object-fit: cover"))
        assertTrue(maskJs.contains(".html5-video-player > :not(.html5-video-container)"))
        assertTrue(maskJs.contains("#player-controls"))
        assertTrue(maskJs.contains("#player-control-overlay"))
    }

    @Test
    fun blocksAdStreamsAndAdQoeBeaconsButAllowsRegularPlayback() {
        val cfg = ShieldConfig()
        assertTrue(
            LowkeyShieldEngine.shouldBlockRequest(
                "https://www.youtube.com/youtubei/v1/player/ad_break?key=123",
                cfg
            ).blocked
        )
        assertTrue(
            LowkeyShieldEngine.shouldBlockRequest(
                "https://www.youtube.com/api/stats/qoe?adformat=2_2_1&cpn=abc",
                cfg
            ).blocked
        )
        assertFalse(
            LowkeyShieldEngine.shouldBlockRequest(
                "https://www.youtube.com/api/stats/qoe?event=streamingstats&cpn=abc",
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

    @Test
    fun safeEmbedAndBrowserUrlsRejectSubstringBypassAndCredentials() {
        assertTrue(LowkeyShieldEngine.isSafeEmbedUrl("https://www.youtube-nocookie.com/embed/BddP6PYo2gs?autoplay=1"))
        assertTrue(LowkeyShieldEngine.isSafeEmbedUrl("https://www.youtube.com/embed/BddP6PYo2gs"))
        assertFalse(LowkeyShieldEngine.isSafeEmbedUrl("https://evil.example/?next=https://youtube.com/embed/BddP6PYo2gs"))
        assertFalse(LowkeyShieldEngine.isSafeEmbedUrl("http://www.youtube.com/embed/BddP6PYo2gs"))
        assertFalse(LowkeyShieldEngine.isSafeEmbedUrl("https://user:pass@www.youtube.com/embed/BddP6PYo2gs"))
        assertFalse(LowkeyShieldEngine.isSafeEmbedUrl("https://www.youtube.com/watch?v=BddP6PYo2gs"))

        assertTrue(LowkeyShieldEngine.isSafeBrowserUrl("https://m.youtube.com/watch?v=BddP6PYo2gs"))
        assertFalse(LowkeyShieldEngine.isSafeBrowserUrl("https://user:pass@m.youtube.com/watch?v=BddP6PYo2gs"))
        assertFalse(LowkeyShieldEngine.isSafeBrowserUrl("https://evil.example/watch?v=youtube.com"))
    }
}
