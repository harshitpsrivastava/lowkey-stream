import http.client
import json
import os
import re
import sqlite3
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from http import HTTPStatus
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

HOST = os.environ.get("LOWKEY_HOST") or "127.0.0.1"
PORT = int(os.environ.get("LOWKEY_PORT") or 8000)
STATIC_ROOT = os.environ.get("LOWKEY_STATIC_DIR") or os.path.dirname(os.path.abspath(__file__))
VIDEO_ID_RE = re.compile(r"^[A-Za-z0-9_-]{11}$")
DB_PATH = os.environ.get("LOWKEY_DB_PATH") or os.path.join(os.path.dirname(os.path.abspath(__file__)), "data", "lowkey_taste.db")
DB_LOCK = threading.Lock()
_DB_INITIALIZED = False
YT_EMBED_CACHE = {}
YT_EMBED_CACHE_LOCK = threading.Lock()
YT_EMBED_CACHE_TTL = 21600
YT_SEARCH_CACHE = {}
YT_SEARCH_CACHE_LOCK = threading.Lock()
YT_SEARCH_CACHE_TTL = 480
_YT_THREAD_LOCAL = threading.local()

PLAYLIST_COLORS = [
    "art-lime",
    "art-pink",
    "art-blue",
    "art-earth",
    "art-purple",
    "art-orange",
]

GENRE_RULES = {
    "Lo-Fi & Chill": ["lofi", "lo-fi", "chillhop", "study beats", "chill beats", "vaporwave", "downtempo"],
    "Hindi & Bollywood": ["hindi", "bollywood", "arijit", "shreya", "kalyani", "punjabi", "sufi", "ghazal", "gazal", "t-series", "desibollywood"],
    "Tollywood & South": ["tollywood", "telugu", "kollywood", "tamil", "malayalam", "kannada", "anirudh", "dsp", "ss thaman", "naatu"],
    "Bhojpuri & Folk": ["bhojpuri", "pawan singh", "khesari", "folk india", "desi folk"],
    "Indie & Acoustic": ["indie", "acoustic", "folk", "singer-songwriter", "paper kites", "bedroom pop", "unplugged"],
    "Electronic & Synth": ["edm", "electronic", "synth", "synthwave", "house", "techno", "trance", "dubstep", "ncs", "alan walker", "electro"],
    "Pop & R&B": ["pop", "r&b", "rnb", "soul", "kpop", "bts", "top hits", "mainstream", "love song"],
    "Hip-Hop & Rap": ["hip hop", "hip-hop", "rap", "trap", "drill", "freestyle", "phonk"],
    "Classical & Ambient": ["classical", "piano", "violin", "orchestral", "instrumental", "ambient", "meditation", "carnatic", "hindustani", "mozart", "beethoven"],
    "Rock & Alt": ["rock", "metal", "punk", "grunge", "alternative", "guitar solo"],
}

MOOD_RULES = {
    "Focus & Study": ["study", "focus", "coding", "work", "reading", "concentration", "lofi", "lo-fi", "instrumental", "piano"],
    "Romantic": ["romantic", "love", "ishq", "pyaar", "kalyani", "dil", "heart", "date", "slow dance"],
    "Late Night": ["night", "midnight", "drive", "after hours", "neon", "rain", "3am", "moon", "chill"],
    "Calm & Morning": ["morning", "calm", "peaceful", "relax", "soft", "sunday", "coffee", "sleep", "meditation", "ambient"],
    "Upbeat & Workout": ["workout", "gym", "running", "energy", "pump", "fire", "motivation", "hype", "fast", "power"],
    "Melancholy": ["sad", "heartbreak", "broken", "cry", "alone", "nostalgia", "miss you", "pain"],
    "Party & Dance": ["party", "dance", "club", "dj", "remix", "groove", "vibe", "friday", "ncs", "bhojpuri"],
}

AVAILABLE_GENRES = list(GENRE_RULES.keys()) + ["Eclectic"]
AVAILABLE_MOODS = list(MOOD_RULES.keys())

LOCATION_CATALOG = {
    "global": {
        "label": "Global (All regions)",
        "storeCode": "",
        "styles": [],
        "defaultStyles": [],
    },
    "IN": {
        "label": "India",
        "storeCode": "IN",
        "styles": ["Bollywood", "Tollywood", "Bhojpuri", "Punjabi", "Kollywood", "Hindi Indie"],
        "defaultStyles": ["Bollywood", "Tollywood", "Bhojpuri"],
    },
    "US": {
        "label": "United States",
        "storeCode": "US",
        "styles": ["Pop & R&B", "Hip-Hop", "Indie Rock", "Country", "US Lo-Fi"],
        "defaultStyles": ["Pop & R&B", "Indie Rock"],
    },
    "GB": {
        "label": "United Kingdom",
        "storeCode": "GB",
        "styles": ["UK Indie", "Britpop", "UK Garage", "London Lo-Fi"],
        "defaultStyles": ["UK Indie", "UK Garage"],
    },
    "KR": {
        "label": "South Korea",
        "storeCode": "KR",
        "styles": ["K-Pop", "K-R&B", "K-Indie", "K-Drama OST"],
        "defaultStyles": ["K-Pop", "K-R&B"],
    },
    "JP": {
        "label": "Japan",
        "storeCode": "JP",
        "styles": ["J-Pop", "City Pop", "Anime Lo-Fi", "Japanese Indie"],
        "defaultStyles": ["City Pop", "Anime Lo-Fi"],
    },
    "LATAM": {
        "label": "Latin America",
        "storeCode": "MX",
        "styles": ["Latin Pop", "Reggaeton", "Bossa Nova", "Latin Rock"],
        "defaultStyles": ["Latin Pop", "Bossa Nova"],
    },
}

AVAILABLE_ERAS = [
    {"id": "all", "label": "All Eras", "seed": ""},
    {"id": "90s", "label": "90s Classics", "seed": "90s"},
    {"id": "2000s", "label": "2000s Nostalgia", "seed": "2000s"},
    {"id": "modern", "label": "Latest Modern", "seed": "latest"},
]

REGION_DEFAULT_GENRE = {
    "IN": "Hindi & Bollywood",
    "US": "Pop & R&B",
    "GB": "Indie & Acoustic",
    "KR": "Pop & R&B",
    "JP": "Lo-Fi & Chill",
    "LATAM": "Pop & R&B",
}

REGION_KEYWORDS = {
    "IN": [
        "hindi", "bollywood", "tollywood", "telugu", "bhojpuri", "punjabi",
        "kollywood", "tamil", "indian", "desi", "sufi", "ghazal", "arijit",
        "shreya", "udit", "sonu", "rahman", "kishore", "lata", "atif",
        "pritam", "kk", "malayalam", "kannada", "indipop", "kalyani",
    ],
    "US": [
        "us ", "american", "usa", "west coast", "nashville", "motown",
        "country", "r&b", "hip hop", "hip-hop", "indie rock", "heartland",
    ],
    "GB": ["uk", "british", "britpop", "london", "manchester", "garage", "grime"],
    "KR": ["kpop", "k-pop", "korean", "korea", "seoul", "kdrama", "k-drama", "k-r&b", "kr&b", "k-indie", "bts", "iu", "dean"],
    "JP": ["jpop", "j-pop", "japan", "japanese", "city pop", "anime", "tokyo", "kyoto", "shibuya", "j-indie", "nujabes", "yoasobi", "yonezu"],
    "LATAM": ["latin", "latam", "reggaeton", "bossa", "espanol", "español", "salsa", "bachata", "urbano", "rock latino", "rio", "bogota"],
}

STYLE_SEARCH_HINTS = {
    "Bollywood": "bollywood hindi",
    "Tollywood": "tollywood telugu",
    "Bhojpuri": "bhojpuri",
    "Punjabi": "punjabi",
    "Kollywood": "kollywood tamil",
    "Hindi Indie": "hindi indie",
    "Pop & R&B": "american pop r&b",
    "Hip-Hop": "us hip hop",
    "Indie Rock": "us indie rock",
    "Country": "american country",
    "US Lo-Fi": "us lofi beats",
    "UK Indie": "british indie",
    "Britpop": "britpop uk rock",
    "UK Garage": "uk garage",
    "London Lo-Fi": "uk chillhop lofi",
    "K-Pop": "kpop korean",
    "K-R&B": "korean r&b",
    "K-Indie": "korean indie",
    "K-Drama OST": "kdrama ost",
    "J-Pop": "jpop japanese",
    "City Pop": "japanese city pop",
    "Anime Lo-Fi": "anime lofi japanese",
    "Japanese Indie": "japanese indie",
    "Latin Pop": "latin pop",
    "Reggaeton": "reggaeton latino",
    "Bossa Nova": "bossa nova brazilian",
    "Latin Rock": "rock en espanol",
}


def ensure_db():
    global _DB_INITIALIZED
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    if not _DB_INITIALIZED:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS search_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                query TEXT NOT NULL,
                normalized_query TEXT NOT NULL,
                event_type TEXT NOT NULL DEFAULT 'search',
                genre TEXT NOT NULL DEFAULT '',
                mood TEXT NOT NULL DEFAULT '',
                metadata_json TEXT NOT NULL DEFAULT '{}',
                created_at INTEGER NOT NULL
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS custom_mix_prefs (
                mix_id TEXT PRIMARY KEY,
                custom_title TEXT NOT NULL DEFAULT '',
                location TEXT NOT NULL DEFAULT 'global',
                regional_styles_json TEXT NOT NULL DEFAULT '[]',
                era_style TEXT NOT NULL DEFAULT 'all',
                selected_genres_json TEXT NOT NULL DEFAULT '[]',
                selected_moods_json TEXT NOT NULL DEFAULT '[]',
                extra_keywords_json TEXT NOT NULL DEFAULT '[]',
                blocked_queries_json TEXT NOT NULL DEFAULT '[]',
                excluded_track_keys_json TEXT NOT NULL DEFAULT '[]',
                pinned_tracks_json TEXT NOT NULL DEFAULT '[]',
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """
        )
        existing_cols = {
            r["name"] for r in conn.execute("PRAGMA table_info(custom_mix_prefs)").fetchall()
        }
        for col_name, col_def in (
            ("location", "TEXT NOT NULL DEFAULT 'global'"),
            ("regional_styles_json", "TEXT NOT NULL DEFAULT '[]'"),
            ("era_style", "TEXT NOT NULL DEFAULT 'all'"),
        ):
            if col_name not in existing_cols:
                conn.execute(f"ALTER TABLE custom_mix_prefs ADD COLUMN {col_name} {col_def}")
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS youtube_embed_cache (
                video_id TEXT NOT NULL,
                origin TEXT NOT NULL,
                embeddable INTEGER NOT NULL,
                checked_at INTEGER NOT NULL,
                PRIMARY KEY (video_id, origin)
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS user_profile (
                id TEXT PRIMARY KEY,
                username TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """
        )
        now_ts = int(time.time())
        conn.execute("DELETE FROM youtube_embed_cache WHERE checked_at < ?", (now_ts - YT_EMBED_CACHE_TTL,))
        cached_rows = conn.execute(
            "SELECT video_id, origin, embeddable, checked_at FROM youtube_embed_cache"
        ).fetchall()
        with YT_EMBED_CACHE_LOCK:
            for row in cached_rows:
                YT_EMBED_CACHE[(row["video_id"], row["origin"])] = (bool(row["embeddable"]), float(row["checked_at"]))
        conn.commit()
        _DB_INITIALIZED = True
    return conn


def safe_json_loads(raw, fallback):
    try:
        parsed = json.loads(raw) if raw else fallback
        return parsed if isinstance(parsed, type(fallback)) else fallback
    except (ValueError, TypeError):
        return fallback


def get_profile_username():
    with DB_LOCK:
        conn = ensure_db()
        try:
            row = conn.execute(
                "SELECT username, updated_at FROM user_profile WHERE id = 'default'"
            ).fetchone()
        finally:
            conn.close()
    if not row:
        return {"username": "", "updatedAt": 0}
    return {"username": str(row["username"] or "").strip(), "updatedAt": int(row["updated_at"] or 0)}


def save_profile_username(raw_name):
    clean = re.sub(r"\s+", " ", str(raw_name or "")).strip()[:32]
    if not clean:
        return None
    now_ts = int(time.time())
    with DB_LOCK:
        conn = ensure_db()
        try:
            conn.execute(
                """
                INSERT INTO user_profile (id, username, updated_at)
                VALUES ('default', ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    username = excluded.username,
                    updated_at = excluded.updated_at
                """,
                (clean, now_ts),
            )
            conn.commit()
        finally:
            conn.close()
    return {"username": clean, "updatedAt": now_ts}


def score_taxonomy(text, rules):
    lower = f" {text.lower()} "
    best_label = ""
    best_score = 0
    for label, keywords in rules.items():
        score = 0
        for kw in keywords:
            if f" {kw} " in lower:
                score += 3
            elif kw in lower:
                score += 1
        if score > best_score:
            best_score = score
            best_label = label
    return best_label, best_score


def classify_genre_mood(query, metadata=None):
    metadata = metadata if isinstance(metadata, dict) else {}
    combined_parts = [
        str(query or ""),
        str(metadata.get("hintGenre") or ""),
        str(metadata.get("hintTags") or ""),
        str(metadata.get("hintTitle") or ""),
        str(metadata.get("hintArtist") or ""),
    ]
    combined = " ".join(p for p in combined_parts if p).strip()
    genre, g_score = score_taxonomy(combined, GENRE_RULES)
    if not genre:
        raw_hint = str(metadata.get("hintGenre") or "").strip()
        genre = raw_hint.title() if raw_hint and len(raw_hint) <= 28 else "Eclectic"
    mood, m_score = score_taxonomy(combined, MOOD_RULES)
    if not mood:
        if genre in ("Lo-Fi & Chill", "Classical & Ambient"):
            mood = "Calm & Morning"
        elif genre in ("Electronic & Synth", "Hip-Hop & Rap"):
            mood = "Upbeat & Workout"
        elif genre == "Hindi & Bollywood":
            mood = "Romantic"
        else:
            mood = "Late Night"
    return genre, mood, (g_score > 0 or m_score > 0)


def record_search_event(query, event_type="search", metadata=None):
    clean_query = re.sub(r"\s+", " ", str(query or "")).strip()
    if len(clean_query) < 2 or len(clean_query) > 120:
        return None
    norm = clean_query.lower()
    ev_type = "play" if event_type == "play" else "search"
    metadata = metadata if isinstance(metadata, dict) else {}
    genre, mood, _ = classify_genre_mood(clean_query, metadata)
    now = int(time.time())

    with DB_LOCK:
        conn = ensure_db()
        try:
            recent = conn.execute(
                """
                SELECT id, event_type, created_at FROM search_events
                WHERE normalized_query = ?
                ORDER BY id DESC LIMIT 1
                """,
                (norm,),
            ).fetchone()
            if recent and ev_type == "search" and (now - int(recent["created_at"])) < 15:
                return {"id": recent["id"], "genre": genre, "mood": mood, "deduped": True}

            cursor = conn.execute(
                """
                INSERT INTO search_events (query, normalized_query, event_type, genre, mood, metadata_json, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                (clean_query, norm, ev_type, genre, mood, json.dumps(metadata)[:2000], now),
            )
            conn.commit()
            return {"id": cursor.lastrowid, "genre": genre, "mood": mood, "deduped": False}
        finally:
            conn.close()


def load_custom_prefs(conn, mix_id="just-for-you"):
    row = conn.execute("SELECT * FROM custom_mix_prefs WHERE mix_id = ?", (mix_id,)).fetchone()
    if not row:
        return {
            "customTitle": "",
            "location": "global",
            "regionalStyles": [],
            "eraStyle": "all",
            "selectedGenres": [],
            "selectedMoods": [],
            "extraKeywords": [],
            "blockedQueries": [],
            "excludedTrackKeys": [],
            "pinnedTracks": [],
        }
    loc = row["location"] if row["location"] in LOCATION_CATALOG else "global"
    era = row["era_style"] if any(e["id"] == row["era_style"] for e in AVAILABLE_ERAS) else "all"
    return {
        "customTitle": row["custom_title"] or "",
        "location": loc,
        "regionalStyles": safe_json_loads(row["regional_styles_json"], []),
        "eraStyle": era,
        "selectedGenres": safe_json_loads(row["selected_genres_json"], []),
        "selectedMoods": safe_json_loads(row["selected_moods_json"], []),
        "extraKeywords": safe_json_loads(row["extra_keywords_json"], []),
        "blockedQueries": safe_json_loads(row["blocked_queries_json"], []),
        "excludedTrackKeys": safe_json_loads(row["excluded_track_keys_json"], []),
        "pinnedTracks": safe_json_loads(row["pinned_tracks_json"], []),
    }


def _short_label(label):
    return str(label or "").split("&")[0].strip()


def _era_seed_term(era_id):
    for item in AVAILABLE_ERAS:
        if item["id"] == era_id:
            return item["seed"]
    return ""


def _era_title_term(era_id):
    for item in AVAILABLE_ERAS:
        if item["id"] == era_id:
            return item["label"] if era_id != "all" else ""
    return ""


def _era_conflict_tokens(era_id):
    if era_id == "90s":
        return ("2000s", "latest", "modern", "2024", "2025", "2026")
    if era_id == "2000s":
        return ("90s", "1990s", "80s", "latest", "modern", "2024", "2025", "2026")
    if era_id == "modern":
        return ("90s", "1990s", "2000s", "retro", "80s")
    return ()


def _matches_location_and_era(text, location_id, regional_styles, location_meta, era_id):
    """Return True if a search query or track metadata belongs to the active region and era."""
    lower = f" {str(text or '').lower()} "
    if not lower.strip():
        return False
    for conflict in _era_conflict_tokens(era_id):
        if conflict in lower:
            return False
    if location_id == "global":
        return True
    all_styles = location_meta.get("styles") or []
    if regional_styles and len(regional_styles) < len(all_styles):
        deselected = [s.lower() for s in all_styles if s not in regional_styles]
        if any(d in lower for d in deselected):
            return False
    region_terms = [s.lower() for s in regional_styles] + REGION_KEYWORDS.get(location_id, [])
    return any(term in lower for term in region_terms)


def _style_search_term(style):
    return STYLE_SEARCH_HINTS.get(style, style.lower())


def build_recommendations():
    now = int(time.time())
    with DB_LOCK:
        conn = ensure_db()
        try:
            rows = conn.execute(
                "SELECT * FROM search_events ORDER BY id DESC LIMIT 150"
            ).fetchall()
            prefs = load_custom_prefs(conn)
        finally:
            conn.close()

    blocked = {q.strip().lower() for q in prefs["blockedQueries"] if isinstance(q, str) and q.strip()}
    query_scores = {}
    query_display = {}
    genre_scores = {}
    mood_scores = {}
    cluster_queries = {}

    for row in rows:
        norm = row["normalized_query"]
        if norm in blocked:
            continue
        age_days = max(0.0, (now - int(row["created_at"])) / 86400.0)
        base_weight = 2.5 if row["event_type"] == "play" else 1.0
        weight = base_weight * (0.92 ** age_days)

        query_scores[norm] = query_scores.get(norm, 0.0) + weight
        if norm not in query_display:
            query_display[norm] = row["query"]

        genre = row["genre"] or "Eclectic"
        mood = row["mood"] or "Late Night"
        genre_scores[genre] = genre_scores.get(genre, 0.0) + weight
        mood_scores[mood] = mood_scores.get(mood, 0.0) + weight

        cluster_key = (genre, mood)
        c_bucket = cluster_queries.setdefault(cluster_key, {"score": 0.0, "queries": []})
        c_bucket["score"] += weight
        if row["query"] not in c_bucket["queries"] and len(c_bucket["queries"]) < 4:
            c_bucket["queries"].append(row["query"])

    sorted_queries = sorted(query_scores.items(), key=lambda kv: kv[1], reverse=True)
    recent_queries = [query_display[norm] for norm, _ in sorted_queries[:10]]
    top_genres = [g for g, _ in sorted(genre_scores.items(), key=lambda kv: kv[1], reverse=True)[:4]]
    top_moods = [m for m, _ in sorted(mood_scores.items(), key=lambda kv: kv[1], reverse=True)[:4]]

    location_id = prefs["location"]
    location_meta = LOCATION_CATALOG.get(location_id, LOCATION_CATALOG["global"])
    allowed_styles = set(location_meta["styles"])
    regional_styles = [
        s for s in prefs["regionalStyles"]
        if isinstance(s, str) and (not allowed_styles or s in allowed_styles)
    ]
    if location_id != "global" and not regional_styles:
        regional_styles = list(location_meta["defaultStyles"])

    era_id = prefs["eraStyle"]
    era_seed = _era_seed_term(era_id)
    era_label = _era_title_term(era_id)

    effective_genres = [g for g in prefs["selectedGenres"] if isinstance(g, str) and g.strip()] or top_genres
    effective_moods = [m for m in prefs["selectedMoods"] if isinstance(m, str) and m.strip()] or top_moods
    extra_keywords = [k.strip() for k in prefs["extraKeywords"] if isinstance(k, str) and k.strip()]

    has_history = bool(
        recent_queries
        or prefs["selectedGenres"]
        or prefs["selectedMoods"]
        or extra_keywords
        or prefs["pinnedTracks"]
        or location_id != "global"
        or era_id != "all"
    )

    playlists = []
    if has_history:
        era_short = era_label.split()[0] if era_label else ""
        filtered_recent_queries = [
            rq for rq in recent_queries
            if _matches_location_and_era(rq, location_id, regional_styles, location_meta, era_id)
        ]

        if location_id != "global":
            primary_genre = (
                prefs["selectedGenres"][0]
                if prefs["selectedGenres"]
                else REGION_DEFAULT_GENRE.get(location_id, "Eclectic")
            )
            primary_mood = (
                prefs["selectedMoods"][0]
                if prefs["selectedMoods"]
                else ("Melancholy" if era_id == "2000s" else "Calm & Morning")
            )
            region_pinned_tracks = [
                t for t in prefs["pinnedTracks"]
                if isinstance(t, dict) and _matches_location_and_era(
                    f"{t.get('title', '')} {t.get('artist', '')} {t.get('album', '')}",
                    location_id,
                    regional_styles,
                    location_meta,
                    era_id,
                )
            ]
        else:
            primary_genre = effective_genres[0] if effective_genres else "Eclectic"
            primary_mood = effective_moods[0] if effective_moods else "Calm & Morning"
            region_pinned_tracks = prefs["pinnedTracks"]

        short_genre = _short_label(primary_genre)
        short_mood = (
            "Nostalgia"
            if location_id != "global" and era_id == "2000s" and not prefs["selectedMoods"]
            else _short_label(primary_mood)
        )

        # Build region + era + genre + user-keyword seeds
        seed_queries = []
        seen_seeds = set()

        def add_seed(term):
            clean = re.sub(r"\s+", " ", str(term or "")).strip()
            if clean and clean.lower() not in seen_seeds and len(seed_queries) < 6:
                seen_seeds.add(clean.lower())
                seed_queries.append(clean)

        # If location is selected (e.g. India + Bollywood/Tollywood/Bhojpuri), keep every seed strictly regional!
        if location_id != "global" and regional_styles:
            wants_lofi = "lo-fi" in primary_genre.lower() or any("lofi" in k.lower() for k in extra_keywords)
            genre_hint = "lofi" if wants_lofi else ("nostalgia hits" if era_id == "2000s" else "hits")
            for style in regional_styles[:3]:
                style_term = _style_search_term(style)
                parts = [era_seed, style_term, genre_hint]
                add_seed(" ".join(p for p in parts if p))
            for kw in extra_keywords[:3]:
                kw_lower = kw.lower()
                if any(st.lower() in kw_lower for st in regional_styles):
                    add_seed(f"{era_seed} {kw}".strip())
                else:
                    add_seed(f"{era_seed} {_style_search_term(regional_styles[0])} {kw}".strip())
            for rq in filtered_recent_queries[:3]:
                add_seed(f"{era_seed} {rq}".strip() if era_seed and era_seed not in rq.lower() else rq)
        else:
            for kw in extra_keywords[:3]:
                add_seed(f"{era_seed} {kw}".strip())
            for rq in filtered_recent_queries[:3]:
                add_seed(f"{era_seed} {rq}".strip() if era_seed and era_seed not in rq.lower() else rq)

        if not seed_queries:
            add_seed(f"{era_seed} {short_mood} {short_genre}".strip())

        style_summary = " · ".join(regional_styles[:3]) if regional_styles else ""
        if prefs["customTitle"].strip():
            primary_title = prefs["customTitle"].strip()
        elif location_id != "global":
            tag_prefix = regional_styles[0] if regional_styles else location_meta["label"]
            era_prefix = f"{era_short} " if era_short else ""
            mix_label = short_mood if era_id != "all" else short_genre
            primary_title = f"Your {era_prefix}{tag_prefix} {mix_label} Mix"
        else:
            era_prefix = f"{era_short} " if era_short else ""
            primary_title = f"Your {era_prefix}{short_mood} {short_genre} Mix"

        reason_bits = []
        if location_id != "global":
            reason_bits.append(f"{location_meta['label']} only{': ' + style_summary if style_summary else ''}")
        if era_label:
            reason_bits.append(era_label)
        if extra_keywords or filtered_recent_queries:
            reason_bits.append(", ".join([*extra_keywords, *filtered_recent_queries][:2]))
        subtitle = " · ".join(reason_bits) or f"{short_mood} {short_genre}"

        playlists.append(
            {
                "id": "just-for-you",
                "isPrimary": True,
                "name": primary_title,
                "subtitle": subtitle,
                "genre": primary_genre,
                "mood": primary_mood,
                "location": location_id,
                "regionalStyles": regional_styles,
                "eraStyle": era_id,
                "seedQueries": seed_queries,
                "query": seed_queries[0],
                "excludedTrackKeys": prefs["excludedTrackKeys"],
                "pinnedTracks": region_pinned_tracks,
                "color": "art-lime",
                "art": (regional_styles[0].upper() if regional_styles else "JUST FOR YOU")[:16],
                "count": f"{short_mood} · {location_meta['label'] if location_id != 'global' else short_genre}",
            }
        )

        # Regional industry & era cards when a specific region is locked — NEVER mix foreign/global clusters!
        if location_id != "global" and regional_styles:
            used_names = {primary_title.lower()}
            style_slots = []
            for r_idx, style in enumerate(regional_styles[:3]):
                flavor = "Nostalgia" if era_id == "2000s" else (short_genre if r_idx == 0 else short_mood)
                style_term = _style_search_term(style)
                r_seed = " ".join(p for p in (era_seed, style_term, "hits" if era_id != "all" else short_mood.lower()) if p)
                style_slots.append((style, flavor, r_seed, f"{era_seed} {style_term}".strip()))

            extra_angles = [
                ("Romance", "romantic"),
                ("Lo-Fi", "lofi chill"),
                ("Acoustic", "unplugged acoustic"),
                ("Classics", "evergreen classics"),
            ]
            angle_idx = 0
            while len(style_slots) < 3 and angle_idx < len(extra_angles):
                angle_name, angle_seed = extra_angles[angle_idx]
                base_style = regional_styles[angle_idx % len(regional_styles)]
                base_term = _style_search_term(base_style)
                r_seed = " ".join(p for p in (era_seed, base_term, angle_seed) if p)
                style_slots.append((base_style, angle_name, r_seed, f"{era_seed} {base_term} {angle_name.lower()}".strip()))
                angle_idx += 1

            for slot_idx, (style, flavor, r_seed, alt_seed) in enumerate(style_slots):
                if len(playlists) >= 4:
                    break
                r_title = f"{era_short + ' ' if era_short else ''}{style} {flavor}".strip()
                if r_title.lower() in used_names:
                    r_title = f"{era_short + ' ' if era_short else ''}{style} · Classics".strip()
                used_names.add(r_title.lower())
                playlists.append(
                    {
                        "id": f"region-{location_id.lower()}-{re.sub(r'[^a-z0-9]+', '-', style.lower()).strip('-')}-{slot_idx}",
                        "isPrimary": False,
                        "name": r_title,
                        "subtitle": f"{location_meta['label']} · {style}",
                        "genre": primary_genre,
                        "mood": primary_mood,
                        "location": location_id,
                        "seedQueries": [r_seed, alt_seed],
                        "query": r_seed,
                        "excludedTrackKeys": prefs["excludedTrackKeys"],
                        "pinnedTracks": [],
                        "color": PLAYLIST_COLORS[(slot_idx + 1) % len(PLAYLIST_COLORS)],
                        "art": style.upper()[:16],
                        "count": era_label or location_meta["label"],
                    }
                )
        else:
            sorted_clusters = sorted(cluster_queries.items(), key=lambda kv: kv[1]["score"], reverse=True)
            for idx, ((c_genre, c_mood), data) in enumerate(sorted_clusters):
                if len(playlists) >= 4:
                    break
                c_seeds = [
                    q for q in data["queries"]
                    if _matches_location_and_era(q, "global", [], location_meta, era_id)
                ][:3]
                if not c_seeds:
                    continue
                c_title = f"{_short_label(c_mood)} · {_short_label(c_genre)}"
                if c_title.lower() in {p["name"].lower() for p in playlists}:
                    continue
                playlists.append(
                    {
                        "id": f"taste-{idx}-{re.sub(r'[^a-z0-9]+', '-', c_title.lower()).strip('-')}",
                        "isPrimary": False,
                        "name": c_title,
                        "subtitle": f"From your search: {c_seeds[0]}",
                        "genre": c_genre,
                        "mood": c_mood,
                        "seedQueries": [f"{era_seed} {s}".strip() if era_seed and era_seed not in s.lower() else s for s in c_seeds],
                        "query": f"{era_seed} {c_seeds[0]}".strip() if era_seed and era_seed not in c_seeds[0].lower() else c_seeds[0],
                        "excludedTrackKeys": prefs["excludedTrackKeys"],
                        "pinnedTracks": [],
                        "color": PLAYLIST_COLORS[(idx + 2) % len(PLAYLIST_COLORS)],
                        "art": _short_label(c_genre).upper()[:14],
                        "count": f"{len(c_seeds)} search seeds",
                    }
                )

    return {
        "hasHistory": has_history,
        "availableGenres": AVAILABLE_GENRES,
        "availableMoods": AVAILABLE_MOODS,
        "availableEras": AVAILABLE_ERAS,
        "locationCatalog": LOCATION_CATALOG,
        "profile": {
            "topGenres": top_genres,
            "topMoods": top_moods,
            "recentQueries": recent_queries,
            "totalEvents": len(rows),
        },
        "prefs": prefs,
        "playlists": playlists,
    }


def _sanitize_str_list(val, max_items=24, max_len=80):
    if not isinstance(val, list):
        return []
    cleaned = []
    for item in val:
        if isinstance(item, (str, int, float)):
            s = str(item).strip()[:max_len]
            if s:
                cleaned.append(s)
        if len(cleaned) >= max_items:
            break
    return cleaned


def save_custom_prefs(payload, mix_id="just-for-you"):
    if not isinstance(payload, dict):
        return False
    now = int(time.time())
    with DB_LOCK:
        conn = ensure_db()
        try:
            current = load_custom_prefs(conn, mix_id)
            custom_title = str(payload.get("customTitle", current["customTitle"])).strip()[:48]
            raw_loc = str(payload.get("location", current["location"])).strip()
            location = raw_loc if raw_loc in LOCATION_CATALOG else current["location"]
            raw_era = str(payload.get("eraStyle", current["eraStyle"])).strip()
            era_style = raw_era if any(e["id"] == raw_era for e in AVAILABLE_ERAS) else current["eraStyle"]
            regional_styles = payload.get("regionalStyles", current["regionalStyles"])
            selected_genres = payload.get("selectedGenres", current["selectedGenres"])
            selected_moods = payload.get("selectedMoods", current["selectedMoods"])
            extra_keywords = payload.get("extraKeywords", current["extraKeywords"])
            blocked_queries = payload.get("blockedQueries", current["blockedQueries"])
            excluded_keys = payload.get("excludedTrackKeys", current["excludedTrackKeys"])
            pinned_tracks = payload.get("pinnedTracks", current["pinnedTracks"])

            conn.execute(
                """
                INSERT INTO custom_mix_prefs (
                    mix_id, custom_title, location, regional_styles_json, era_style,
                    selected_genres_json, selected_moods_json,
                    extra_keywords_json, blocked_queries_json, excluded_track_keys_json,
                    pinned_tracks_json, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(mix_id) DO UPDATE SET
                    custom_title = excluded.custom_title,
                    location = excluded.location,
                    regional_styles_json = excluded.regional_styles_json,
                    era_style = excluded.era_style,
                    selected_genres_json = excluded.selected_genres_json,
                    selected_moods_json = excluded.selected_moods_json,
                    extra_keywords_json = excluded.extra_keywords_json,
                    blocked_queries_json = excluded.blocked_queries_json,
                    excluded_track_keys_json = excluded.excluded_track_keys_json,
                    pinned_tracks_json = excluded.pinned_tracks_json,
                    updated_at = excluded.updated_at
                """,
                (
                    mix_id,
                    custom_title,
                    location,
                    json.dumps(_sanitize_str_list(regional_styles))[:4000],
                    era_style,
                    json.dumps(_sanitize_str_list(selected_genres))[:4000],
                    json.dumps(_sanitize_str_list(selected_moods))[:4000],
                    json.dumps(_sanitize_str_list(extra_keywords))[:4000],
                    json.dumps(_sanitize_str_list(blocked_queries))[:4000],
                    json.dumps(_sanitize_str_list(excluded_keys, max_items=64, max_len=160))[:8000],
                    json.dumps(pinned_tracks if isinstance(pinned_tracks, list) else [])[:16000],
                    now,
                ),
            )
            conn.commit()
            return True
        finally:
            conn.close()


def clear_search_history(query=None):
    with DB_LOCK:
        conn = ensure_db()
        try:
            if query:
                norm = re.sub(r"\s+", " ", query).strip().lower()
                conn.execute("DELETE FROM search_events WHERE normalized_query = ?", (norm,))
            else:
                conn.execute("DELETE FROM search_events")
                conn.execute(
                    """
                    UPDATE custom_mix_prefs
                    SET custom_title = '',
                        selected_genres_json = '[]',
                        selected_moods_json = '[]',
                        extra_keywords_json = '[]',
                        blocked_queries_json = '[]',
                        excluded_track_keys_json = '[]',
                        pinned_tracks_json = '[]'
                    """
                )
            conn.commit()
        finally:
            conn.close()


_YT_SHORTS_CLIP_RE = re.compile(
    r"(?:#shorts?|#short)\b|"
    r"\b(?:youtube shorts?|short clip|shorts? video|whatsapp status|status video|"
    r"lyric status|love status|sad status|30 sec(?:onds?)?(?:\s+status)?|"
    r"reels compilation|tiktok compilation|funny clips?|try not to laugh|"
    r"official teaser|movie teaser|teaser trailer|official trailer|movie trailer|film trailer)\b",
    re.IGNORECASE,
)
_YT_HARD_NON_MUSIC_RE = re.compile(
    r"\b(?:diy|do it yourself|5-?minute crafts?|life hacks?|"
    r"how to (?:make|build|fix|draw|create|cook|install|use|lagaye|banaye)|"
    r"kaise (?:banaye|lagaye)|tutorial|unboxing|"
    r"(?:tech|product|honest|hands[- ]?on)\s+review|gameplay|walkthrough|playthrough|speedrun|"
    r"(?:valorant|gaming)\s+montage|podcast|full episode|documentary|downfall of|"
    r"storytime|daily vlog|vlogs?|recipes?|cooking|kitchen|makeup tutorial|skincare|"
    r"webinar|coding|python tutorial|programming|"
    r"breaking news|latest news|live news|today news|daily news|news today|news bulletin|"
    r"news update|newsroom|headlines?|samachar|khabar|khobor|aaj tak|zee news|ndtv|"
    r"abp news|bbc news|fox news|cnn|wion|republic tv|al jazeera|atn bangla news|news ganga|"
    r"press conference|weather report|weather forecast|stock market|share market|"
    r"(?:match|cricket|football|sports|nba|ipl|news)\s+highlights|"
    r"live wallpaper|screensaver|wallpapers?|visuals? only|visual purpose|no sound|no music|"
    r"without music|silent|abstract liquid|satisfy?ing video|satisfaying|"
    r"stock footage|drone footage|aerial views?|astro[- ]?lapse|time[- ]?lapse|walking tour|virtual walk|"
    r"scenic relaxation|relaxation film|fantastic views|views of nature|scenic view|"
    r"nature film|nature relaxation|calm horizon|relaxation time|"
    r"(?:4k|8k)\s*[•|\-]?\s*(?:uhd|hdr|scenic|nature|earth|europe|norway|views|ambience)|"
    r"unreal places|dolby vision|fireplace\s+\d+\s+hours?)\b",
    re.IGNORECASE,
)
_YT_VISUAL_MEDIA_RE = re.compile(
    r"\b(?:4k|8k)\s*(?:uhd|hdr|ultra\s*hd|60\s*fps|video|nature|scenic|relaxation|film)\b|"
    r"\b(?:60\s*fps|uhd|ultra\s*hd|relaxation film|scenic view|nature film|nature relaxation|"
    r"background video|live background)\b",
    re.IGNORECASE,
)
_YT_MUSIC_TITLE_RE = re.compile(
    r"\b(?:song|songs|music|album|full album|playlist|audio|jukebox|lyrics|lyric|"
    r"mv|m\/v|music video|official video|track|soundtrack|ost|lofi|lo-fi|beats?|"
    r"mix|remix|unplugged|acoustic|cover|mashup|instrumental|symphony|concerto|"
    r"ghazal|qawwali|bhajan|rap|freestyle|cipher|dj mix|megamix|ep|lp)\b",
    re.IGNORECASE,
)
_YT_MUSIC_POSITIVE_TITLE_RE = re.compile(
    r"\b(?:official\s+(?:music\s+)?video|official\s+audio|official\s+(?:lyric|lyrics)\s+video|"
    r"lyric\s+video|lyrics\s+video|official\s+song|full\s+song|full\s+album|"
    r"audio\s+jukebox|jukebox|music\s+album|music\s+playlist|lofi\s+(?:mix|beats|playlist|hip\s*hop|radio)|"
    r"soundtrack|ost|instrumental|unplugged|acoustic\s+(?:version|cover|session)|"
    r"remix|mashup|ghazal|qawwali)\b",
    re.IGNORECASE,
)
_YT_MUSIC_CHANNEL_RE = re.compile(r"(?:-\s*topic|\bvevo)$", re.IGNORECASE)
_YT_BARE_NEWS_RE = re.compile(r"\bnews\b", re.IGNORECASE)


def parse_youtube_duration_seconds(duration):
    parts = [p.strip() for p in str(duration or "").strip().split(":")]
    if len(parts) not in (2, 3) or any(not p.isdigit() for p in parts):
        return -1
    nums = [int(p) for p in parts]
    if len(nums) == 2:
        return nums[0] * 60 + nums[1]
    return nums[0] * 3600 + nums[1] * 60 + nums[2]


def _has_artist_badge(owner_badges):
    if not isinstance(owner_badges, list):
        return False
    for badge in owner_badges:
        mbr = badge.get("metadataBadgeRenderer", {}) if isinstance(badge, dict) else {}
        style = str(mbr.get("style", "")).upper()
        tooltip = str(mbr.get("tooltip", "")).lower()
        if "ARTIST" in style or "AUDIO" in style or "artist" in tooltip:
            return True
    return False


def is_music_youtube_candidate(
    title,
    channel_title="",
    duration="Video",
    nav_url="",
    owner_badges=None,
    snippet="",
    is_short=False,
    require_authority=True,
):
    """Allow only songs, music albums, and music playlists; reject DIY, news, visuals, and short clips."""
    clean_title = str(title or "").strip()
    if not clean_title:
        return False

    clean_nav = str(nav_url or "").strip()
    lower_nav = clean_nav.lower()
    if is_short or "/shorts/" in lower_nav:
        return False
    if _YT_SHORTS_CLIP_RE.search(f"{clean_title} {clean_nav}"):
        return False

    secs = parse_youtube_duration_seconds(duration)
    if 0 < secs < 45:
        return False

    clean_channel = str(channel_title or "").strip()
    clean_snippet = str(snippet or "").strip()
    combined = f"{clean_title} {clean_channel} {clean_snippet}"
    if _YT_HARD_NON_MUSIC_RE.search(combined):
        return False

    has_title_music = bool(_YT_MUSIC_TITLE_RE.search(clean_title))
    if _YT_VISUAL_MEDIA_RE.search(combined) and not has_title_music:
        return False

    has_artist_badge = _has_artist_badge(owner_badges)
    is_music_channel = bool(_YT_MUSIC_CHANNEL_RE.search(clean_channel))
    has_explicit_music = bool(_YT_MUSIC_POSITIVE_TITLE_RE.search(clean_title))
    has_rd_list = "list=rd" in lower_nav

    if _YT_BARE_NEWS_RE.search(combined) and not (
        has_artist_badge
        or is_music_channel
        or has_explicit_music
        or (has_rd_list and has_title_music)
    ):
        return False

    if secs <= 0:
        return (has_rd_list or has_artist_badge or is_music_channel) and has_title_music

    if not require_authority:
        return True
    return has_rd_list or has_artist_badge or is_music_channel or has_explicit_music


def extract_text(node):
    if not isinstance(node, dict):
        return ""
    if "simpleText" in node and isinstance(node["simpleText"], str):
        return node["simpleText"]
    runs = node.get("runs")
    if isinstance(runs, list):
        return "".join(part.get("text", "") for part in runs if isinstance(part, dict))
    return ""


def iter_video_renderers(node):
    if isinstance(node, dict):
        renderer = node.get("videoRenderer")
        if isinstance(renderer, dict):
            yield renderer
        for value in node.values():
            yield from iter_video_renderers(value)
    elif isinstance(node, list):
        for item in node:
            yield from iter_video_renderers(item)


def extract_yt_initial_data(html):
    markers = ("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ")
    decoder = json.JSONDecoder()
    for marker in markers:
        pos = html.find(marker)
        if pos == -1:
            continue
        start = html.find("{", pos + len(marker))
        if start == -1:
            continue
        data, _ = decoder.raw_decode(html[start:])
        return data
    return None


def _fetch_youtube_https_text(path, headers, timeout=3.0):
    conn = getattr(_YT_THREAD_LOCAL, "conn", None)
    for attempt in range(2):
        try:
            if conn is None:
                conn = http.client.HTTPSConnection("www.youtube.com", timeout=timeout)
                _YT_THREAD_LOCAL.conn = conn
            conn.timeout = timeout
            conn.request("GET", path, headers=headers)
            resp = conn.getresponse()
            raw = resp.read()
            if resp.status >= 400:
                raise urllib.error.HTTPError(f"https://www.youtube.com{path}", resp.status, resp.reason, resp.headers, None)
            return raw.decode("utf-8", errors="ignore")
        except (http.client.HTTPException, OSError, TimeoutError):
            try:
                if conn is not None:
                    conn.close()
            except Exception:
                pass
            conn = None
            _YT_THREAD_LOCAL.conn = None
            if attempt == 1:
                raise
    return ""


def _persist_youtube_embed_rows(rows):
    if not rows:
        return
    try:
        with DB_LOCK:
            conn = ensure_db()
            try:
                conn.executemany(
                    """
                    INSERT INTO youtube_embed_cache (video_id, origin, embeddable, checked_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(video_id, origin) DO UPDATE SET
                        embeddable = excluded.embeddable,
                        checked_at = excluded.checked_at
                    """,
                    rows,
                )
                conn.commit()
            finally:
                conn.close()
    except Exception as err:
        print(f"Warning: failed to persist YouTube embed cache rows: {err}", file=sys.stderr)


def get_cached_youtube_embeddable(video_id, origin):
    now = time.time()
    with YT_EMBED_CACHE_LOCK:
        cached = YT_EMBED_CACHE.get((video_id, origin))
        if cached and (now - cached[1]) < YT_EMBED_CACHE_TTL:
            return cached[0]
    return None


def check_youtube_embeddable(video_id, origin=f"http://{HOST}:{PORT}", persist=True):
    if not VIDEO_ID_RE.match(video_id or ""):
        return False
    cached = get_cached_youtube_embeddable(video_id, origin)
    if cached is not None:
        return cached

    now = time.time()
    embeddable = False
    try:
        embed_path = f"/embed/{video_id}?enablejsapi=1&origin={urllib.parse.quote(origin, safe='')}"
        html = _fetch_youtube_https_text(
            embed_path,
            headers={
                "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Referer": f"{origin.rstrip('/')}/",
                "Accept-Language": "en-US,en;q=0.9",
                "Connection": "keep-alive",
            },
            timeout=2.2,
        )
        match = re.search(r'"embedded_player_response"\s*:\s*"((?:[^"\\]|\\.)*)"', html)
        if match:
            raw_json = json.loads('"' + match.group(1) + '"')
            parsed = json.loads(raw_json)
            ps = parsed.get("previewPlayabilityStatus", {})
            embeddable = (ps.get("status") == "OK") and (ps.get("playableInEmbed") is True)
    except Exception:
        embeddable = False

    with YT_EMBED_CACHE_LOCK:
        if len(YT_EMBED_CACHE) > 2500:
            YT_EMBED_CACHE.clear()
        YT_EMBED_CACHE[(video_id, origin)] = (embeddable, now)
    if persist:
        _persist_youtube_embed_rows([(video_id, origin, 1 if embeddable else 0, int(now))])
    return embeddable


def _search_youtube_public_internal(query, limit=8, embeddable_only=True, origin=f"http://{HOST}:{PORT}", music_only=True):
    with DB_LOCK:
        conn = ensure_db()
        conn.close()

    cache_key = (query.strip().lower(), int(limit), bool(embeddable_only), origin, bool(music_only))
    now = time.time()
    with YT_SEARCH_CACHE_LOCK:
        cached_search = YT_SEARCH_CACHE.get(cache_key)
        if cached_search and (now - cached_search[2]) < YT_SEARCH_CACHE_TTL:
            cached_non_music = cached_search[3] if len(cached_search) > 3 else 0
            return [dict(item) for item in cached_search[0]], cached_search[1], cached_non_music

    search_path = "/results?search_query=" + urllib.parse.quote_plus(query) + "&sp=EgIQAQ%3D%3D"
    html = _fetch_youtube_https_text(
        search_path,
        headers={
            "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Accept-Language": "en-US,en;q=0.9",
            "Connection": "keep-alive",
        },
        timeout=5.0,
    )

    initial_data = extract_yt_initial_data(html)
    if not initial_data:
        return [], 0, 0

    candidates = []
    seen = set()
    candidate_limit = min(20, max(limit * 2 + 4, 14)) if embeddable_only else limit
    raw_scan_limit = max(40, candidate_limit * 2)
    scanned_count = 0
    filtered_non_music = 0
    for renderer in iter_video_renderers(initial_data):
        video_id = renderer.get("videoId", "")
        if not VIDEO_ID_RE.match(video_id) or video_id in seen:
            continue

        title = extract_text(renderer.get("title")).strip()
        if not title:
            continue

        owner_runs = (
            renderer.get("ownerText", {}).get("runs")
            or renderer.get("longBylineText", {}).get("runs")
            or []
        )
        channel_title = extract_text(renderer.get("ownerText")) or extract_text(renderer.get("longBylineText")) or "YouTube"
        channel_id = None
        if owner_runs and isinstance(owner_runs[0], dict):
            channel_id = (
                owner_runs[0]
                .get("navigationEndpoint", {})
                .get("browseEndpoint", {})
                .get("browseId")
            )

        duration = extract_text(renderer.get("lengthText")).strip() or "Video"
        nav_url = (
            renderer.get("navigationEndpoint", {})
            .get("commandMetadata", {})
            .get("webCommandMetadata", {})
            .get("url")
            or ""
        )
        snippets = renderer.get("detailedMetadataSnippets") or []
        snippet_text = extract_text(snippets[0].get("snippetText")) if snippets and isinstance(snippets[0], dict) else ""

        seen.add(video_id)
        scanned_count += 1
        if music_only and not is_music_youtube_candidate(
            title=title,
            channel_title=channel_title.strip(),
            duration=duration,
            nav_url=nav_url,
            owner_badges=renderer.get("ownerBadges"),
            snippet=snippet_text,
            require_authority=True,
        ):
            filtered_non_music += 1
            if scanned_count >= raw_scan_limit:
                break
            continue

        thumbs = renderer.get("thumbnail", {}).get("thumbnails", [])
        thumbnail_url = thumbs[-1].get("url") if thumbs and isinstance(thumbs[-1], dict) else f"https://i.ytimg.com/vi/{video_id}/hqdefault.jpg"
        if isinstance(thumbnail_url, str) and thumbnail_url.startswith("//"):
            thumbnail_url = "https:" + thumbnail_url

        candidates.append(
            {
                "videoId": video_id,
                "title": title,
                "channelTitle": channel_title.strip(),
                "channelId": channel_id,
                "duration": duration,
                "thumbnailUrl": thumbnail_url,
                "sourceUrl": f"https://www.youtube.com/watch?v={video_id}",
            }
        )
        if len(candidates) >= candidate_limit or scanned_count >= raw_scan_limit:
            break

    if not candidates:
        with YT_SEARCH_CACHE_LOCK:
            if len(YT_SEARCH_CACHE) > 200:
                YT_SEARCH_CACHE.clear()
            YT_SEARCH_CACHE[cache_key] = ([], 0, time.time(), filtered_non_music)
        return [], 0, filtered_non_music

    fresh_db_rows = []
    if embeddable_only:
        filtered = []
        blocked_count = 0
        pending = []
        for item in candidates:
            cached_status = get_cached_youtube_embeddable(item["videoId"], origin)
            if cached_status is True:
                item["embeddable"] = True
                filtered.append(item)
            elif cached_status is False:
                item["embeddable"] = False
                blocked_count += 1
            else:
                pending.append(item)

        if len(filtered) < limit and pending:
            wave_size = min(14, len(pending))
            with ThreadPoolExecutor(max_workers=wave_size) as executor:
                for start in range(0, len(pending), wave_size):
                    if len(filtered) >= limit:
                        break
                    wave = pending[start:start + wave_size]
                    statuses = list(
                        executor.map(lambda entry: check_youtube_embeddable(entry["videoId"], origin=origin, persist=False), wave)
                    )
                    checked_ts = int(time.time())
                    for entry, is_ok in zip(wave, statuses):
                        entry["embeddable"] = bool(is_ok)
                        fresh_db_rows.append((entry["videoId"], origin, 1 if is_ok else 0, checked_ts))
                        if is_ok:
                            filtered.append(entry)
                        else:
                            blocked_count += 1

        if fresh_db_rows:
            _persist_youtube_embed_rows(fresh_db_rows)
        result_items = filtered[:limit]
        with YT_SEARCH_CACHE_LOCK:
            if len(YT_SEARCH_CACHE) > 200:
                YT_SEARCH_CACHE.clear()
            YT_SEARCH_CACHE[cache_key] = ([dict(item) for item in result_items], blocked_count, time.time(), filtered_non_music)
        return result_items, blocked_count, filtered_non_music

    with ThreadPoolExecutor(max_workers=min(10, len(candidates))) as executor:
        statuses = list(
            executor.map(lambda entry: check_youtube_embeddable(entry["videoId"], origin=origin, persist=False), candidates)
        )
    checked_ts = int(time.time())
    for item, is_ok in zip(candidates, statuses):
        item["embeddable"] = bool(is_ok)
        fresh_db_rows.append((item["videoId"], origin, 1 if is_ok else 0, checked_ts))
    if fresh_db_rows:
        _persist_youtube_embed_rows(fresh_db_rows)
    result_items = candidates[:limit]
    with YT_SEARCH_CACHE_LOCK:
        if len(YT_SEARCH_CACHE) > 200:
            YT_SEARCH_CACHE.clear()
        YT_SEARCH_CACHE[cache_key] = ([dict(item) for item in result_items], 0, time.time(), filtered_non_music)
    return result_items, 0, filtered_non_music


def search_youtube_public(query, limit=8, embeddable_only=True, origin=f"http://{HOST}:{PORT}", music_only=True):
    items, blocked_count, _ = _search_youtube_public_internal(
        query,
        limit=limit,
        embeddable_only=embeddable_only,
        origin=origin,
        music_only=music_only,
    )
    return items, blocked_count


ALLOWED_STATIC_FILES = frozenset({
    "/index.html",
    "/styles.css",
    "/app.js",
    "/service-worker.js",
    "/manifest.webmanifest",
    "/app-icon.svg",
})


_LOCAL_ORIGIN_HOSTS = ("127.0.0.1", "localhost", "::1")


def _is_valid_origin_url(origin_header):
    """Return parsed SplitResult when origin_header is a strict http/https origin with no userinfo/path/query/fragment."""
    raw = (origin_header or "").strip()
    if not raw:
        return None
    parsed = urllib.parse.urlparse(raw)
    if parsed.scheme not in ("http", "https"):
        return None
    if not parsed.netloc or "@" in parsed.netloc or parsed.username or parsed.password:
        return None
    if parsed.path or parsed.query or parsed.fragment:
        return None
    if parsed.netloc.endswith(":"):
        return None
    try:
        port = parsed.port
    except ValueError:
        return None
    if port is not None and port == 0:
        return None
    if not parsed.hostname:
        return None
    return parsed


def _is_allowed_origin(origin_header, host_header=None):
    """Return True when origin_header is a strict localhost origin (or same-origin Host when HOST == 0.0.0.0)."""
    parsed = _is_valid_origin_url(origin_header)
    if parsed is None:
        return False
    if parsed.hostname.lower() in _LOCAL_ORIGIN_HOSTS:
        return True
    if HOST == "0.0.0.0" and host_header:
        parsed_host = _is_valid_origin_url(f"{parsed.scheme}://{host_header.strip()}")
        if parsed_host is not None and parsed.netloc.lower() == parsed_host.netloc.lower():
            return True
    return False


def is_allowed_static_path(raw_path):
    """Allow only public web shell assets so server.py, SQLite DBs, and dotfiles are never served."""
    path = urllib.parse.unquote(urllib.parse.urlparse(raw_path or "/").path)
    if path == "/":
        return True
    if "\\" in path or "\x00" in path or ".." in path.split("/"):
        return False
    if path in ALLOWED_STATIC_FILES:
        return True
    if path.startswith("/src/") and path.endswith(".js"):
        rel = path[len("/src/"):]
        return "/" not in rel and not rel.startswith(".")
    return False


class LowkeyHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        kwargs.setdefault("directory", STATIC_ROOT)
        super().__init__(*args, **kwargs)

    def end_headers(self):
        self.send_header("Cache-Control", "no-cache")
        super().end_headers()

    def do_HEAD(self):
        if not is_allowed_static_path(self.path):
            self.send_error(HTTPStatus.NOT_FOUND, "Not found")
            return
        super().do_HEAD()

    def _reject_cross_origin(self):
        origin_header = (self.headers.get("Origin") or "").strip()
        host_header = (self.headers.get("Host") or "").strip()
        if origin_header and not _is_allowed_origin(origin_header, host_header=host_header):
            self.send_json(HTTPStatus.FORBIDDEN, {"error": "Cross-origin request rejected."})
            return True
        return False

    def send_json(self, status, payload):
        body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def read_json_body(self, max_bytes=65536):
        length_header = self.headers.get("Content-Length", "0")
        try:
            length = int(length_header)
        except ValueError:
            raise ValueError("Invalid Content-Length")
        if length < 0 or length > max_bytes:
            raise ValueError("Request body too large")
        raw = self.rfile.read(length) if length else b"{}"
        parsed = json.loads(raw.decode("utf-8"))
        if not isinstance(parsed, dict):
            raise ValueError("Request body must be a JSON object.")
        return parsed

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path == "/api/health":
            self.send_json(HTTPStatus.OK, {"ok": True, "mode": "pc-server"})
            return

        if parsed.path == "/api/recommendations":
            self.send_json(HTTPStatus.OK, build_recommendations())
            return

        if parsed.path == "/api/profile":
            self.send_json(HTTPStatus.OK, get_profile_username())
            return

        if parsed.path == "/api/youtube/search":
            params = urllib.parse.parse_qs(parsed.query)
            query = (params.get("q") or [""])[0].strip()
            if not query or len(query) > 120:
                self.send_json(HTTPStatus.BAD_REQUEST, {"error": "Enter a search query up to 120 characters.", "items": []})
                return
            try:
                limit = max(1, min(15, int((params.get("limit") or ["8"])[0])))
            except ValueError:
                limit = 8
            embeddable_only = (params.get("embeddable") or ["1"])[0].strip().lower() not in ("0", "false", "no")
            fallback_host = "127.0.0.1" if HOST == "0.0.0.0" else HOST
            fallback_origin = f"http://{fallback_host}:{PORT}"
            host_header = (self.headers.get("Host") or "").strip()
            origin_header = (self.headers.get("Origin") or "").strip()
            if host_header and _is_allowed_origin(f"http://{host_header}"):
                parsed_host = _is_valid_origin_url(f"http://{host_header}")
                origin = f"http://{parsed_host.netloc}"
            elif _is_allowed_origin(origin_header, host_header=host_header):
                parsed_origin = _is_valid_origin_url(origin_header)
                origin = f"{parsed_origin.scheme}://{parsed_origin.netloc}"
            else:
                origin = fallback_origin
            try:
                items, filtered_blocked, filtered_non_music = _search_youtube_public_internal(
                    query,
                    limit=limit,
                    embeddable_only=embeddable_only,
                    origin=origin,
                    music_only=True,
                )
                self.send_json(
                    HTTPStatus.OK,
                    {
                        "items": items,
                        "embeddableOnly": embeddable_only,
                        "musicOnly": True,
                        "filteredBlockedCount": filtered_blocked,
                        "filteredNonMusicCount": filtered_non_music,
                    },
                )
            except (urllib.error.URLError, TimeoutError, ValueError, json.JSONDecodeError) as error:
                self.send_json(
                    HTTPStatus.BAD_GATEWAY,
                    {"error": f"YouTube search could not be reached: {error}", "items": []},
                )
            return

        if not is_allowed_static_path(parsed.path):
            self.send_json(HTTPStatus.NOT_FOUND, {"error": "Not found."})
            return
        super().do_GET()

    def do_POST(self):
        if self._reject_cross_origin():
            return
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path == "/api/profile":
            try:
                body = self.read_json_body()
            except (ValueError, json.JSONDecodeError) as error:
                self.send_json(HTTPStatus.BAD_REQUEST, {"error": str(error)})
                return
            saved = save_profile_username(body.get("username", ""))
            if not saved:
                self.send_json(HTTPStatus.BAD_REQUEST, {"error": "Username must be 1 to 32 characters."})
                return
            self.send_json(HTTPStatus.OK, {"ok": True, **saved})
            return

        if parsed.path != "/api/search-history":
            self.send_json(HTTPStatus.NOT_FOUND, {"error": "Unknown endpoint."})
            return
        try:
            body = self.read_json_body()
        except (ValueError, json.JSONDecodeError) as error:
            self.send_json(HTTPStatus.BAD_REQUEST, {"error": str(error)})
            return
        result = record_search_event(
            body.get("query", ""),
            event_type=body.get("eventType", "search"),
            metadata=body,
        )
        if not result:
            self.send_json(HTTPStatus.BAD_REQUEST, {"error": "Query must be 2 to 120 characters."})
            return
        self.send_json(HTTPStatus.OK, {"ok": True, **result})

    def do_PATCH(self):
        if self._reject_cross_origin():
            return
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path != "/api/recommendations":
            self.send_json(HTTPStatus.NOT_FOUND, {"error": "Unknown endpoint."})
            return
        try:
            body = self.read_json_body()
        except (ValueError, json.JSONDecodeError) as error:
            self.send_json(HTTPStatus.BAD_REQUEST, {"error": str(error)})
            return
        if not save_custom_prefs(body):
            self.send_json(HTTPStatus.BAD_REQUEST, {"error": "Invalid preferences payload."})
            return
        self.send_json(HTTPStatus.OK, build_recommendations())

    def do_DELETE(self):
        if self._reject_cross_origin():
            return
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path != "/api/search-history":
            self.send_json(HTTPStatus.NOT_FOUND, {"error": "Unknown endpoint."})
            return
        params = urllib.parse.parse_qs(parsed.query)
        query = (params.get("query") or [None])[0]
        clear_search_history(query)
        self.send_json(HTTPStatus.OK, {"ok": True, **build_recommendations()})


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else PORT
    server = ThreadingHTTPServer((HOST, port), LowkeyHandler)
    print(f"Lowkey server listening on http://{HOST}:{port}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
