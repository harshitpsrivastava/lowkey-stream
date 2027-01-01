import http.server
import json
import os
import sys
import tempfile
import threading
import unittest
import urllib.request

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

import server  # noqa: E402


class LowkeyServerTestCase(unittest.TestCase):
    def setUp(self):
        self._temp_dir = tempfile.TemporaryDirectory()
        self._orig_db_path = server.DB_PATH
        self._orig_db_init = server._DB_INITIALIZED
        server.DB_PATH = os.path.join(self._temp_dir.name, "test_lowkey.db")
        server._DB_INITIALIZED = False
        server.YT_EMBED_CACHE.clear()
        server.YT_SEARCH_CACHE.clear()
        with server.DB_LOCK:
            conn = server.ensure_db()
            conn.close()

    def tearDown(self):
        server.DB_PATH = self._orig_db_path
        server._DB_INITIALIZED = self._orig_db_init
        server.YT_EMBED_CACHE.clear()
        server.YT_SEARCH_CACHE.clear()
        self._temp_dir.cleanup()

    def test_classify_genre_mood(self):
        genre, mood, matched = server.classify_genre_mood("hindi bollywood arijit romantic")
        self.assertEqual(genre, "Hindi & Bollywood")
        self.assertEqual(mood, "Romantic")
        self.assertTrue(matched)

        lofi_genre, _, lofi_matched = server.classify_genre_mood("2000s lofi chill study beats")
        self.assertEqual(lofi_genre, "Lo-Fi & Chill")
        self.assertTrue(lofi_matched)

    def test_region_isolation_in_recommendations(self):
        server.save_custom_prefs({
            "location": "IN",
            "regionalStyles": ["Bollywood", "Tollywood"],
            "eraStyle": "2000s",
            "selectedGenres": ["Hindi & Bollywood"],
            "selectedMoods": ["Romantic"],
            "extraKeywords": ["2000s love songs"],
        })
        server.record_search_event("kesariya bollywood", event_type="search")
        server.record_search_event("california pop rock", event_type="search")

        recs = server.build_recommendations()
        self.assertTrue(len(recs["playlists"]) >= 3)
        primary = recs["playlists"][0]
        self.assertEqual(primary["location"], "IN")
        self.assertEqual(primary["eraStyle"], "2000s")
        # Non-Indian queries must not leak into strict India seed queries
        joined_seeds = " | ".join(primary["seedQueries"]).lower()
        self.assertNotIn("california", joined_seeds)
        self.assertTrue(any(term in joined_seeds for term in ("bollywood", "tollywood", "2000s")))

    def test_youtube_embed_cache_persistence(self):
        server._persist_youtube_embed_rows([
            ("dQw4w9WgXcQ", "http://127.0.0.1:8000", 1, int(server.time.time())),
            ("blocked1234", "http://127.0.0.1:8000", 0, int(server.time.time())),
        ])
        server.YT_EMBED_CACHE.clear()
        server._DB_INITIALIZED = False
        with server.DB_LOCK:
            conn = server.ensure_db()
            conn.close()
        self.assertTrue(server.get_cached_youtube_embeddable("dQw4w9WgXcQ", "http://127.0.0.1:8000"))
        self.assertFalse(server.get_cached_youtube_embeddable("blocked1234", "http://127.0.0.1:8000"))

    def test_http_endpoints_smoke(self):
        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), server.LowkeyHandler)
        port = httpd.server_address[1]
        thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        thread.start()
        try:
            with urllib.request.urlopen(f"http://127.0.0.1:{port}/api/health", timeout=3) as resp:
                self.assertEqual(resp.status, 200)
                self.assertTrue(json.loads(resp.read())["ok"])

            req = urllib.request.Request(
                f"http://127.0.0.1:{port}/api/search-history",
                data=json.dumps({"query": "romantic movies", "eventType": "search"}).encode("utf-8"),
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=3) as resp:
                self.assertEqual(resp.status, 200)

            with urllib.request.urlopen(f"http://127.0.0.1:{port}/api/recommendations", timeout=3) as resp:
                data = json.loads(resp.read())
                self.assertIn("playlists", data)
                self.assertTrue(data["hasHistory"])

            profile_req = urllib.request.Request(
                f"http://127.0.0.1:{port}/api/profile",
                data=json.dumps({"username": "Sam"}).encode("utf-8"),
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            with urllib.request.urlopen(profile_req, timeout=3) as resp:
                saved_profile = json.loads(resp.read())
                self.assertTrue(saved_profile["ok"])
                self.assertEqual(saved_profile["username"], "Sam")

            with urllib.request.urlopen(f"http://127.0.0.1:{port}/api/profile", timeout=3) as resp:
                loaded_profile = json.loads(resp.read())
                self.assertEqual(loaded_profile["username"], "Sam")

            del_req = urllib.request.Request(f"http://127.0.0.1:{port}/api/search-history", method="DELETE")
            with urllib.request.urlopen(del_req, timeout=3) as resp:
                self.assertEqual(resp.status, 200)
        finally:
            httpd.shutdown()
            httpd.server_close()

    def test_youtube_music_filter_keeps_songs_albums_playlists_and_excludes_noise(self):
        # Songs, albums, playlists pass
        self.assertTrue(server.is_music_youtube_candidate(
            title="Kesariya - Brahmastra | 4K",
            channel_title="Sony Music India",
            duration="2:53",
            nav_url="/watch?v=BddP6PYo2gs&list=RDBddP6PYo2gs",
        ))
        self.assertTrue(server.is_music_youtube_candidate(
            title="Dhoom Full Songs | Audio Jukebox",
            channel_title="YRF Music",
            duration="34:32",
            nav_url="/watch?v=dhoom123456&list=RDdhoom123456",
        ))
        self.assertTrue(server.is_music_youtube_candidate(
            title="2000s Bollywood Hits Playlist | Love Songs",
            channel_title="Tips Official",
            duration="1:27:47",
            nav_url="/watch?v=tips1234567&list=RDtips1234567",
        ))
        self.assertTrue(server.is_music_youtube_candidate(
            title="Mac Miller - Good News (Audio)",
            channel_title="Mac Miller",
            duration="5:43",
            nav_url="/watch?v=mac12345678&list=RDmac12345678",
            owner_badges=[{"metadataBadgeRenderer": {"style": "BADGE_STYLE_TYPE_VERIFIED_ARTIST"}}],
        ))

        # DIY, news, visual-only 4K/wallpaper, podcasts, and short clips fail
        self.assertFalse(server.is_music_youtube_candidate(
            title="5-Minute DIY Paper Craft Room Decor",
            channel_title="Craft Studio",
            duration="12:15",
            nav_url="/watch?v=diy12345678",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title="Today Breaking News Live Headlines",
            channel_title="Zee News",
            duration="18:40",
            nav_url="/watch?v=news1234567",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title="10 Hours Fantastic Views of Nature 4K with Relaxation Music",
            channel_title="PRIMAL EARTH",
            duration="10:12:19",
            nav_url="/watch?v=vis12345678&list=RDvis12345678",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title="3 Hour 4K Amazing Aerial Views of the Earth",
            channel_title="PRIMAL EARTH",
            duration="3:03:16",
            nav_url="/watch?v=aer12345678&list=RDaer12345678",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title="Abstract Liquid! 12 Hours 4K Satisfying Video",
            channel_title="Relaxation Time - 4K",
            duration="11:44:09",
            nav_url="/watch?v=liq12345678&list=RDliq12345678",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title="Song Highlight Clip #shorts",
            channel_title="Clips Hub",
            duration="0:29",
            nav_url="/shorts/shrt1234567",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title="Quick Verse Clip",
            channel_title="Artist Channel",
            duration="0:25",
            nav_url="/watch?v=shrt9876543&list=RDshrt9876543",
        ))
        self.assertFalse(server.is_music_youtube_candidate(
            title='Mac Miller - "Good News" TRACK REVIEW',
            channel_title="fantano",
            duration="5:57",
            nav_url="/watch?v=rev12345678",
        ))

    def test_youtube_search_endpoint_filters_non_music_results(self):
        from unittest import mock

        sample_data = {
            "contents": [
                {
                    "videoRenderer": {
                        "videoId": "song1234567",
                        "title": {"runs": [{"text": "Arijit Singh - Kesariya Official Audio"}]},
                        "ownerText": {"runs": [{"text": "Sony Music India"}]},
                        "lengthText": {"simpleText": "4:28"},
                        "navigationEndpoint": {"commandMetadata": {"webCommandMetadata": {"url": "/watch?v=song1234567&list=RDsong1234567"}}},
                    }
                },
                {
                    "videoRenderer": {
                        "videoId": "diy12345678",
                        "title": {"runs": [{"text": "DIY Origami Gift Box Tutorial"}]},
                        "ownerText": {"runs": [{"text": "5-Minute Crafts"}]},
                        "lengthText": {"simpleText": "10:12"},
                        "navigationEndpoint": {"commandMetadata": {"webCommandMetadata": {"url": "/watch?v=diy12345678"}}},
                    }
                },
                {
                    "videoRenderer": {
                        "videoId": "news1234567",
                        "title": {"runs": [{"text": "Breaking News Live Update"}]},
                        "ownerText": {"runs": [{"text": "News Desk"}]},
                        "lengthText": {"simpleText": "12:05"},
                        "navigationEndpoint": {"commandMetadata": {"webCommandMetadata": {"url": "/watch?v=news1234567"}}},
                    }
                },
                {
                    "videoRenderer": {
                        "videoId": "vis12345678",
                        "title": {"runs": [{"text": "3 Hour 4K Amazing Aerial Views of the Earth"}]},
                        "ownerText": {"runs": [{"text": "PRIMAL EARTH"}]},
                        "lengthText": {"simpleText": "3:03:16"},
                        "navigationEndpoint": {"commandMetadata": {"webCommandMetadata": {"url": "/watch?v=vis12345678&list=RDvis12345678"}}},
                    }
                },
                {
                    "videoRenderer": {
                        "videoId": "shrt1234567",
                        "title": {"runs": [{"text": "Quick Song Clip #shorts"}]},
                        "ownerText": {"runs": [{"text": "Shorts Feed"}]},
                        "lengthText": {"simpleText": "0:24"},
                        "navigationEndpoint": {"commandMetadata": {"webCommandMetadata": {"url": "/shorts/shrt1234567"}}},
                    }
                },
            ]
        }
        fake_html = f"<html><script>var ytInitialData = {json.dumps(sample_data)};</script></html>"

        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), server.LowkeyHandler)
        port = httpd.server_address[1]
        thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        thread.start()
        try:
            with mock.patch.object(server, "_fetch_youtube_https_text", return_value=fake_html), \
                 mock.patch.object(server, "check_youtube_embeddable", return_value=True):
                with urllib.request.urlopen(f"http://127.0.0.1:{port}/api/youtube/search?q=kesariya&limit=8", timeout=3) as resp:
                    self.assertEqual(resp.status, 200)
                    payload = json.loads(resp.read())
                    self.assertTrue(payload["musicOnly"])
                    self.assertEqual(payload["filteredNonMusicCount"], 4)
                    self.assertEqual([item["videoId"] for item in payload["items"]], ["song1234567"])
        finally:
            httpd.shutdown()
            httpd.server_close()

    def test_static_allowlist_and_pref_sanitization(self):
        import urllib.error

        self.assertTrue(server.is_allowed_static_path("/"))
        self.assertTrue(server.is_allowed_static_path("/index.html"))
        self.assertTrue(server.is_allowed_static_path("/src/config.js"))
        self.assertFalse(server.is_allowed_static_path("/server.py"))
        self.assertFalse(server.is_allowed_static_path("/data/lowkey_taste.db"))
        self.assertFalse(server.is_allowed_static_path("/android/app/lowkey-debug.keystore"))
        self.assertFalse(server.is_allowed_static_path("/src/../server.py"))
        self.assertFalse(server.is_allowed_static_path("/src/.hidden.js"))

        server.save_custom_prefs({
            "location": "IN",
            "regionalStyles": ["Bollywood", {"bad": "dict"}, "  ", 42],
            "selectedGenres": ["Lo-Fi & Chill", ["nested"]],
        })
        with server.DB_LOCK:
            conn = server.ensure_db()
            try:
                loaded = server.load_custom_prefs(conn)
            finally:
                conn.close()
        self.assertEqual(loaded["regionalStyles"], ["Bollywood", "42"])
        self.assertEqual(loaded["selectedGenres"], ["Lo-Fi & Chill"])

        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), server.LowkeyHandler)
        port = httpd.server_address[1]
        thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        thread.start()
        try:
            with self.assertRaises(urllib.error.HTTPError) as ctx:
                urllib.request.urlopen(f"http://127.0.0.1:{port}/server.py", timeout=3)
            self.assertEqual(ctx.exception.code, 404)
            ctx.exception.close()
            with self.assertRaises(urllib.error.HTTPError) as ctx2:
                urllib.request.urlopen(f"http://127.0.0.1:{port}/data/lowkey_taste.db", timeout=3)
            self.assertEqual(ctx2.exception.code, 404)
            ctx2.exception.close()
        finally:
            httpd.shutdown()
            httpd.server_close()

    def test_non_object_json_returns_400_and_spoofed_origin_rejected(self):
        import urllib.error
        from unittest import mock

        captured = {}

        def fake_search(query, limit=8, embeddable_only=True, origin="", music_only=True):
            captured["origin"] = origin
            return [], 0, 0

        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), server.LowkeyHandler)
        port = httpd.server_address[1]
        thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        thread.start()
        try:
            for endpoint, payload in [
                ("/api/profile", b"[]"),
                ("/api/search-history", b'"not-an-object"'),
            ]:
                req = urllib.request.Request(
                    f"http://127.0.0.1:{port}{endpoint}",
                    data=payload,
                    headers={"Content-Type": "application/json"},
                    method="POST",
                )
                with self.assertRaises(urllib.error.HTTPError) as ctx:
                    urllib.request.urlopen(req, timeout=3)
                self.assertEqual(ctx.exception.code, 400)
                ctx.exception.close()

            patch_req = urllib.request.Request(
                f"http://127.0.0.1:{port}/api/recommendations",
                data=b"123",
                headers={"Content-Type": "application/json"},
                method="PATCH",
            )
            with self.assertRaises(urllib.error.HTTPError) as ctx3:
                urllib.request.urlopen(patch_req, timeout=3)
            self.assertEqual(ctx3.exception.code, 400)
            ctx3.exception.close()

            with mock.patch.object(server, "_search_youtube_public_internal", side_effect=fake_search):
                spoof_req = urllib.request.Request(
                    f"http://127.0.0.1:{port}/api/youtube/search?q=kesariya&limit=4",
                    headers={
                        "Origin": "http://127.0.0.1.evil.example",
                        "Host": "localhost.evil.example",
                    },
                )
                with urllib.request.urlopen(spoof_req, timeout=3) as resp:
                    self.assertEqual(resp.status, 200)
            self.assertEqual(captured["origin"], f"http://{server.HOST}:{server.PORT}")

            with mock.patch.object(server, "_search_youtube_public_internal", side_effect=fake_search):
                order_req = urllib.request.Request(
                    f"http://127.0.0.1:{port}/api/youtube/search?q=kesariya&limit=4",
                    headers={
                        "Origin": "http://localhost:3000",
                        "Host": f"127.0.0.1:{port}",
                    },
                )
                with urllib.request.urlopen(order_req, timeout=3) as resp:
                    self.assertEqual(resp.status, 200)
            self.assertEqual(captured["origin"], f"http://127.0.0.1:{port}")
        finally:
            httpd.shutdown()
            httpd.server_close()

    def test_cross_origin_mutations_rejected_and_local_origin_allowed(self):
        import urllib.error

        self.assertTrue(server._is_allowed_origin("http://127.0.0.1:8000"))
        self.assertTrue(server._is_allowed_origin("https://localhost:8443"))
        self.assertTrue(server._is_allowed_origin("http://[::1]:8000"))
        self.assertFalse(server._is_allowed_origin(""))
        self.assertFalse(server._is_allowed_origin("null"))
        self.assertFalse(server._is_allowed_origin("https://evil.example"))
        self.assertFalse(server._is_allowed_origin("http://127.0.0.1.evil.example"))
        self.assertFalse(server._is_allowed_origin("ftp://localhost:8000"))
        self.assertFalse(server._is_allowed_origin("http://evil@localhost:8000"))
        self.assertFalse(server._is_allowed_origin("http://localhost:8000/foo"))
        self.assertFalse(server._is_allowed_origin("http://127.0.0.1:"))
        self.assertFalse(server._is_allowed_origin("http://localhost:99999"))
        self.assertFalse(server._is_allowed_origin("http://127.0.0.1:8000?a=1"))
        self.assertFalse(server._is_allowed_origin("http://127.0.0.1:8000#x"))
        self.assertFalse(server._is_allowed_origin("http://127.0.0.1:0"))
        orig_host = server.HOST
        try:
            server.HOST = "0.0.0.0"
            self.assertTrue(server._is_allowed_origin("http://192.168.1.42:8000", host_header="192.168.1.42:8000"))
            self.assertFalse(server._is_allowed_origin("https://evil.example", host_header="192.168.1.42:8000"))
        finally:
            server.HOST = orig_host

        httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), server.LowkeyHandler)
        port = httpd.server_address[1]
        local_origin = f"http://127.0.0.1:{port}"
        thread = threading.Thread(target=httpd.serve_forever, daemon=True)
        thread.start()
        try:
            mutating_cases = [
                ("POST", "/api/profile", json.dumps({"username": "Mallory"}).encode("utf-8")),
                ("POST", "/api/search-history", json.dumps({"query": "evil query"}).encode("utf-8")),
                ("PATCH", "/api/recommendations", json.dumps({"customTitle": "Hijacked"}).encode("utf-8")),
                ("DELETE", "/api/search-history", None),
            ]
            for method, path, body in mutating_cases:
                headers = {"Origin": "https://evil.example"}
                if body is not None:
                    headers["Content-Type"] = "application/json"
                req = urllib.request.Request(
                    f"http://127.0.0.1:{port}{path}",
                    data=body,
                    headers=headers,
                    method=method,
                )
                with self.assertRaises(urllib.error.HTTPError) as ctx:
                    urllib.request.urlopen(req, timeout=3)
                try:
                    self.assertEqual(ctx.exception.code, 403, f"Expected 403 for {method} {path}")
                    err_payload = json.loads(ctx.exception.read())
                    self.assertEqual(err_payload, {"error": "Cross-origin request rejected."})
                finally:
                    ctx.exception.close()

            # Allowed localhost Origin succeeds on all mutating endpoints.
            allowed_cases = [
                ("POST", "/api/profile", json.dumps({"username": "Alice"}).encode("utf-8")),
                ("POST", "/api/search-history", json.dumps({"query": "local lofi beats"}).encode("utf-8")),
                ("PATCH", "/api/recommendations", json.dumps({"customTitle": "Local Mix"}).encode("utf-8")),
                ("DELETE", "/api/search-history", None),
            ]
            for method, path, body in allowed_cases:
                headers = {"Origin": local_origin}
                if body is not None:
                    headers["Content-Type"] = "application/json"
                req = urllib.request.Request(
                    f"http://127.0.0.1:{port}{path}",
                    data=body,
                    headers=headers,
                    method=method,
                )
                with urllib.request.urlopen(req, timeout=3) as resp:
                    self.assertEqual(resp.status, 200, f"Expected 200 for allowed Origin {method} {path}")

            # Omitted Origin continues to succeed.
            for method, path, body in allowed_cases:
                headers = {"Content-Type": "application/json"} if body is not None else {}
                req = urllib.request.Request(
                    f"http://127.0.0.1:{port}{path}",
                    data=body,
                    headers=headers,
                    method=method,
                )
                with urllib.request.urlopen(req, timeout=3) as resp:
                    self.assertEqual(resp.status, 200, f"Expected 200 for omitted Origin {method} {path}")
        finally:
            httpd.shutdown()
            httpd.server_close()


if __name__ == "__main__":
    unittest.main()
