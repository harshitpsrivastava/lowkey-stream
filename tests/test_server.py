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


if __name__ == "__main__":
    unittest.main()
