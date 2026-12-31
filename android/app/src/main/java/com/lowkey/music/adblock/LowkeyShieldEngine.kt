package com.lowkey.music.adblock

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Locale

data class ShieldConfig(
    val shieldsEnabled: Boolean = true,
    val blockTrackersAndAds: Boolean = true,
    val youtubeScriptletsEnabled: Boolean = true,
    val cosmeticFilteringEnabled: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val skipSponsorSegments: Boolean = true
) {
    val activeLayerCount: Int
        get() = if (!shieldsEnabled) 0 else listOf(
            blockTrackersAndAds,
            youtubeScriptletsEnabled,
            cosmeticFilteringEnabled,
            blockThirdPartyCookies,
            skipSponsorSegments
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
        val uri = runCatching { URI(urlString.trim()) }.getOrNull() ?: return false
        if (!uri.userInfo.isNullOrBlank()) return false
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

    fun isSafeEmbedUrl(urlString: String?): Boolean {
        if (urlString.isNullOrBlank()) return false
        val uri = runCatching { URI(urlString.trim()) }.getOrNull() ?: return false
        if (!uri.userInfo.isNullOrBlank()) return false
        if (uri.scheme?.lowercase(Locale.US) != "https") return false
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        val path = uri.path.orEmpty()
        return host in YOUTUBE_HOSTS && path.startsWith("/embed/")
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
        val parsedJavaUri = runCatching { URI(urlString) }.getOrNull()
        val androidUri = if (parsedJavaUri?.scheme == null || parsedJavaUri.host == null) {
            runCatching { Uri.parse(urlString) }.getOrNull()
        } else {
            null
        }
        val scheme = (parsedJavaUri?.scheme ?: androidUri?.scheme)?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https") {
            return BlockVerdict(blocked = false)
        }

        val host = (parsedJavaUri?.host ?: androidUri?.host)?.lowercase(Locale.US).orEmpty()
        val path = (parsedJavaUri?.path ?: androidUri?.path)?.lowercase(Locale.US).orEmpty()
        val query = (parsedJavaUri?.rawQuery ?: androidUri?.encodedQuery)?.lowercase(Locale.US).orEmpty()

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
            if ((path.startsWith("/generate_204") || path.startsWith("/api/stats/atr") || path.startsWith("/api/stats/qoe")) &&
                (query.contains("adformat=") || query.contains("el=adunit") || query.contains("ad_cpn="))
            ) {
                return BlockVerdict(blocked = true, matchedRule = "yt-ad-beacon")
            }
        }

        if (host.endsWith(".googlevideo.com") && path.contains("videoplayback")) {
            if (query.contains("&oad=") || query.startsWith("oad=") ||
                query.contains("&adformat=") || query.startsWith("adformat=") ||
                query.contains("&ad_type=") || query.contains("&ad_flags=") ||
                query.contains("&ctier=l")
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
     * Generates the uBlock-style cosmetic CSS filter + document-start JSON/XHR/fetch ad-prune
     * and zero-twitch ad-masking scriptlet.
     */
    fun buildShieldInjectionScript(config: ShieldConfig): String {
        if (!config.shieldsEnabled) return ""
        val injectCosmetic = config.cosmeticFilteringEnabled
        val injectScriptlet = config.youtubeScriptletsEnabled
        if (!injectCosmetic && !injectScriptlet) return ""

        return """
            (function() {
              try {
                var ensureCosmeticStyles = function() {
                  var host = document.head || document.documentElement;
                  if (!host) return;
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
                    host.appendChild(style);
                  }
                  if (${injectScriptlet} && !document.getElementById('lowkey-shield-ad-mask')) {
                    var maskStyle = document.createElement('style');
                    maskStyle.id = 'lowkey-shield-ad-mask';
                    maskStyle.textContent = '.html5-video-player.ad-showing video.html5-main-video, .html5-video-player.ad-interrupting video.html5-main-video, .html5-video-player.ad-created.ad-showing video { opacity: 0 !important; visibility: hidden !important; }';
                    host.appendChild(maskStyle);
                  }
                };
                ensureCosmeticStyles();

                if (${injectScriptlet} && !window.__lowkeyShieldInstalled) {
                  window.__lowkeyShieldInstalled = true;
                  var origParse = JSON.parse;
                  var prunePlayerAds = function(obj) {
                    if (!obj || typeof obj !== 'object') return obj;
                    if ('adPlacements' in obj) delete obj.adPlacements;
                    if ('playerAds' in obj) delete obj.playerAds;
                    if ('adSlots' in obj) delete obj.adSlots;
                    if ('adBreakHeartbeatParams' in obj) delete obj.adBreakHeartbeatParams;
                    if ('adBreakParams' in obj) delete obj.adBreakParams;
                    if ('adInfo' in obj) delete obj.adInfo;
                    if (obj.playerConfig && typeof obj.playerConfig === 'object' && 'adConfig' in obj.playerConfig) {
                      delete obj.playerConfig.adConfig;
                    }
                    if (obj.playerResponse && typeof obj.playerResponse === 'object') {
                      prunePlayerAds(obj.playerResponse);
                    }
                    if (obj.PLAYER_VARS && typeof obj.PLAYER_VARS === 'object') {
                      prunePlayerAds(obj.PLAYER_VARS);
                    }
                    if (obj.args && typeof obj.args === 'object') {
                      prunePlayerAds(obj.args);
                    }
                    var strKeys = ['embedded_player_response', 'EMBEDDED_PLAYER_RESPONSE', 'player_response'];
                    for (var sk = 0; sk < strKeys.length; sk++) {
                      var k = strKeys[sk];
                      if (typeof obj[k] === 'string' && obj[k].indexOf('{') !== -1) {
                        try {
                          obj[k] = JSON.stringify(prunePlayerAds(origParse(obj[k])));
                        } catch (e) {}
                      }
                    }
                    return obj;
                  };

                  var hookYtCfg = function(cfg) {
                    if (!cfg || typeof cfg !== 'object' || cfg.__lowkeyHooked) return cfg;
                    cfg.__lowkeyHooked = true;
                    if (typeof cfg.set === 'function') {
                      var origSet = cfg.set;
                      cfg.set = function() {
                        if (arguments.length === 1 && arguments[0] && typeof arguments[0] === 'object') {
                          prunePlayerAds(arguments[0]);
                        }
                        return origSet.apply(this, arguments);
                      };
                    }
                    if (cfg.data_) prunePlayerAds(cfg.data_);
                    return cfg;
                  };

                  var trappedYtCfg = window.ytcfg ? hookYtCfg(window.ytcfg) : undefined;
                  try {
                    Object.defineProperty(window, 'ytcfg', {
                      configurable: true,
                      enumerable: true,
                      get: function() { return trappedYtCfg; },
                      set: function(val) { trappedYtCfg = hookYtCfg(val); }
                    });
                  } catch (e) {}

                  var trappedInitialResp = window.ytInitialPlayerResponse
                    ? prunePlayerAds(window.ytInitialPlayerResponse)
                    : undefined;
                  try {
                    Object.defineProperty(window, 'ytInitialPlayerResponse', {
                      configurable: true,
                      enumerable: true,
                      get: function() { return trappedInitialResp; },
                      set: function(val) { trappedInitialResp = prunePlayerAds(val); }
                    });
                  } catch (e) {
                    if (window.ytInitialPlayerResponse) {
                      prunePlayerAds(window.ytInitialPlayerResponse);
                    }
                  }

                  JSON.parse = function() {
                    var parsed = origParse.apply(this, arguments);
                    return prunePlayerAds(parsed);
                  };

                  var hasAdKeys = function(txt) {
                    return typeof txt === 'string' && (
                      txt.indexOf('adPlacements') !== -1 ||
                      txt.indexOf('playerAds') !== -1 ||
                      txt.indexOf('adSlots') !== -1 ||
                      txt.indexOf('adBreakHeartbeatParams') !== -1 ||
                      txt.indexOf('embedded_player_response') !== -1
                    );
                  };

                  if (typeof window.fetch === 'function') {
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                      var reqUrl = '';
                      try {
                        reqUrl = typeof input === 'string' ? input : (input && input.url ? input.url : '');
                        if (reqUrl && (
                          reqUrl.indexOf('/youtubei/v1/player/ad_break') !== -1 ||
                          reqUrl.indexOf('/pagead/') !== -1 ||
                          reqUrl.indexOf('/api/stats/ads') !== -1 ||
                          reqUrl.indexOf('/get_midroll_info') !== -1 ||
                          reqUrl.indexOf('/ptracking') !== -1
                        )) {
                          return Promise.resolve(new Response('{}', {
                            status: 200,
                            headers: { 'Content-Type': 'application/json' }
                          }));
                        }
                      } catch (e) {}
                      var fetchPromise = origFetch.apply(this, arguments);
                      if (reqUrl && reqUrl.indexOf('/youtubei/v1/player') !== -1) {
                        return fetchPromise.then(function(res) {
                          try {
                            if (!res || !res.ok || typeof res.clone !== 'function') return res;
                            return res.clone().text().then(function(txt) {
                              if (!hasAdKeys(txt)) return res;
                              try {
                                var pruned = JSON.stringify(prunePlayerAds(origParse(txt)));
                                return new Response(pruned, {
                                  status: res.status,
                                  statusText: res.statusText,
                                  headers: res.headers
                                });
                              } catch (e) {
                                return res;
                              }
                            }).catch(function() { return res; });
                          } catch (e) {
                            return res;
                          }
                        });
                      }
                      return fetchPromise;
                    };
                  }

                  if (window.Response && window.Response.prototype) {
                    if (window.Response.prototype.json) {
                      var origJson = window.Response.prototype.json;
                      window.Response.prototype.json = function() {
                        return origJson.apply(this, arguments).then(prunePlayerAds);
                      };
                    }
                    if (window.Response.prototype.text) {
                      var origText = window.Response.prototype.text;
                      window.Response.prototype.text = function() {
                        return origText.apply(this, arguments).then(function(txt) {
                          if (!hasAdKeys(txt)) return txt;
                          try {
                            return JSON.stringify(prunePlayerAds(origParse(txt)));
                          } catch (e) {
                            return txt;
                          }
                        });
                      };
                    }
                  }

                  if (window.XMLHttpRequest && window.XMLHttpRequest.prototype) {
                    var origXhrOpen = window.XMLHttpRequest.prototype.open;
                    window.XMLHttpRequest.prototype.open = function(method, url) {
                      this.__lowkeyXhrUrl = typeof url === 'string' ? url : '';
                      return origXhrOpen.apply(this, arguments);
                    };
                    var textDesc = Object.getOwnPropertyDescriptor(window.XMLHttpRequest.prototype, 'responseText');
                    if (textDesc && textDesc.get) {
                      var origGetText = textDesc.get;
                      Object.defineProperty(window.XMLHttpRequest.prototype, 'responseText', {
                        configurable: true,
                        get: function() {
                          var raw = origGetText.call(this);
                          if (this.readyState === 4 && hasAdKeys(raw)) {
                            try {
                              return JSON.stringify(prunePlayerAds(origParse(raw)));
                            } catch (e) {}
                          }
                          return raw;
                        }
                      });
                    }
                    var respDesc = Object.getOwnPropertyDescriptor(window.XMLHttpRequest.prototype, 'response');
                    if (respDesc && respDesc.get) {
                      var origGetResp = respDesc.get;
                      Object.defineProperty(window.XMLHttpRequest.prototype, 'response', {
                        configurable: true,
                        get: function() {
                          var val = origGetResp.call(this);
                          if (this.readyState === 4) {
                            if (typeof val === 'string' && hasAdKeys(val)) {
                              try {
                                return JSON.stringify(prunePlayerAds(origParse(val)));
                              } catch (e) {}
                            } else if (val && typeof val === 'object') {
                              return prunePlayerAds(val);
                            }
                          }
                          return val;
                        }
                      });
                    }
                  }

                  if (typeof window.__lowkeyRampVolume !== 'function') {
                    window.__lowkeyRampVolume = function(videoEl, mpEl, targetVol, rampMs) {
                      try {
                        var tv = Math.max(0, Math.min(1, Number(targetVol)));
                        var wantMute = (tv <= 0.01);
                        if (window.__lowkeyRampTimer) {
                          clearTimeout(window.__lowkeyRampTimer);
                          window.__lowkeyRampTimer = null;
                        }
                        if (wantMute || !videoEl || rampMs <= 0) {
                          window.__lowkeyRamping = false;
                          if (videoEl) {
                            videoEl.muted = wantMute;
                            if (!wantMute) videoEl.volume = tv;
                          }
                          if (mpEl) {
                            if (wantMute && typeof mpEl.mute === 'function') mpEl.mute();
                            else if (!wantMute && typeof mpEl.unMute === 'function') mpEl.unMute();
                            if (typeof mpEl.setVolume === 'function') mpEl.setVolume(Math.round(tv * 100));
                          }
                          return;
                        }
                        var startVol = videoEl.muted ? 0.02 : Math.max(0.02, Math.min(1, Number(videoEl.volume || 0.02)));
                        if (Math.abs(tv - startVol) < 0.03) {
                          window.__lowkeyRamping = false;
                          videoEl.muted = false;
                          videoEl.volume = tv;
                          if (mpEl) {
                            if (typeof mpEl.unMute === 'function') mpEl.unMute();
                            if (typeof mpEl.setVolume === 'function') mpEl.setVolume(Math.round(tv * 100));
                          }
                          return;
                        }
                        window.__lowkeyRamping = true;
                        videoEl.volume = startVol;
                        videoEl.muted = false;
                        if (mpEl && typeof mpEl.unMute === 'function') mpEl.unMute();
                        var steps = 4;
                        var delay = Math.max(6, Math.round((rampMs || 32) / steps));
                        var step = 0;
                        var tick = function() {
                          step += 1;
                          var frac = Math.min(1, step / steps);
                          var nextV = Math.max(0, Math.min(1, startVol + (tv - startVol) * frac));
                          try {
                            if (videoEl) videoEl.volume = nextV;
                            if (mpEl && typeof mpEl.setVolume === 'function') mpEl.setVolume(Math.round(nextV * 100));
                          } catch (e) {}
                          if (step < steps) {
                            window.__lowkeyRampTimer = setTimeout(tick, delay);
                          } else {
                            window.__lowkeyRampTimer = null;
                            window.__lowkeyRamping = false;
                          }
                        };
                        window.__lowkeyRampTimer = setTimeout(tick, delay);
                      } catch (e) {
                        window.__lowkeyRamping = false;
                      }
                    };
                  }

                  var neutraliseAds = function() {
                    ensureCosmeticStyles();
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
                    if (player && !player.__lowkeyClassObserver) {
                      player.__lowkeyClassObserver = new MutationObserver(neutraliseAds);
                      player.__lowkeyClassObserver.observe(player, { attributes: true, attributeFilter: ['class'] });
                    }
                    var video = document.querySelector('video.html5-main-video') || document.querySelector('video');
                    if (video && !video.__lowkeyAdEventsBound) {
                      video.__lowkeyAdEventsBound = true;
                      var hookEvents = ['loadedmetadata', 'play', 'playing', 'durationchange', 'ratechange'];
                      for (var he = 0; he < hookEvents.length; he++) {
                        video.addEventListener(hookEvents[he], neutraliseAds);
                      }
                    }
                    if (player && video) {
                      var isAd = player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting');
                      var mp = document.getElementById('movie_player');
                      if (isAd) {
                        window.__lowkeyMutedByAd = true;
                        window.__lowkeyAdActive = true;
                        window.__lowkeyRamping = false;
                        if (!video.muted) video.muted = true;
                        if (mp && typeof mp.mute === 'function') mp.mute();
                        try { video.playbackRate = 16; } catch (e) {}
                        if (isFinite(video.duration) && video.duration > 0.15 && video.currentTime < video.duration - 0.1) {
                          video.currentTime = video.duration;
                        }
                      } else {
                        window.__lowkeyAdActive = false;
                        if (video.playbackRate !== 1) {
                          try { video.playbackRate = 1; } catch (e) {}
                        }
                        if (window.__lowkeyMutedByAd && !window.__lowkeyPrewarming) {
                          window.__lowkeyMutedByAd = false;
                          var baseVol = (typeof window.__lowkeyTargetVolume === 'number') ? window.__lowkeyTargetVolume : 0.85;
                          var duck = (typeof window.__lowkeyDuckFactor === 'number') ? window.__lowkeyDuckFactor : 1.0;
                          var tv = Math.max(0, Math.min(1, baseVol * duck));
                          window.__lowkeyRampVolume(video, mp, tv, 32);
                        }
                      }
                    }
                  };

                  var attachShieldObserver = function() {
                    if (!window.__lowkeyShieldObserver && document.documentElement) {
                      window.__lowkeyShieldObserver = new MutationObserver(neutraliseAds);
                      window.__lowkeyShieldObserver.observe(document.documentElement, {
                        childList: true,
                        subtree: true,
                        attributes: true,
                        attributeFilter: ['class']
                      });
                    }
                  };
                  attachShieldObserver();
                  if (!window.__lowkeyShieldObserver) {
                    var bootObs = new MutationObserver(function() {
                      if (document.documentElement) {
                        bootObs.disconnect();
                        attachShieldObserver();
                        neutraliseAds();
                      }
                    });
                    bootObs.observe(document, { childList: true, subtree: true });
                    document.addEventListener('DOMContentLoaded', function() {
                      attachShieldObserver();
                      neutraliseAds();
                    }, true);
                  }
                  if (!window.__lowkeySafetySweepTimer) {
                    window.__lowkeySafetySweepTimer = setInterval(neutraliseAds, 1000);
                  }
                  neutraliseAds();
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }

    fun buildCodecPreferenceScript(
        preferH264: Boolean,
        disableAv1Only: Boolean = false
    ): String {
        if (!preferH264 && !disableAv1Only) {
            return "window.__lowkeyPreferH264 = false; window.__lowkeyDisableAv1Only = false;"
        }
        val av1OnlyCheck = """
            if (!window.__lowkeyDisableAv1Only) return false;
            var s = String(t || '').toLowerCase();
            return s.indexOf('av01') !== -1 || s.indexOf('av1') !== -1;
        """.trimIndent()
        val legacyCheck = """
            if (!window.__lowkeyPreferH264 && !window.__lowkeyDisableAv1Only) return false;
            var s = String(t || '').toLowerCase();
            if (window.__lowkeyPreferH264 && (s.indexOf('vp9') !== -1 || s.indexOf('vp09') !== -1 || s.indexOf('vp8') !== -1)) {
              return true;
            }
            return s.indexOf('av01') !== -1 || s.indexOf('av1') !== -1;
        """.trimIndent()
        val checkBody = if (preferH264) legacyCheck else av1OnlyCheck
        return """
            (function() {
              try {
                window.__lowkeyPreferH264 = ${preferH264};
                window.__lowkeyDisableAv1Only = ${disableAv1Only};
                if (window.__lowkeyH264Hooked) return;
                window.__lowkeyH264Hooked = true;
                var isBlockedCodec = function(t) {
                  $checkBody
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

    private const val EMBED_CHROME_HIDE_CSS =
        "html, body, #player, #movie_player, .html5-video-player, .html5-video-container { position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important; margin: 0 !important; padding: 0 !important; overflow: hidden !important; background: #000 !important; } " +
            "video.html5-main-video { position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important; left: 0 !important; top: 0 !important; object-fit: cover !important; visibility: visible !important; opacity: 1 !important; z-index: 1 !important; } " +
            "#player-controls, #player-control-overlay, #player-controls-a11y-toggle, #global-loader, #bottom-sheet-wrapper, .player-controls-background-container, .player-controls-content, .ytm-custom-control, .html5-video-player > :not(.html5-video-container), .ytp-chrome-top, .ytp-chrome-top-buttons, .ytp-chrome-bottom, .ytp-gradient-top, .ytp-gradient-bottom, .ytp-pause-overlay, .ytp-pause-overlay-container, .ytp-watermark, a.ytp-youtube-button, .ytp-youtube-button, .ytp-impression-link, .ytp-copylink-button, .ytp-watch-later-button, .ytp-share-button, .ytp-large-play-button, .ytp-title, .ytp-title-link, .ytp-title-channel, .ytp-show-cards-title, .ytp-endscreen-content, .ytp-ce-element, .ytp-cards-teaser, .ytp-cued-thumbnail-overlay, .ytp-bezel, .ytp-bezel-text-wrapper, .ytp-spinner, .ytp-related-on-error-overlay { display: none !important; opacity: 0 !important; visibility: hidden !important; pointer-events: none !important; }"

    fun buildEmbedChromeMaskScript(): String = """
        (function() {
          try {
            var injectMask = function() {
              try {
                if (document.getElementById('lowkey-chrome-hide')) return true;
                var host = document.head || document.documentElement;
                if (!host) return false;
                var cs = document.createElement('style');
                cs.id = 'lowkey-chrome-hide';
                cs.textContent = '$EMBED_CHROME_HIDE_CSS';
                host.appendChild(cs);
                return true;
              } catch (e) { return false; }
            };
            if (!injectMask()) {
              var obs = new MutationObserver(function() {
                if (injectMask()) obs.disconnect();
              });
              obs.observe(document, { childList: true, subtree: true });
              document.addEventListener('DOMContentLoaded', injectMask, true);
              setTimeout(injectMask, 0);
            }
          } catch (e) {}
        })();
    """.trimIndent()

    /**
     * Hides all YouTube native overlay controls/chrome so Lowkey's own in-app controls own playback,
     * exposes `window.__lowkeyControl(cmd, arg)`, and streams live progress back to Android.
     */
    fun buildChromeFreePlayerBridgeScript(
        initialVolume: Float,
        startPaused: Boolean = false,
        audioOnlyMode: Boolean = false,
        dataSaverMode: Boolean = false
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
                  cs.textContent = '$EMBED_CHROME_HIDE_CSS';
                  host.appendChild(cs);
                };
                ${VISIBILITY_KEEP_ALIVE_JS.trimIndent()}

                ensureChromeHide();

                window.__lowkeyUpgradeHd = function(flushBuffer) {
                  try {
                    if (window.__lowkeyAudioOnly || window.__lowkeyPrewarming) return;
                    var mp = document.getElementById('movie_player');
                    if (!mp) return;
                    var v = document.querySelector('video.html5-main-video');
                    var w = Math.max(window.innerWidth || 0, 1080);
                    var h = Math.max(window.innerHeight || 0, 1920);
                    if (typeof mp.setSize === 'function') {
                      try { mp.setSize(w, h); } catch (e) {}
                    }
                    try { window.dispatchEvent(new Event('resize')); } catch (e) {}
                    var levels = typeof mp.getAvailableQualityLevels === 'function'
                      ? (mp.getAvailableQualityLevels() || [])
                      : [];
                    var targetQ = 'hd720';
                    var preferred = ['hd1080', 'hd720', 'large'];
                    for (var qi = 0; qi < preferred.length; qi++) {
                      if (levels.indexOf(preferred[qi]) !== -1) {
                        targetQ = preferred[qi];
                        break;
                      }
                    }
                    if (typeof mp.setPlaybackQualityRange === 'function') {
                      var minQ = (levels.indexOf('hd720') !== -1 || !levels.length) ? 'hd720' : targetQ;
                      var maxQ = (levels.indexOf('hd1080') !== -1 || !levels.length) ? 'hd1080' : targetQ;
                      try { mp.setPlaybackQualityRange(minQ, maxQ); } catch (e) {}
                    }
                    if (typeof mp.setPlaybackQuality === 'function') {
                      try { mp.setPlaybackQuality(targetQ); } catch (e) {}
                    }
                    if (flushBuffer && v && isFinite(v.currentTime) && v.currentTime > 0.35 && !window.__lowkeyAdActive) {
                      var nowTs = Date.now();
                      if (nowTs - (window.__lowkeyLastHdFlushAt || 0) >= 600) {
                        window.__lowkeyLastHdFlushAt = nowTs;
                        var resumeSec = v.currentTime;
                        if (typeof mp.seekTo === 'function') {
                          try { mp.seekTo(resumeSec, true); } catch (e) {}
                        }
                      }
                    }
                  } catch (e) {}
                };

                window.__lowkeyAudioOnly = ${audioOnlyMode};
                window.__lowkeyDataSaver = ${dataSaverMode};
                var clearHdUpgradeTimers = function() {
                  if (Array.isArray(window.__lowkeyHdTimers)) {
                    for (var ti = 0; ti < window.__lowkeyHdTimers.length; ti++) {
                      clearTimeout(window.__lowkeyHdTimers[ti]);
                    }
                  }
                  window.__lowkeyHdTimers = [];
                };
                var scheduleHdUpgrade = function(flushLowBuffer) {
                  clearHdUpgradeTimers();
                  window.__lowkeyHdTimers = [
                    setTimeout(function() { window.__lowkeyUpgradeHd && window.__lowkeyUpgradeHd(flushLowBuffer); }, 140),
                    setTimeout(function() { window.__lowkeyUpgradeHd && window.__lowkeyUpgradeHd(false); }, 650),
                    setTimeout(function() { window.__lowkeyUpgradeHd && window.__lowkeyUpgradeHd(false); }, 1800)
                  ];
                };
                var applyAudioOnlyMode = function() {
                  try {
                    var host = document.head || document.documentElement;
                    var existing = document.getElementById('lowkey-audio-only-style');
                    if (window.__lowkeyAudioOnly) {
                      window.__lowkeyWasAudioOnly = true;
                      clearHdUpgradeTimers();
                      if (!existing && host) {
                        var as = document.createElement('style');
                        as.id = 'lowkey-audio-only-style';
                        as.textContent = 'video.html5-main-video { opacity: 0 !important; visibility: hidden !important; width: 1px !important; height: 1px !important; }';
                        host.appendChild(as);
                      }
                      var mpLow = document.getElementById('movie_player');
                      if (mpLow) {
                        if (window.__lowkeyDataSaver) {
                          if (typeof mpLow.setPlaybackQualityRange === 'function') {
                            try { mpLow.setPlaybackQualityRange('tiny', 'small'); } catch (e) {}
                          }
                          if (typeof mpLow.setPlaybackQuality === 'function') {
                            try { mpLow.setPlaybackQuality('tiny'); } catch (e) {}
                          }
                        } else {
                          // Avoid forcing 'tiny' (low-bitrate thin/sharp audio); let ABR deliver clean audio.
                          if (typeof mpLow.setPlaybackQualityRange === 'function') {
                            try { mpLow.setPlaybackQualityRange('medium', 'large'); } catch (e) {}
                          }
                          if (typeof mpLow.setPlaybackQuality === 'function') {
                            try { mpLow.setPlaybackQuality('auto'); } catch (e) {}
                          }
                        }
                      }
                    } else {
                      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
                      var hadAudioOnly = !!window.__lowkeyWasAudioOnly;
                      window.__lowkeyWasAudioOnly = false;
                      scheduleHdUpgrade(hadAudioOnly);
                    }
                  } catch (e) {}
                };
                applyAudioOnlyMode();

                window.__lowkeySetAudioOnly = function(audioOnly) {
                  window.__lowkeyAudioOnly = !!audioOnly;
                  applyAudioOnlyMode();
                };

                window.__lowkeySetDataSaver = function(enabled) {
                  window.__lowkeyDataSaver = !!enabled;
                  if (window.__lowkeyAudioOnly) applyAudioOnlyMode();
                };

                window.__lowkeyTargetVolume = $volClamped;
                if (typeof window.__lowkeyDuckFactor !== 'number') {
                  window.__lowkeyDuckFactor = 1.0;
                }
                if (typeof window.__lowkeySkipSegments === 'undefined') {
                  window.__lowkeySkipSegments = [];
                }
                var wasPrewarming = !!window.__lowkeyPrewarming;
                window.__lowkeyPrewarming = ${startPaused};
                if (${startPaused}) {
                  window.__lowkeyWantPlay = false;
                } else if (typeof window.__lowkeyWantPlay !== 'boolean' || wasPrewarming) {
                  window.__lowkeyWantPlay = true;
                }

                if (typeof window.__lowkeyRampVolume !== 'function') {
                  window.__lowkeyRampVolume = function(videoEl, mpEl, targetVol, rampMs) {
                    try {
                      var tv = Math.max(0, Math.min(1, Number(targetVol)));
                      var wantMute = (tv <= 0.01);
                      if (window.__lowkeyRampTimer) {
                        clearTimeout(window.__lowkeyRampTimer);
                        window.__lowkeyRampTimer = null;
                      }
                      if (wantMute || !videoEl || rampMs <= 0) {
                        window.__lowkeyRamping = false;
                        if (videoEl) {
                          videoEl.muted = wantMute;
                          if (!wantMute) videoEl.volume = tv;
                        }
                        if (mpEl) {
                          if (wantMute && typeof mpEl.mute === 'function') mpEl.mute();
                          else if (!wantMute && typeof mpEl.unMute === 'function') mpEl.unMute();
                          if (typeof mpEl.setVolume === 'function') mpEl.setVolume(Math.round(tv * 100));
                        }
                        return;
                      }
                      var startVol = videoEl.muted ? 0.02 : Math.max(0.02, Math.min(1, Number(videoEl.volume || 0.02)));
                      if (Math.abs(tv - startVol) < 0.03) {
                        window.__lowkeyRamping = false;
                        videoEl.muted = false;
                        videoEl.volume = tv;
                        if (mpEl) {
                          if (typeof mpEl.unMute === 'function') mpEl.unMute();
                          if (typeof mpEl.setVolume === 'function') mpEl.setVolume(Math.round(tv * 100));
                        }
                        return;
                      }
                      window.__lowkeyRamping = true;
                      videoEl.volume = startVol;
                      videoEl.muted = false;
                      if (mpEl && typeof mpEl.unMute === 'function') mpEl.unMute();
                      var steps = 4;
                      var delay = Math.max(6, Math.round((rampMs || 32) / steps));
                      var step = 0;
                      var tick = function() {
                        step += 1;
                        var frac = Math.min(1, step / steps);
                        var nextV = Math.max(0, Math.min(1, startVol + (tv - startVol) * frac));
                        try {
                          if (videoEl) videoEl.volume = nextV;
                          if (mpEl && typeof mpEl.setVolume === 'function') mpEl.setVolume(Math.round(nextV * 100));
                        } catch (e) {}
                        if (step < steps) {
                          window.__lowkeyRampTimer = setTimeout(tick, delay);
                        } else {
                          window.__lowkeyRampTimer = null;
                          window.__lowkeyRamping = false;
                        }
                      };
                      window.__lowkeyRampTimer = setTimeout(tick, delay);
                    } catch (e) {
                      window.__lowkeyRamping = false;
                    }
                  };
                }

                window.__lowkeySetSkipSegments = function(segments) {
                  window.__lowkeySkipSegments = Array.isArray(segments) ? segments : [];
                  window.__lowkeyLastSkippedEnd = -1;
                };

                if (typeof window.__lowkeyGetTargetVolume !== 'function') {
                  window.__lowkeyGetTargetVolume = function() {
                    var raw = window.__lowkeyTargetVolume;
                    return (typeof raw === 'number' && isFinite(raw)) ? Math.max(0, Math.min(1, raw)) : 0.85;
                  };
                }
                if (typeof window.__lowkeyGetDuckFactor !== 'function') {
                  window.__lowkeyGetDuckFactor = function() {
                    var raw = window.__lowkeyDuckFactor;
                    return (typeof raw === 'number' && isFinite(raw)) ? Math.max(0.05, Math.min(1, raw)) : 1.0;
                  };
                }
                window.__lowkeySetPrewarming = function(prewarm) {
                  if (window.__lowkeyRampTimer) {
                    clearTimeout(window.__lowkeyRampTimer);
                    window.__lowkeyRampTimer = null;
                  }
                  window.__lowkeyRamping = false;
                  window.__lowkeyPrewarming = !!prewarm;
                  window.__lowkeyPreCueing = false;
                  var mp = document.getElementById('movie_player');
                  var v = document.querySelector('video.html5-main-video');
                  if (window.__lowkeyPrewarming) {
                    window.__lowkeyWantPlay = false;
                    window.__lowkeyPreCueDone = false;
                    if (v) { v.muted = true; v.pause(); }
                    if (mp) {
                      if (typeof mp.mute === 'function') mp.mute();
                      if (typeof mp.pauseVideo === 'function') mp.pauseVideo();
                    }
                  } else {
                    window.__lowkeyPreCueDone = false;
                    window.__lowkeyFadeInDone = false;
                    window.__lowkeyLastEndedKey = '';
                    window.__lowkeyEndEmittedAt = 0;
                    if (v) {
                      v.muted = (window.__lowkeyGetTargetVolume() <= 0.01);
                      if (!v.muted && v.volume > 0.05) v.volume = 0.02;
                    }
                  }
                };

                window.__lowkeyFadeOutAndPause = function(fadeMs) {
                  try {
                    window.__lowkeyPrewarming = true;
                    window.__lowkeyPreCueing = false;
                    window.__lowkeyPreCueDone = false;
                    window.__lowkeyWantPlay = false;
                    if (window.__lowkeyRampTimer) {
                      clearTimeout(window.__lowkeyRampTimer);
                      window.__lowkeyRampTimer = null;
                    }
                    window.__lowkeyRamping = false;
                    var mp = document.getElementById('movie_player');
                    var v = document.querySelector('video.html5-main-video');
                    var rawVol = (v && isFinite(v.volume)) ? Number(v.volume) : 0.5;
                    var startVol = Math.max(0, Math.min(1, rawVol));
                    if (!v || v.paused || v.muted || startVol <= 0.01 || (fadeMs || 0) <= 0) {
                      if (v) { v.muted = true; v.pause(); }
                      if (mp) {
                        if (typeof mp.mute === 'function') mp.mute();
                        if (typeof mp.pauseVideo === 'function') mp.pauseVideo();
                      }
                      return;
                    }
                    var steps = 5;
                    var delay = Math.max(12, Math.round((fadeMs || 180) / steps));
                    var step = 0;
                    var tickOut = function() {
                      if (!window.__lowkeyPrewarming) {
                        window.__lowkeyRampTimer = null;
                        return;
                      }
                      step += 1;
                      var frac = Math.max(0, 1 - (step / steps));
                      var nextV = startVol * frac;
                      try {
                        v.volume = nextV;
                        if (mp && typeof mp.setVolume === 'function') mp.setVolume(Math.round(nextV * 100));
                      } catch (e) {}
                      if (step < steps) {
                        window.__lowkeyRampTimer = setTimeout(tickOut, delay);
                      } else {
                        window.__lowkeyRampTimer = null;
                        if (!window.__lowkeyPrewarming) return;
                        try {
                          v.muted = true;
                          v.pause();
                          if (mp) {
                            if (typeof mp.mute === 'function') mp.mute();
                            if (typeof mp.pauseVideo === 'function') mp.pauseVideo();
                          }
                        } catch (e) {}
                      }
                    };
                    window.__lowkeyRampTimer = setTimeout(tickOut, delay);
                  } catch (e) {}
                };

                window.__lowkeyResetEnded = function() {
                  window.__lowkeyLastEndedKey = '';
                  window.__lowkeyEndEmittedAt = 0;
                  window.__lowkeyRestartGraceUntil = Date.now() + 1800;
                  window.__lowkeyFadeInDone = false;
                };

                window.__lowkeyPreCueShadow = function() {
                  try {
                    if (!window.__lowkeyPrewarming || window.__lowkeyPreCueDone) return;
                    var mp = document.getElementById('movie_player');
                    var v = document.querySelector('video.html5-main-video');
                    if (!v) return;
                    window.__lowkeyPreCueDone = true;
                    window.__lowkeyPreCueing = true;
                    v.muted = true;
                    v.volume = 0;
                    if (mp && typeof mp.mute === 'function') mp.mute();
                    var finishCue = function() {
                      window.__lowkeyPreCueing = false;
                      if (!window.__lowkeyPrewarming) return;
                      try {
                        if (mp && typeof mp.pauseVideo === 'function') mp.pauseVideo();
                        v.pause();
                        if (mp && typeof mp.seekTo === 'function') mp.seekTo(0, true);
                        if (isFinite(v.duration) && v.duration > 0) v.currentTime = 0;
                      } catch (e) {}
                    };
                    var cueTimer = setTimeout(finishCue, 1100);
                    var onCueTime = function() {
                      if (!window.__lowkeyPrewarming || !window.__lowkeyPreCueing) {
                        v.removeEventListener('timeupdate', onCueTime);
                        clearTimeout(cueTimer);
                        return;
                      }
                      var p = document.querySelector('.html5-video-player');
                      var isAd = !!(p && (p.classList.contains('ad-showing') || p.classList.contains('ad-interrupting')));
                      if (isAd) {
                        if (!v.muted) v.muted = true;
                        return;
                      }
                      if ((v.currentTime || 0) >= 0.35) {
                        v.removeEventListener('timeupdate', onCueTime);
                        clearTimeout(cueTimer);
                        finishCue();
                      }
                    };
                    v.addEventListener('timeupdate', onCueTime);
                    if (mp && typeof mp.playVideo === 'function') mp.playVideo();
                    if (typeof v.play === 'function') {
                      var pr = v.play();
                      if (pr && pr.catch) pr.catch(function(){});
                    }
                  } catch (e) {
                    window.__lowkeyPreCueing = false;
                  }
                };

                window.__lowkeySetDuckFactor = function(factor) {
                  var d = Math.max(0.05, Math.min(1, Number(factor) || 1.0));
                  window.__lowkeyDuckFactor = d;
                  if (window.__lowkeyPrewarming || window.__lowkeyAdActive) return;
                  var mp = document.getElementById('movie_player');
                  var v = document.querySelector('video.html5-main-video');
                  var tv = Math.max(0, Math.min(1, window.__lowkeyGetTargetVolume() * d));
                  window.__lowkeyRampVolume(v, mp, tv, 30);
                };

                window.__lowkeyControl = function(cmd, arg) {
                  try {
                    var mp = document.getElementById('movie_player');
                    var v = document.querySelector('video.html5-main-video');
                    if (cmd === 'play' || cmd === 'play_smooth') {
                      window.__lowkeyPrewarming = false;
                      window.__lowkeyPreCueing = false;
                      window.__lowkeyPreCueDone = false;
                      window.__lowkeyWantPlay = true;
                      window.__lowkeyLastEndedKey = '';
                      window.__lowkeyEndEmittedAt = 0;
                      var rampMs = (cmd === 'play_smooth') ? 220 : 28;
                      var effVol = Math.max(0, Math.min(1, window.__lowkeyGetTargetVolume() * window.__lowkeyGetDuckFactor()));
                      if (cmd === 'play_smooth') {
                        window.__lowkeyRestartGraceUntil = Date.now() + 1800;
                        if (v) {
                          v.muted = (effVol <= 0.01);
                          if (effVol > 0.05) v.volume = 0.02;
                        }
                      }
                      if (mp && typeof mp.playVideo === 'function') mp.playVideo();
                      if (v && typeof v.play === 'function') { var p = v.play(); if (p && p.catch) p.catch(function(){}); }
                      if (!window.__lowkeyAdActive) {
                        window.__lowkeyRampVolume(v, mp, effVol, rampMs);
                      }
                    } else if (cmd === 'pause') {
                      window.__lowkeyWantPlay = false;
                      if (mp && typeof mp.pauseVideo === 'function') mp.pauseVideo();
                      if (v && typeof v.pause === 'function') v.pause();
                    } else if (cmd === 'seek') {
                      var sec = Math.max(0, Number(arg) || 0);
                      if (sec <= 1) {
                        window.__lowkeyLastEndedKey = '';
                        window.__lowkeyEndEmittedAt = 0;
                        window.__lowkeyRestartGraceUntil = Date.now() + 1800;
                      }
                      if (mp && typeof mp.seekTo === 'function') mp.seekTo(sec, true);
                      if (v && isFinite(v.duration) && v.duration > 0) v.currentTime = Math.min(sec, v.duration);
                    } else if (cmd === 'volume') {
                      var vol = Math.max(0, Math.min(1, Number(arg) || 0));
                      window.__lowkeyTargetVolume = vol;
                      if (window.__lowkeyPrewarming || window.__lowkeyAdActive) return;
                      var eff = Math.max(0, Math.min(1, vol * (window.__lowkeyDuckFactor || 1.0)));
                      window.__lowkeyRampVolume(v, mp, eff, 28);
                    }
                  } catch (e) {}
                };

                if (!window.__lowkeyBridgeInstalled) {
                  window.__lowkeyBridgeInstalled = true;
                  window.__lowkeyLastEndedKey = '';
                  window.__lowkeyEndEmittedAt = 0;
                  var notifiedRestricted = false;
                  var emitEndedOnce = function(v, durVal) {
                    if (window.__lowkeyPrewarming) return;
                    var p = document.querySelector('.html5-video-player');
                    if (p && (p.classList.contains('ad-showing') || p.classList.contains('ad-interrupting'))) return;
                    var nowTs = Date.now();
                    if (nowTs - (window.__lowkeyEndEmittedAt || 0) < 1200) return;
                    var key = (v && v.src ? v.src : '') + '#' + Math.round(durVal || (v ? v.duration : 0) || 0);
                    if (window.__lowkeyLastEndedKey === key) return;
                    window.__lowkeyLastEndedKey = key;
                    window.__lowkeyEndEmittedAt = nowTs;
                    if (window.LowkeyBridge && window.LowkeyBridge.onEnded) window.LowkeyBridge.onEnded();
                  };
                  var checkSponsorSkip = function(v, mp, curSec, isAdSuppressing) {
                    if (isAdSuppressing || window.__lowkeyPrewarming || !window.__lowkeyWantPlay) return false;
                    var segs = window.__lowkeySkipSegments;
                    if (!segs || !segs.length) return false;
                    for (var si = 0; si < segs.length; si++) {
                      var s = segs[si];
                      if (!s || s.length < 2) continue;
                      var segStart = Number(s[0]);
                      var segEnd = Number(s[1]);
                      if (!isFinite(segStart) || !isFinite(segEnd) || segEnd <= segStart) continue;
                      if (curSec >= segStart && curSec < segEnd - 0.5 && window.__lowkeyLastSkippedEnd !== segEnd) {
                        window.__lowkeyLastSkippedEnd = segEnd;
                        try {
                          if (v) {
                            v.volume = 0.03;
                          }
                          if (mp && typeof mp.seekTo === 'function') {
                            mp.seekTo(segEnd, true);
                          } else if (v && isFinite(v.duration) && v.duration > segEnd) {
                            v.currentTime = segEnd;
                          }
                          var restoreVol = Math.max(0, Math.min(1, window.__lowkeyGetTargetVolume() * window.__lowkeyGetDuckFactor()));
                          window.__lowkeyRampVolume(v, mp, restoreVol, 30);
                        } catch (e) {}
                        return true;
                      }
                    }
                    return false;
                  };
                  var report = function() {
                    try {
                      ensureChromeHide();
                      if (window.__lowkeyAudioOnly && !document.getElementById('lowkey-audio-only-style')) {
                        applyAudioOnlyMode();
                      }
                      if (window.__lowkeyPrewarming) {
                        var pv = document.querySelector('video.html5-main-video');
                        var pmp = document.getElementById('movie_player');
                        if (pv) {
                          if (!pv.muted) pv.muted = true;
                          if (!pv.paused && !window.__lowkeyPreCueing) pv.pause();
                        }
                        if (pmp && typeof pmp.mute === 'function') pmp.mute();
                        return;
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
                          emitEndedOnce(v, v.duration || 0);
                        });
                        v.addEventListener('play', report);
                        v.addEventListener('playing', function() {
                          if (!window.__lowkeyPrewarming && !window.__lowkeyAdActive && !window.__lowkeyFadeInDone) {
                            window.__lowkeyFadeInDone = true;
                            var target = Math.max(0, Math.min(1, window.__lowkeyGetTargetVolume() * window.__lowkeyGetDuckFactor()));
                            if (target > 0.05 && v.volume > 0.1) {
                              v.volume = 0.05;
                              window.__lowkeyRampVolume(v, mp, target, 24);
                            }
                          }
                          report();
                        });
                        v.addEventListener('pause', report);
                        v.addEventListener('timeupdate', function() {
                          if (window.__lowkeyPrewarming || window.__lowkeyAdActive) return;
                          var tCur = isFinite(v.currentTime) ? v.currentTime : 0;
                          checkSponsorSkip(v, mp, tCur, false);
                        });
                      }
                      var adPlayer = document.querySelector('.html5-video-player');
                      var isAdShowing = !!(adPlayer && (adPlayer.classList.contains('ad-showing') || adPlayer.classList.contains('ad-interrupting')));
                      var isAdSuppressing = isAdShowing || !!window.__lowkeyAdActive || !!window.__lowkeyMutedByAd;
                      if (isAdSuppressing) {
                        if (!v.muted) v.muted = true;
                        return;
                      }
                      if (!window.__lowkeyRamping && typeof window.__lowkeyTargetVolume === 'number') {
                        var tv = Math.max(0, Math.min(1, window.__lowkeyTargetVolume * (window.__lowkeyDuckFactor || 1.0)));
                        var wantMute = (tv <= 0.01);
                        if (v.muted !== wantMute) v.muted = wantMute;
                        if (!wantMute && Math.abs(v.volume - tv) > 0.04) v.volume = tv;
                      }
                      var cur = isFinite(v.currentTime) ? v.currentTime : (mp && mp.getCurrentTime ? mp.getCurrentTime() : 0);
                      checkSponsorSkip(v, mp, cur || 0, isAdSuppressing);
                      var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : (mp && mp.getDuration ? mp.getDuration() : 0);
                      var playing = !v.paused && !v.ended;
                      if (playing) {
                        window.__lowkeyLastPlayingAt = Date.now();
                      }
                      var ytPlayerState = (mp && typeof mp.getPlayerState === 'function') ? mp.getPlayerState() : -1;
                      var nowMs = Date.now();
                      if (dur > 10 && cur < dur - 2.0 && (window.__lowkeyRestartGraceUntil || 0) > 0 && !v.paused && ytPlayerState !== 0) {
                        window.__lowkeyRestartGraceUntil = 0;
                      }
                      var inRestartGrace = nowMs < (window.__lowkeyRestartGraceUntil || 0);
                      var reachedTrackEnd = (
                        !inRestartGrace && (
                          v.ended === true ||
                          ytPlayerState === 0 ||
                          (dur > 10 && cur >= dur - 0.65 && (v.paused || ytPlayerState === 0 || ytPlayerState === 2))
                        )
                      );
                      if (reachedTrackEnd && window.__lowkeyWantPlay && !isAdSuppressing) {
                        emitEndedOnce(v, dur);
                        return;
                      }
                      var isBufferingOrPlaying = (ytPlayerState === 1 || ytPlayerState === 3);
                      if (!playing && !v.ended && ytPlayerState !== 0 && window.__lowkeyWantPlay && !isBufferingOrPlaying && v.readyState >= 2 && (nowMs - (window.__lowkeyLastAutoResumeAt || 0) >= 1200)) {
                        window.__lowkeyLastAutoResumeAt = nowMs;
                        if (mp && typeof mp.playVideo === 'function') {
                          mp.playVideo();
                        } else if (v.paused) {
                          var playRes = v.play();
                          if (playRes && playRes.catch) playRes.catch(function(){});
                        }
                      }
                      if (!window.__lowkeyWantPlay && playing) {
                        if (mp && mp.pauseVideo) mp.pauseVideo();
                        v.pause();
                        playing = false;
                      }
                      var recentlyPlaying = (Date.now() - (window.__lowkeyLastPlayingAt || 0)) < 700;
                      var effectivePlaying = playing || (!v.ended && !!window.__lowkeyWantPlay && (recentlyPlaying || v.readyState < 3));
                      var r = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
                      if (window.LowkeyBridge && window.LowkeyBridge.onProgress) {
                        window.LowkeyBridge.onProgress(
                          Math.max(0, cur || 0),
                          Math.max(0, dur || 0),
                          effectivePlaying,
                          v.videoWidth || 0,
                          v.videoHeight || 0,
                          Math.round(r.width || 0),
                          Math.round(r.height || 0)
                        );
                      }
                    } catch (e) {}
                  };
                  setInterval(report, 220);
                  report();
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
