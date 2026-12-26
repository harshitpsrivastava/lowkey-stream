package com.lowkey.music.adblock

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

data class ShieldConfig(
    val shieldsEnabled: Boolean = true,
    val blockTrackersAndAds: Boolean = true,
    val youtubeScriptletsEnabled: Boolean = true,
    val cosmeticFilteringEnabled: Boolean = true,
    val blockThirdPartyCookies: Boolean = true
) {
    val activeLayerCount: Int
        get() = if (!shieldsEnabled) 0 else listOf(
            blockTrackersAndAds,
            youtubeScriptletsEnabled,
            cosmeticFilteringEnabled,
            blockThirdPartyCookies
        ).count { it }
}

data class BlockVerdict(
    val blocked: Boolean,
    val jsonStub: Boolean = false,
    val matchedRule: String? = null
)

/**
 * In-app Brave Shields + uBlock Origin-style content blocker and YouTube scriptlet engine
 * for Lowkey's native Android WebView player.
 */
object LowkeyShieldEngine {

    private val AD_TRACKER_DOMAINS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "static.doubleclick.net",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "fundingchoicesmessages.google.com",
        "connect.facebook.net",
        "analytics.tiktok.com",
        "bat.bing.com",
        "clarity.ms",
        "hotjar.com",
        "segment.io",
        "ads-twitter.com",
        "ads.youtube.com",
        "innovid.com",
        "moatads.com",
        "scorecardresearch.com",
        "quantserve.com",
        "adnxs.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "taboola.com",
        "outbrain.com",
        "s0.2mdn.net"
    )

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com"
    )

    private val YOUTUBE_AD_PATH_PREFIXES = listOf(
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "/get_midroll_info",
        "/pcs/activeview",
        "/error_204",
        "/youtubei/v1/log_event"
    )

    const val EMBED_ORIGIN = "https://harshitpsrivastava.github.io"
    const val EMBED_REFERER = "https://harshitpsrivastava.github.io/"

    private const val VISIBILITY_KEEP_ALIVE_JS = """
        if (!window.__lowkeyVisibilityUnlocked) {
          window.__lowkeyVisibilityUnlocked = true;
          try {
            Object.defineProperty(Document.prototype, 'hidden', { get: function() { return false; }, configurable: true });
            Object.defineProperty(Document.prototype, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
            Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
            Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
          } catch (e) {}
          var blockHiddenEvent = function(ev) {
            ev.stopImmediatePropagation();
          };
          document.addEventListener('visibilitychange', blockHiddenEvent, true);
          document.addEventListener('webkitvisibilitychange', blockHiddenEvent, true);
          window.addEventListener('pagehide', blockHiddenEvent, true);
        }
    """

    fun buildBrowserUrl(videoId: String): String =
        "https://m.youtube.com/watch?v=${Uri.encode(videoId)}"

    fun isSafeBrowserUrl(urlString: String?): Boolean {
        if (urlString.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(urlString) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be" ||
            host == "youtube-nocookie.com" ||
            host.endsWith(".youtube-nocookie.com") ||
            host == "accounts.google.com" ||
            host == "consent.google.com"
    }

    fun buildBrowserBridgeScript(): String = """
        (function() {
          try {
            ${VISIBILITY_KEEP_ALIVE_JS.trimIndent()}
            window.__lowkeyBrowserControl = function(cmd) {
              try {
                var v = document.querySelector('video.html5-main-video') || document.querySelector('video');
                if (!v) return;
                if (cmd === 'play') {
                  var p = v.play();
                  if (p && p.catch) p.catch(function(){});
                } else if (cmd === 'pause') {
                  v.pause();
                } else if (cmd === 'toggle') {
                  if (v.paused || v.ended) {
                    var pr = v.play();
                    if (pr && pr.catch) pr.catch(function(){});
                  } else {
                    v.pause();
                  }
                }
              } catch (e) {}
            };
            if (!window.__lowkeyBrowserReporter) {
              window.__lowkeyBrowserReporter = true;
              setInterval(function() {
                try {
                  var v = document.querySelector('video.html5-main-video') || document.querySelector('video');
                  var playing = !!(v && !v.paused && !v.ended);
                  var title = (document.title || '').replace(/\s*-\s*YouTube$/i, '').trim();
                  if (window.LowkeyBrowserBridge && window.LowkeyBrowserBridge.onBrowserState) {
                    window.LowkeyBrowserBridge.onBrowserState(title, window.location.href || '', playing);
                  }
                } catch (e) {}
              }, 1000);
            }
          } catch (e) {}
        })();
    """.trimIndent()

    fun buildEmbedUrl(
        videoId: String,
        config: ShieldConfig,
        autoPlay: Boolean = true,
        startSeconds: Int = 0
    ): String {
        val host = if (config.shieldsEnabled && config.blockThirdPartyCookies) {
            "www.youtube-nocookie.com"
        } else {
            "www.youtube.com"
        }
        val encodedOrigin = Uri.encode(EMBED_ORIGIN)
        val encodedReferer = Uri.encode(EMBED_REFERER)
        val autoplayFlag = if (autoPlay) 1 else 0
        val startParam = if (startSeconds > 0) "&start=$startSeconds" else ""
        return "https://$host/embed/$videoId?autoplay=$autoplayFlag$startParam&playsinline=1&controls=0&disablekb=1&fs=0&iv_load_policy=3&rel=0&modestbranding=1&enablejsapi=1&origin=$encodedOrigin&widget_referrer=$encodedReferer"
    }

    fun shouldBlockRequest(urlString: String?, config: ShieldConfig): BlockVerdict {
        if (!config.shieldsEnabled || !config.blockTrackersAndAds || urlString.isNullOrBlank()) {
            return BlockVerdict(blocked = false)
        }
        val uri = runCatching { Uri.parse(urlString) }.getOrNull() ?: return BlockVerdict(blocked = false)
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https") {
            return BlockVerdict(blocked = false)
        }

        val host = uri.host?.lowercase(Locale.US).orEmpty()
        val path = uri.path?.lowercase(Locale.US).orEmpty()
        val query = uri.encodedQuery?.lowercase(Locale.US).orEmpty()

        val matchedDomain = AD_TRACKER_DOMAINS.firstOrNull { domain ->
            host == domain || host.endsWith(".$domain")
        }
        if (matchedDomain != null) {
            return BlockVerdict(blocked = true, matchedRule = matchedDomain)
        }

        if (host == "www.facebook.com" && (path == "/tr" || path.startsWith("/tr/"))) {
            return BlockVerdict(blocked = true, matchedRule = "facebook-pixel")
        }

        if (host in YOUTUBE_HOSTS || host.endsWith(".youtube.com")) {
            if (path.startsWith("/youtubei/v1/player/ad_break")) {
                return BlockVerdict(blocked = true, jsonStub = true, matchedRule = "yt-ad-break")
            }
            val matchedPath = YOUTUBE_AD_PATH_PREFIXES.firstOrNull { prefix -> path.startsWith(prefix) }
            if (matchedPath != null) {
                return BlockVerdict(blocked = true, matchedRule = matchedPath)
            }
            if ((path.startsWith("/generate_204") || path.startsWith("/api/stats/atr")) &&
                (query.contains("adformat=") || query.contains("el=adunit") || query.contains("ad_cpn="))
            ) {
                return BlockVerdict(blocked = true, matchedRule = "yt-ad-beacon")
            }
        }

        if (host.endsWith(".googlevideo.com") && path.contains("videoplayback")) {
            if (query.contains("&oad=") || query.startsWith("oad=") ||
                query.contains("&adformat=") || query.startsWith("adformat=") ||
                query.contains("&ad_type=") || query.contains("&ctier=l")
            ) {
                return BlockVerdict(blocked = true, matchedRule = "googlevideo-ad-stream")
            }
        }

        return BlockVerdict(blocked = false)
    }

    fun buildEmptyInterceptResponse(verdict: BlockVerdict): WebResourceResponse {
        val headers = mapOf(
            "Cache-Control" to "no-store",
            "Access-Control-Allow-Origin" to "*"
        )
        return if (verdict.jsonStub) {
            WebResourceResponse(
                "application/json",
                "utf-8",
                200,
                "OK",
                headers,
                ByteArrayInputStream("{}".toByteArray(Charsets.UTF_8))
            )
        } else {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                204,
                "No Content",
                headers,
                ByteArrayInputStream(ByteArray(0))
            )
        }
    }

    /**
     * Generates the uBlock-style cosmetic CSS filter + player JSON ad-prune & skip-button scriptlet.
     */
    fun buildShieldInjectionScript(config: ShieldConfig): String {
        if (!config.shieldsEnabled) return ""
        val injectCosmetic = config.cosmeticFilteringEnabled
        val injectScriptlet = config.youtubeScriptletsEnabled
        if (!injectCosmetic && !injectScriptlet) return ""

        return """
            (function() {
              try {
                if (${injectCosmetic} && !document.getElementById('lowkey-shield-cosmetic')) {
                  var style = document.createElement('style');
                  style.id = 'lowkey-shield-cosmetic';
                  style.textContent = [
                    '#player-ads',
                    '.ytp-ad-module',
                    '.ytp-ad-overlay-container',
                    '.ytp-ad-player-overlay',
                    '.ytp-ad-player-overlay-instream-info',
                    '.ytp-ad-image-overlay',
                    '.ytp-ad-text-overlay',
                    '.ytp-ad-action-interstitial',
                    '.ytp-paid-content-overlay',
                    'ytd-ad-slot-renderer',
                    'ytd-banner-promo-renderer',
                    'ytd-player-legacy-desktop-watch-ads-renderer',
                    '.ytp-suggested-action'
                  ].join(',') + ' { display: none !important; opacity: 0 !important; pointer-events: none !important; }';
                  (document.head || document.documentElement).appendChild(style);
                }

                if (${injectScriptlet} && !window.__lowkeyShieldInstalled) {
                  window.__lowkeyShieldInstalled = true;
                  var prunePlayerAds = function(obj) {
                    if (!obj || typeof obj !== 'object') return obj;
                    if ('adPlacements' in obj) delete obj.adPlacements;
                    if ('playerAds' in obj) delete obj.playerAds;
                    if ('adSlots' in obj) delete obj.adSlots;
                    if ('adBreakHeartbeatParams' in obj) delete obj.adBreakHeartbeatParams;
                    if (obj.playerResponse && typeof obj.playerResponse === 'object') {
                      prunePlayerAds(obj.playerResponse);
                    }
                    return obj;
                  };

                  if (window.ytInitialPlayerResponse) {
                    prunePlayerAds(window.ytInitialPlayerResponse);
                  }

                  var origParse = JSON.parse;
                  JSON.parse = function() {
                    var parsed = origParse.apply(this, arguments);
                    return prunePlayerAds(parsed);
                  };

                  if (window.Response && window.Response.prototype && window.Response.prototype.json) {
                    var origJson = window.Response.prototype.json;
                    window.Response.prototype.json = function() {
                      return origJson.apply(this, arguments).then(prunePlayerAds);
                    };
                  }

                  var neutraliseAds = function() {
                    var skipSelectors = [
                      '.ytp-ad-skip-button',
                      '.ytp-ad-skip-button-modern',
                      '.ytp-skip-ad-button',
                      '.ytp-ad-overlay-close-button',
                      'button[id^="skip-button"]'
                    ];
                    for (var i = 0; i < skipSelectors.length; i++) {
                      var btn = document.querySelector(skipSelectors[i]);
                      if (btn && typeof btn.click === 'function') btn.click();
                    }
                    var player = document.querySelector('.html5-video-player');
                    var video = document.querySelector('video.html5-main-video');
                    if (player && video) {
                      if (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting')) {
                        if (!video.muted) {
                          window.__lowkeyMutedByAd = true;
                          video.muted = true;
                        }
                        if (isFinite(video.duration) && video.duration > 0 && video.currentTime < video.duration - 0.35) {
                          video.currentTime = video.duration;
                        }
                      } else if (window.__lowkeyMutedByAd) {
                        window.__lowkeyMutedByAd = false;
                        video.muted = false;
                      }
                    }
                  };

                  if (!window.__lowkeyShieldObserver && document.documentElement) {
                    window.__lowkeyShieldObserver = new MutationObserver(neutraliseAds);
                    window.__lowkeyShieldObserver.observe(document.documentElement, { childList: true, subtree: true });
                  }
                  setInterval(neutraliseAds, 350);
                  neutraliseAds();
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }

    fun buildCodecPreferenceScript(preferH264: Boolean): String {
        if (!preferH264) return ""
        return """
            (function() {
              try {
                if (window.__lowkeyH264Hooked) return;
                window.__lowkeyH264Hooked = true;
                var isBlockedCodec = function(t) {
                  var s = String(t || '').toLowerCase();
                  return s.indexOf('vp9') !== -1 || s.indexOf('vp09') !== -1 ||
                         s.indexOf('vp8') !== -1 || s.indexOf('av01') !== -1 || s.indexOf('av1') !== -1;
                };
                if (window.MediaSource && typeof window.MediaSource.isTypeSupported === 'function') {
                  var origIsType = window.MediaSource.isTypeSupported.bind(window.MediaSource);
                  window.MediaSource.isTypeSupported = function(mime) {
                    if (isBlockedCodec(mime)) return false;
                    return origIsType(mime);
                  };
                }
                if (window.HTMLMediaElement && window.HTMLMediaElement.prototype && window.HTMLMediaElement.prototype.canPlayType) {
                  var origCanPlay = window.HTMLMediaElement.prototype.canPlayType;
                  window.HTMLMediaElement.prototype.canPlayType = function(mime) {
                    if (isBlockedCodec(mime)) return '';
                    return origCanPlay.call(this, mime);
                  };
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }

    /**
     * Hides all YouTube native overlay controls/chrome so Lowkey's own in-app controls own playback,
     * exposes `window.__lowkeyControl(cmd, arg)`, and streams live progress back to Android.
     */
    fun buildChromeFreePlayerBridgeScript(
        initialVolume: Float,
        startPaused: Boolean = false,
        audioOnlyMode: Boolean = false
    ): String {
        val volClamped = initialVolume.coerceIn(0f, 1f)
        return """
            (function() {
              try {
                var ensureChromeHide = function() {
                  if (document.getElementById('lowkey-chrome-hide')) return;
                  var host = document.head || document.documentElement;
                  if (!host) return;
                  var cs = document.createElement('style');
                  cs.id = 'lowkey-chrome-hide';
                  cs.textContent = [
                    'html, body, #player, #movie_player, .html5-video-player, .html5-video-container { position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important; margin: 0 !important; padding: 0 !important; overflow: hidden !important; background: #000 !important; }',
                    'video.html5-main-video { position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important; left: 0 !important; top: 0 !important; object-fit: cover !important; visibility: visible !important; opacity: 1 !important; z-index: 1 !important; }',
                    '.ytp-chrome-top, .ytp-chrome-bottom, .ytp-gradient-top, .ytp-gradient-bottom, .ytp-pause-overlay, .ytp-pause-overlay-container, .ytp-watermark, .ytp-youtube-button, .ytp-impression-link, .ytp-copylink-button, .ytp-watch-later-button, .ytp-share-button, .ytp-large-play-button, .ytp-title, .ytp-title-link, .ytp-title-channel, .ytp-show-cards-title, .ytp-endscreen-content, .ytp-ce-element, .ytp-cards-teaser, .ytp-cued-thumbnail-overlay, .ytp-bezel, .ytp-bezel-text-wrapper { display: none !important; opacity: 0 !important; visibility: hidden !important; pointer-events: none !important; }'
                  ].join(' ');
                  host.appendChild(cs);
                };
                ${VISIBILITY_KEEP_ALIVE_JS.trimIndent()}

                ensureChromeHide();

                window.__lowkeyAudioOnly = ${audioOnlyMode};
                var applyAudioOnlyMode = function() {
                  try {
                    var host = document.head || document.documentElement;
                    var existing = document.getElementById('lowkey-audio-only-style');
                    if (window.__lowkeyAudioOnly) {
                      if (!existing && host) {
                        var as = document.createElement('style');
                        as.id = 'lowkey-audio-only-style';
                        as.textContent = 'video.html5-main-video { opacity: 0 !important; visibility: hidden !important; width: 1px !important; height: 1px !important; }';
                        host.appendChild(as);
                      }
                      var mpLow = document.getElementById('movie_player');
                      if (mpLow && typeof mpLow.setPlaybackQuality === 'function') {
                        mpLow.setPlaybackQuality('tiny');
                      }
                    } else {
                      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
                      var mpAuto = document.getElementById('movie_player');
                      if (mpAuto && typeof mpAuto.setPlaybackQuality === 'function') {
                        mpAuto.setPlaybackQuality('default');
                      }
                    }
                  } catch (e) {}
                };
                applyAudioOnlyMode();

                window.__lowkeySetAudioOnly = function(audioOnly) {
                  window.__lowkeyAudioOnly = !!audioOnly;
                  applyAudioOnlyMode();
                };

                window.__lowkeyTargetVolume = $volClamped;
                if (typeof window.__lowkeyWantPlay !== 'boolean') {
                  window.__lowkeyWantPlay = ${!startPaused};
                }

                window.__lowkeyControl = function(cmd, arg) {
                  try {
                    var mp = document.getElementById('movie_player');
                    var v = document.querySelector('video.html5-main-video');
                    if (cmd === 'play') {
                      window.__lowkeyWantPlay = true;
                      if (mp && typeof mp.playVideo === 'function') mp.playVideo();
                      if (v && typeof v.play === 'function') { var p = v.play(); if (p && p.catch) p.catch(function(){}); }
                    } else if (cmd === 'pause') {
                      window.__lowkeyWantPlay = false;
                      if (mp && typeof mp.pauseVideo === 'function') mp.pauseVideo();
                      if (v && typeof v.pause === 'function') v.pause();
                    } else if (cmd === 'seek') {
                      var sec = Math.max(0, Number(arg) || 0);
                      if (mp && typeof mp.seekTo === 'function') mp.seekTo(sec, true);
                      if (v && isFinite(v.duration) && v.duration > 0) v.currentTime = Math.min(sec, v.duration);
                    } else if (cmd === 'volume') {
                      var vol = Math.max(0, Math.min(1, Number(arg) || 0));
                      window.__lowkeyTargetVolume = vol;
                      if (v) { v.muted = (vol <= 0.01); v.volume = vol; }
                      if (mp) {
                        if (vol <= 0.01 && typeof mp.mute === 'function') mp.mute();
                        else if (typeof mp.unMute === 'function') mp.unMute();
                        if (typeof mp.setVolume === 'function') mp.setVolume(Math.round(vol * 100));
                      }
                    }
                  } catch (e) {}
                };

                if (!window.__lowkeyBridgeInstalled) {
                  window.__lowkeyBridgeInstalled = true;
                  var lastEndedForSrc = '';
                  var notifiedRestricted = false;
                  var report = function() {
                    try {
                      ensureChromeHide();
                      if (window.__lowkeyAudioOnly && !document.getElementById('lowkey-audio-only-style')) {
                        applyAudioOnlyMode();
                      }
                      var errEl = document.querySelector('.ytp-error-content-wrap-reason, .ytp-error-content-wrap-subreason, .ytp-error');
                      if (errEl && !notifiedRestricted) {
                        var errText = (errEl.textContent || '').toLowerCase();
                        if (errText.indexOf('embed') !== -1 || errText.indexOf('unavailable') !== -1 || errText.indexOf('allow') !== -1) {
                          notifiedRestricted = true;
                          if (window.LowkeyBridge && window.LowkeyBridge.onEmbedRestricted) {
                            window.LowkeyBridge.onEmbedRestricted();
                          }
                          return;
                        }
                      }
                      var v = document.querySelector('video.html5-main-video');
                      var mp = document.getElementById('movie_player');
                      if (!v) return;
                      if (!v.__lowkeyHooked) {
                        v.__lowkeyHooked = true;
                        v.addEventListener('ended', function() {
                          var p = document.querySelector('.html5-video-player');
                          if (p && (p.classList.contains('ad-showing') || p.classList.contains('ad-interrupting'))) return;
                          var key = (v.src || '') + '#' + Math.round(v.duration || 0);
                          if (lastEndedForSrc !== key) {
                            lastEndedForSrc = key;
                            if (window.LowkeyBridge && window.LowkeyBridge.onEnded) window.LowkeyBridge.onEnded();
                          }
                        });
                        v.addEventListener('play', report);
                        v.addEventListener('pause', report);
                      }
                      if (!window.__lowkeyMutedByAd && typeof window.__lowkeyTargetVolume === 'number') {
                        var tv = window.__lowkeyTargetVolume;
                        var wantMute = (tv <= 0.01);
                        if (v.muted !== wantMute) v.muted = wantMute;
                        if (!wantMute && Math.abs(v.volume - tv) > 0.04) v.volume = tv;
                      }
                      var cur = isFinite(v.currentTime) ? v.currentTime : (mp && mp.getCurrentTime ? mp.getCurrentTime() : 0);
                      var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : (mp && mp.getDuration ? mp.getDuration() : 0);
                      var playing = !v.paused && !v.ended;
                      if (!playing && !v.ended && window.__lowkeyWantPlay && v.readyState >= 2) {
                        if (mp && typeof mp.playVideo === 'function') mp.playVideo();
                        var playRes = v.play();
                        if (playRes && playRes.catch) playRes.catch(function(){});
                      }
                      if (!window.__lowkeyWantPlay && playing) {
                        if (mp && mp.pauseVideo) mp.pauseVideo();
                        v.pause();
                        playing = false;
                      }
                      var r = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
                      if (window.LowkeyBridge && window.LowkeyBridge.onProgress) {
                        window.LowkeyBridge.onProgress(
                          Math.max(0, cur || 0),
                          Math.max(0, dur || 0),
                          playing,
                          v.videoWidth || 0,
                          v.videoHeight || 0,
                          Math.round(r.width || 0),
                          Math.round(r.height || 0)
                        );
                      }
                    } catch (e) {}
                  };
                  setInterval(report, 450);
                  report();
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
