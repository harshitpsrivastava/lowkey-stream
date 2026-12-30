package com.lowkey.music

import com.lowkey.music.data.CandidateBucket
import com.lowkey.music.data.ListenEventKind
import com.lowkey.music.data.OnDeviceTasteEngine
import com.lowkey.music.data.SpotubeRepository
import com.lowkey.music.data.TasteCandidate
import com.lowkey.music.data.TasteSnapshot
import com.lowkey.music.model.GreetingMode
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.YouTubeItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceTasteEngineTest {

    private fun yt(id: String, title: String, channel: String, duration: String = "3:40"): UnifiedSearchEntry.Video =
        UnifiedSearchEntry.Video(
            YouTubeItem(
                videoId = id,
                title = title,
                channelTitle = channel,
                duration = duration,
                thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                sourceUrl = "https://www.youtube.com/watch?v=$id"
            )
        )

    private fun audio(id: String, title: String, artist: String, isPreview: Boolean = false): UnifiedSearchEntry.Audio =
        UnifiedSearchEntry.Audio(
            TrackItem(
                id = id,
                title = title,
                artist = artist,
                streamUrl = "https://discoveryprovider.audius.co/v1/tracks/$id/stream",
                provider = "Audius",
                providerId = "audius",
                isPreviewOnly = isPreview
            )
        )

    @Test
    fun innertubeRadioAndDeezerParsersWorkWithoutNetwork() {
        val html = """<script>ytcfg.set({"INNERTUBE_API_KEY":"AIzaSyTestPublicKey123"});</script>"""
        assertEquals("AIzaSyTestPublicKey123", SpotubeRepository.parseInnertubeApiKey(html))

        val nextJson = JSONObject(
            """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "playlist": {
                    "playlist": {
                      "contents": [
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "seed1234567",
                            "title": { "simpleText": "Seed Track" },
                            "longBylineText": { "runs": [{"text": "Artist Zero"}] },
                            "lengthText": { "simpleText": "3:15" }
                          }
                        },
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "next1234567",
                            "title": { "runs": [{"text": "Co-Watched Hit"}] },
                            "shortBylineText": { "runs": [{"text": "Arijit Singh"}] },
                            "lengthText": { "simpleText": "4:02" }
                          }
                        }
                      ]
                    }
                  },
                  "secondaryResults": {
                    "secondaryResults": {
                      "results": [
                        {
                          "compactVideoRenderer": {
                            "videoId": "comp1234567",
                            "title": { "simpleText": "Related Track Two" },
                            "longBylineText": { "simpleText": "Pritam" },
                            "lengthText": { "simpleText": "3:48" }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )
        val parsed = SpotubeRepository.parseInnertubeRadioRenderers(nextJson, seedVideoId = "seed1234567", limit = 10)
        assertEquals(2, parsed.size)
        assertEquals("next1234567", parsed[0].videoId)
        assertEquals("Arijit Singh", parsed[0].channelTitle)
        assertEquals("4:02", parsed[0].duration)
        assertEquals("comp1234567", parsed[1].videoId)

        assertEquals("Arijit Singh", SpotubeRepository.cleanArtistSeed("Arijit Singh - Topic feat. Shilpa Rao"))
        val deezerJson = """{"data":[{"id":1,"name":"Arijit Singh"},{"id":2,"name":"Jubin Nautiyal"},{"id":3,"name":"Atif Aslam"}]}"""
        val related = SpotubeRepository.parseDeezerRelatedArtistNames(deezerJson, excludeName = "Arijit Singh", limit = 4)
        assertEquals(listOf("Jubin Nautiyal", "Atif Aslam"), related)
    }

    @Test
    fun extractsTrueArtistFromLabelUploadsAndClassifiesDwell() {
        val labelUpload = yt("vid11111111", "Arijit Singh - Kesariya (Official Audio)", "Sony Music India")
        val (artistKey, artistDisplay) = OnDeviceTasteEngine.extractArtistIdentity(labelUpload)
        assertEquals("arijit singh", artistKey)
        assertEquals("Arijit Singh", artistDisplay)

        // Real-world Bollywood pipe-delimited upload must NOT confuse song title ("Kesariya") with artist!
        val pipeCreditUpload = yt(
            "BddP6PYo2gs",
            "Kesariya - Brahmāstra | Ranbir Kapoor, Alia Bhatt | Pritam | Arijit Singh | Amitabh Bhattacharya| 4K",
            "Sony Music India"
        )
        val (pipeKey, pipeDisplay) = OnDeviceTasteEngine.extractArtistIdentity(pipeCreditUpload)
        assertFalse("Should not mistake song title for artist: $pipeKey", pipeKey.contains("kesariya"))
        assertEquals("Amitabh Bhattacharya", pipeDisplay)

        // Non-Latin titles and channels (Devanagari + combining marks / Hangul) preserve readable keys
        val hindiUpload = yt("hi123456789", "तुम से ही पूरा गाना", "अरिजीत सिंह")
        assertEquals("तुम से ही पूरा गाना", OnDeviceTasteEngine.normalizeSongTitle(hindiUpload.video.title))
        assertEquals("अरिजीत सिंह", OnDeviceTasteEngine.extractArtistIdentity(hindiUpload).first)
        val koreanUpload = yt("ko123456789", "뱁새", "1theK (원더케이)")
        assertEquals("뱁새", OnDeviceTasteEngine.normalizeSongTitle(koreanUpload.video.title))
        assertEquals("1thek", OnDeviceTasteEngine.extractArtistIdentity(koreanUpload).first)

        assertEquals(ListenEventKind.EARLY_SKIP, OnDeviceTasteEngine.classifyDwellEvent(12_000L, 210_000L, isNaturalEnd = false))
        assertEquals(ListenEventKind.PARTIAL_LISTEN, OnDeviceTasteEngine.classifyDwellEvent(80_000L, 210_000L, isNaturalEnd = false))
        assertEquals(ListenEventKind.COMPLETED, OnDeviceTasteEngine.classifyDwellEvent(170_000L, 210_000L, isNaturalEnd = false))
        assertEquals(ListenEventKind.COMPLETED, OnDeviceTasteEngine.classifyDwellEvent(5_000L, 210_000L, isNaturalEnd = true))
    }

    @Test
    fun stage2ScoringFavorsAffinityAndTimeModeAndPenalizesSkipsAndCooldown() {
        val now = 1_750_000_000_000L
        val favNightTrack = yt("fav00000001", "Tum Hi Ho", "Arijit Singh")
        val skippedTrack = yt("skip0000002", "Loud Skip Track", "Random DJ")
        val sameArtistFresh = yt("fresh000003", "Channa Mereya", "Arijit Singh")
        val gaplessTrack = audio("aud-99", "Midnight City Open", "M83")

        var snap = TasteSnapshot()
        snap = OnDeviceTasteEngine.recordSignal(snap, favNightTrack, ListenEventKind.COMPLETED, GreetingMode.NIGHT, now - 48L * 3600_000L)
        snap = OnDeviceTasteEngine.recordSignal(snap, skippedTrack, ListenEventKind.EARLY_SKIP, GreetingMode.NIGHT, now - 3600_000L)

        // Persist round-trip check
        val reloaded = TasteSnapshot.fromJson(snap.toJson())
        assertEquals(snap.trackSignals.size, reloaded.trackSignals.size)
        assertEquals(snap.artistAffinities.size, reloaded.artistAffinities.size)

        val candidates = listOf(
            TasteCandidate(skippedTrack, CandidateBucket.REGION_MOOD),
            TasteCandidate(sameArtistFresh, CandidateBucket.RADIO_MIX),
            TasteCandidate(gaplessTrack, CandidateBucket.RELATED_DISCOVERY)
        )
        val scored = OnDeviceTasteEngine.scoreCandidates(
            snapshot = reloaded,
            candidates = candidates,
            mode = GreetingMode.NIGHT,
            preferOpenAudioGapless = true,
            nowMs = now
        )
        assertEquals("yt:fresh000003", OnDeviceTasteEngine.entryTrackId(scored.first().candidate.entry))
        assertEquals("yt:skip0000002", OnDeviceTasteEngine.entryTrackId(scored.last().candidate.entry))
        assertTrue(scored.first().score > scored[1].score)
        assertTrue(scored[1].score > scored.last().score)

        // Recent 10-minute cooldown pushes even favorite track down below unplayed tracks
        snap = OnDeviceTasteEngine.recordSignal(snap, favNightTrack, ListenEventKind.COMPLETED, GreetingMode.NIGHT, now - 10 * 60_000L)
        val afterCooldown = OnDeviceTasteEngine.scoreCandidates(
            snapshot = snap,
            candidates = listOf(
                TasteCandidate(favNightTrack, CandidateBucket.FAMILIAR),
                TasteCandidate(sameArtistFresh, CandidateBucket.RADIO_MIX)
            ),
            mode = GreetingMode.NIGHT,
            nowMs = now
        )
        assertEquals("yt:fresh000003", OnDeviceTasteEngine.entryTrackId(afterCooldown.first().candidate.entry))
    }

    @Test
    fun stage3EnforcesTitleDedupArtistSpacingAndDiscoveryRatioAndAdaptsOnSkips() {
        val now = 1_750_000_000_000L
        val raw = listOf(
            // Duplicate title variant (same song, different videoId)
            TasteCandidate(yt("a1000000001", "Kesariya (Official Video)", "Arijit Singh"), CandidateBucket.FAMILIAR),
            TasteCandidate(yt("a1dup000002", "Kesariya (Lyrics)", "Arijit Singh"), CandidateBucket.FAMILIAR),
            // Same artist stacked multiple times
            TasteCandidate(yt("a2000000003", "Tum Hi Ho", "Arijit Singh"), CandidateBucket.FAMILIAR),
            TasteCandidate(yt("a3000000004", "Shayad", "Arijit Singh"), CandidateBucket.FAMILIAR),
            TasteCandidate(yt("a4000000005", "Khairiyat", "Arijit Singh"), CandidateBucket.RADIO_MIX),
            TasteCandidate(yt("b1000000006", "Tera Ban Jaunga", "Akhil Sachdeva"), CandidateBucket.RADIO_MIX),
            TasteCandidate(yt("c1000000007", "Pehle Bhi Main", "Vishal Mishra"), CandidateBucket.RADIO_MIX),
            TasteCandidate(yt("d1000000008", "Raataan Lambiyan", "Jubin Nautiyal"), CandidateBucket.RELATED_DISCOVERY),
            TasteCandidate(yt("e1000000009", "Dil Diyan Gallan", "Atif Aslam"), CandidateBucket.RELATED_DISCOVERY),
            TasteCandidate(yt("f1000000010", "Qaafirana", "Amit Trivedi"), CandidateBucket.REGION_MOOD)
        )
        var snap = TasteSnapshot()
        snap = OnDeviceTasteEngine.recordSignal(snap, raw[0].entry, ListenEventKind.COMPLETED, GreetingMode.EVENING, now)
        snap = OnDeviceTasteEngine.recordSignal(snap, raw[2].entry, ListenEventKind.COMPLETED, GreetingMode.EVENING, now)

        val scored = OnDeviceTasteEngine.scoreCandidates(snap, raw, GreetingMode.EVENING, nowMs = now)
        val sequenced = OnDeviceTasteEngine.sequenceCandidates(scored, targetSize = 9, minArtistGap = 3)

        // Duplicate Kesariya should be removed
        assertEquals(9, sequenced.size)
        val kesariyaCount = sequenced.count {
            (it as UnifiedSearchEntry.Video).video.title.contains("Kesariya", ignoreCase = true)
        }
        assertEquals(1, kesariyaCount)

        // First 4 tracks must never repeat Arijit Singh back-to-back because other artists are available
        val firstThreeArtists = sequenced.take(3).map { OnDeviceTasteEngine.extractArtistIdentity(it).first }
        assertEquals(3, firstThreeArtists.distinct().size)

        // Discovery track from RELATED_DISCOVERY appears near slot 3 (index 2)
        val firstThreeIds = sequenced.take(3).map { OnDeviceTasteEngine.entryTrackId(it) }
        assertTrue(firstThreeIds.any { it == "yt:d1000000008" || it == "yt:e1000000009" })

        // Repeated early skip demotes remaining Arijit Singh tracks in tail
        val adapted = OnDeviceTasteEngine.adaptQueueOnRepeatedSkip(
            queue = sequenced,
            currentIndex = 0,
            skippedArtistKeys = setOf("arijit singh")
        )
        val tail = adapted.drop(1)
        val lastIdxArijit = tail.indexOfLast { OnDeviceTasteEngine.extractArtistIdentity(it).first == "arijit singh" }
        val firstNonArijitAfter = tail.indexOfFirst { OnDeviceTasteEngine.extractArtistIdentity(it).first != "arijit singh" }
        assertNotEquals(-1, lastIdxArijit)
        assertTrue(firstNonArijitAfter < lastIdxArijit)
        assertEquals(sequenced.first(), adapted.first())
    }

    @Test
    fun searchMixExcludesSameSongVariantsAndMixesMovieRelatedAndOpenAudio() {
        val clicked = yt(
            "W1S9AbHpWFY",
            "Kesariya (Lyrics) Full Song - Brahmastra | Arijit Singh | Kesariya Tera Ishq Hai Piya",
            "7clouds"
        )
        assertEquals("Kesariya", OnDeviceTasteEngine.cleanDisplaySongName(clicked.video.title))
        assertEquals(
            "Brahmastra",
            OnDeviceTasteEngine.extractAlbumOrMovieFromTitle(clicked.video.title, "Kesariya", "Arijit Singh")
        )
        assertEquals(
            "Brahmāstra",
            OnDeviceTasteEngine.cleanMovieOrAlbumName("Brahmāstra (Original Motion Picture Soundtrack)", "Kesariya")
        )
        assertEquals("", OnDeviceTasteEngine.cleanMovieOrAlbumName("Kesariya - Single", "Kesariya"))
        assertEquals("", OnDeviceTasteEngine.cleanMovieOrAlbumName("Audius", "Kesariya"))

        // Homogeneous variants must all be excluded
        assertTrue(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Kesariya - Film Version | Brahmāstra", "Arijit Singh", "kesariya"))
        assertTrue(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Kesariya (Dance Mix) - Brahmāstra | Amitabh B", "Arijit Singh", "kesariya"))
        assertTrue(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Kesariya 8K/4K Music Video | Arijit Singh", "Arijit Singh", "kesariya"))
        assertTrue(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Kesariya - Brahmāstra (Karaoke Version)", "Arijit Singh", "kesariya"))
        assertTrue(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Arijit Singh - Kesariya (Acoustic)", "7clouds", "kesariya"))
        assertTrue(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Kesariya Tera Ishq Hai Piya (Lyrics)", "Arijit Singh", "kesariya"))

        // Distinct songs from the same movie or other albums must NOT be excluded
        assertFalse(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Deva Deva (From \"Brahmāstra\")", "Arijit Singh", "kesariya"))
        assertFalse(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Rasiya - Brahmāstra | Pritam | Shreya Ghoshal", "Arijit Singh", "kesariya"))
        assertFalse(OnDeviceTasteEngine.isSameSongVariant(clicked.video.title, "Tum Hi Ho Bandhu", "Neeraj Shridhar", "Tum Hi Ho"))

        val sameAlbum = listOf(
            yt("dup00000001", "Kesariya - Brahmāstra | Ranbir Kapoor | 4K", "Sony Music India"),
            yt("mov00000002", "Deva Deva - Brahmāstra | Arijit Singh, Jonita Gandhi", "Sony Music India"),
            yt("mov00000003", "Rasiya - Brahmāstra | Shreya Ghoshal", "Sony Music India"),
            yt("mov00000004", "Dance Ka Bhoot - Brahmāstra | Pritam | Nakash Aziz", "Sony Music India")
        )
        val radio = listOf(
            yt("dup00000005", "Kesariya (Dance Mix) - Brahmāstra", "Sony Music India"),
            yt("rad00000006", "Raataan Lambiyan - Shershaah | Jubin Nautiyal", "Jubin Nautiyal"),
            yt("rad00000007", "Hawayein - Jab Harry Met Sejal | Arijit Singh", "Pritam")
        )
        val related = listOf(
            yt("rel00000008", "Dil Diyan Gallan - Tiger Zinda Hai", "Atif Aslam"),
            yt("rel00000009", "Chale Aana - De De Pyaar De", "Armaan Malik")
        )
        val genre = listOf(
            yt("gen00000010", "Apna Bana Le - Bhediya", "Sachin-Jigar")
        )
        val openAudio = listOf(
            audio("aud-dup", "Kesariya (Lofi Mix)", "Indie"),
            audio("aud-1", "Midnight Sukoon", "Anuv Jain")
        )

        val tail = OnDeviceTasteEngine.composeSearchMixQueueTail(
            clickedEntry = clicked,
            snapshot = TasteSnapshot(),
            seedTitle = clicked.video.title,
            seedArtist = "Arijit Singh",
            searchQuery = "kesariya",
            sameAlbumEntries = sameAlbum,
            radioEntries = radio,
            relatedArtistEntries = related,
            genreMoodEntries = genre,
            openAudioEntries = openAudio,
            targetTailSize = 12
        )

        assertTrue("Mix tail must not be empty", tail.isNotEmpty())
        assertTrue(
            "No homogeneous Kesariya variant may appear in tail",
            tail.none { OnDeviceTasteEngine.entryTitle(it).contains("Kesariya", ignoreCase = true) }
        )
        val ids = tail.map { OnDeviceTasteEngine.entryTrackId(it) }.toSet()
        assertTrue("Same movie track Deva Deva should be mixed in", "yt:mov00000002" in ids)
        assertTrue("Same movie track Rasiya should be mixed in", "yt:mov00000003" in ids)
        assertTrue("Related artist track should be mixed in", "yt:rel00000008" in ids || "yt:rad00000006" in ids)
        assertTrue("Open audio mixture track should be included", "aud-1" in ids)
    }
}
