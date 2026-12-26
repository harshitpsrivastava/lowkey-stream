export const APP_VERSION = "v119";

export const SEARCH_PLATFORMS = [
  { id: "spotube", label: "Spotube", optionLabel: "Spotube (All open)", description: "Hybrid open-provider stream aggregator & Spotube Bridge", badge: "Spotube", category: "Open Streamer" },
  { id: "audius", label: "Audius", optionLabel: "Audius", description: "Full-length decentralized audio tracks & DJ mixes", badge: "Audius", category: "Open Audio" },
  { id: "archive", label: "Archive", optionLabel: "Internet Archive", description: "Public domain recordings, live concerts & open audio", badge: "Archive", category: "Open Archive" },
  { id: "radio", label: "Open Radio", optionLabel: "Open Radio", description: "24/7 live internet radio stations by region & mood", badge: "Open Radio · LIVE", category: "Live Radio" },
  { id: "podcasts", label: "Podcasts", optionLabel: "Open Podcasts", description: "Full-length podcast episodes, music shows & ambient feeds", badge: "Podcast", category: "Audio Feeds" },
  { id: "musicbrainz", label: "MusicBrainz", optionLabel: "MusicBrainz", description: "Open encyclopedia songs, releases & genre metadata", badge: "MusicBrainz", category: "Open Metadata" },
  { id: "catalog", label: "Catalog", optionLabel: "Music Catalog", description: "Fast song & album artwork metadata + 30s previews", badge: "Catalog", category: "Catalog" },
  { id: "jamendo", label: "Jamendo", optionLabel: "Jamendo", description: "Creative Commons indie tracks (uses optional Jamendo ID)", badge: "Jamendo", category: "CC Music" },
  { id: "youtube", label: "YouTube", optionLabel: "YouTube", description: "Restriction-free verified YouTube music & video search", badge: "YouTube", category: "Video & Music" },
  { id: "local", label: "Local", optionLabel: "Local library", description: "Offline downloads & your local device music folders", badge: "Local", category: "On Device" }
];

export const PLAYLIST_MOOD_PRESETS = {
  auto: { label: "Auto from name", query: "", badge: "AUTO MIX" },
  "2000s": { label: "2000s Nostalgia", query: "2000s hits throwback nostalgia", badge: "2000s" },
  romantic: { label: "Romantic Movies", query: "romantic movie soundtrack love songs", badge: "ROMANTIC" },
  "90s": { label: "90s Classics", query: "90s classic throwback hits", badge: "90s" },
  lofi: { label: "Lo-Fi Chill", query: "lofi chill study beats", badge: "LO-FI" },
  acoustic: { label: "Acoustic", query: "acoustic unplugged indie folk", badge: "ACOUSTIC" },
  party: { label: "Party & Dance", query: "dance party upbeat hits", badge: "PARTY" },
  night: { label: "Late Night", query: "late night r&b ambient drive", badge: "NIGHT" }
};

export const COLLAGE_KEYWORD_RULES = [
  [/\b2000s?\b|\b00s\b|nostalgi/i, "2000s hits throwback"],
  [/\b90s?\b|retro|classic/i, "90s classic hits"],
  [/romant|love|valentine|heart|pyaar|ishq/i, "romantic movie soundtrack love songs"],
  [/movie|cinema|soundtrack|film|ost\b|score/i, "movie soundtrack hits"],
  [/lofi|lo-fi|chill|study|focus|rain|coffee/i, "lofi chill beats"],
  [/acoust|unplug|folk|indie|sunday|morning/i, "acoustic indie unplugged"],
  [/party|dance|club|gym|workout|upbeat|cardio/i, "upbeat dance party hits"],
  [/night|sleep|dream|midnight|moon|ambient|drive/i, "late night chill drive"],
  [/sad|melanch|breakup|lonely/i, "emotional soulful ballad"]
];

export const THEME_ORDER = ["dark", "midnight", "ember", "light", "sand", "mist"];
export const THEME_PRESETS = {
  dark: {
    id: "dark",
    label: "Forest Lime",
    mode: "dark",
    themeColor: "#0c1210",
    swatches: ["#0c1210", "#141d19", "#c9ef77"]
  },
  midnight: {
    id: "midnight",
    label: "Midnight Indigo",
    mode: "dark",
    themeColor: "#0b101b",
    swatches: ["#0b101b", "#131b2c", "#7dd3fc"]
  },
  ember: {
    id: "ember",
    label: "Warm Ember",
    mode: "dark",
    themeColor: "#140f11",
    swatches: ["#140f11", "#1f171a", "#f4a27e"]
  },
  light: {
    id: "light",
    label: "Sage Ivory",
    mode: "light",
    themeColor: "#f3f5ef",
    swatches: ["#f3f5ef", "#ffffff", "#5b7d25"]
  },
  sand: {
    id: "sand",
    label: "Warm Sand",
    mode: "light",
    themeColor: "#f7f2ea",
    swatches: ["#f7f2ea", "#fffdf9", "#b85d38"]
  },
  mist: {
    id: "mist",
    label: "Nordic Mist",
    mode: "light",
    themeColor: "#eef3f8",
    swatches: ["#eef3f8", "#ffffff", "#2b6cb0"]
  }
};

export const userPlaylistColors = ["art-lime", "art-pink", "art-purple", "art-blue", "art-orange", "art-earth"];
export const PLAYLIST_THUMB_STYLES = ["vinyl", "cassette", "equalizer", "prism", "disco", "bolt"];

export const spotubeTrackColors = [
  "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)",
  "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)",
  "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)",
  "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)",
  "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)"
];

export const baseGlobalTracks = [
  { title: "Bloom", artist: "The Paper Kites", album: "twelvefour", duration: "3:42", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
  { title: "Show Me How", artist: "Men I Trust", album: "Show Me How", duration: "3:35", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
  { title: "Nothing's Gonna Hurt You Baby", artist: "Cigarettes After Sex", album: "I.", duration: "4:46", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
  { title: "Space Song", artist: "Beach House", album: "Depression Cherry", duration: "5:20", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
  { title: "Coffee", artist: "beabadoobee", album: "Coffee", duration: "2:07", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
];

export const baseGlobalPlaylists = [
  { name: "Slow mornings", count: "Stream via Spotube", color: "art-earth", art: "A SOFTER KIND OF SUNDAY", query: "slow morning" },
  { name: "The long way home", count: "Stream via Spotube", color: "art-blue", art: "TAKE YOUR TIME", query: "road trip" },
  { name: "Little love notes", count: "Stream via Spotube", color: "art-pink", art: "FOR THE FEELING", query: "acoustic love" },
  { name: "After hours", count: "Stream via Spotube", color: "art-purple", art: "WHEN THE WORLD GOES QUIET", query: "after hours" },
  { name: "Good things grow", count: "Stream via Spotube", color: "art-lime", art: "GROW AT YOUR OWN PACE", query: "ambient folk" },
  { name: "Golden hour", count: "Stream via Spotube", color: "art-orange", art: "ONE MORE SONG", query: "golden hour" }
];

export const regionalPresetCatalog = {
  global: {
    label: "Global",
    storeCode: "",
    styles: [],
    defaultStyles: [],
    hero: {
      artCaption: "a softer\nkind of sunday",
      label: "MADE FOR YOU",
      title: "Slow mornings,\nsoft landings.",
      subtitle: "Ease into the day with warm sounds and nowhere to be."
    },
    playlists: baseGlobalPlaylists,
    tracks: baseGlobalTracks
  },
  IN: {
    label: "India",
    storeCode: "IN",
    styles: ["Bollywood", "Tollywood", "Bhojpuri", "Punjabi", "Kollywood", "Hindi Indie"],
    defaultStyles: ["Bollywood", "Tollywood", "Bhojpuri"],
    hero: {
      artCaption: "indian music\nonly",
      titleVerb: "Indian",
      subtitle: "Only Indian playlists & tracks tuned to your chosen styles and era."
    },
    playlists: [
      { style: "Bollywood", name: "Bollywood Lofi", count: "India · Chill", color: "art-earth", art: "BOLLYWOOD LOFI", query: "bollywood hindi lofi" },
      { style: "Bollywood", name: "Bollywood Romance", count: "India · Romantic", color: "art-pink", art: "BOLLYWOOD LOVE", query: "bollywood hindi romantic" },
      { style: "Tollywood", name: "Tollywood Hits", count: "South India · Telugu", color: "art-blue", art: "TOLLYWOOD", query: "tollywood telugu hits" },
      { style: "Bhojpuri", name: "Bhojpuri Vibes", count: "India · Regional", color: "art-orange", art: "BHOJPURI", query: "bhojpuri hits" },
      { style: "Punjabi", name: "Punjabi & Indi-Pop", count: "North India · Beats", color: "art-lime", art: "PUNJABI HITS", query: "punjabi hindi hits" },
      { style: "Hindi Indie", name: "Hindi Indie & Sufi", count: "India · Acoustic", color: "art-purple", art: "HINDI INDIE", query: "hindi indie unplugged" },
      { style: "Kollywood", name: "Kollywood Tamil Mix", count: "South India · Tamil", color: "art-blue", art: "KOLLYWOOD", query: "kollywood tamil hits" }
    ],
    tracks: [
      { title: "Ranjha (Lofi Flip)", artist: "Jasleen Royal & Bollywood Lofi", album: "Bollywood Lofi", duration: "3:48", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Pehla Nasha", artist: "Udit Narayan & Sadhana Sargam", album: "Bollywood Classics", duration: "4:52", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Naatu Naatu", artist: "Rahul Sipligunj & Kaala Bhairava", album: "Tollywood Hits", duration: "3:35", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Tum Hi Ho", artist: "Arijit Singh", album: "Bollywood Hits", duration: "4:22", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Saibo (Lofi Flip)", artist: "Sachin-Jigar & Shreya Ghoshal", album: "Bollywood Chill", duration: "3:29", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
    ]
  },
  US: {
    label: "United States",
    storeCode: "US",
    styles: ["Pop & R&B", "Hip-Hop", "Indie Rock", "Country", "US Lo-Fi"],
    defaultStyles: ["Pop & R&B", "Indie Rock"],
    hero: {
      artCaption: "us stateside\nonly",
      titleVerb: "US",
      subtitle: "Only American Pop, R&B, Hip-Hop & Indie Rock — filtered to your era."
    },
    playlists: [
      { style: "Indie Rock", name: "US Indie Mornings", count: "United States · Indie", color: "art-earth", art: "US INDIE", query: "us indie rock morning" },
      { style: "Pop & R&B", name: "American R&B & Soul", count: "United States · Soul", color: "art-pink", art: "US R&B", query: "american r&b soul" },
      { style: "Hip-Hop", name: "US Hip-Hop & Rap", count: "United States · Beats", color: "art-lime", art: "US HIP-HOP", query: "american hip hop rap" },
      { style: "US Lo-Fi", name: "West Coast Lo-Fi", count: "United States · Chill", color: "art-purple", art: "WEST COAST", query: "west coast lofi beats" },
      { style: "Country", name: "Nashville Acoustic", count: "United States · Folk", color: "art-blue", art: "COUNTRY US", query: "american country acoustic" },
      { style: "Pop & R&B", name: "Stateside Pop Rotation", count: "United States · Pop", color: "art-orange", art: "US POP", query: "american pop hits" }
    ],
    tracks: [
      { title: "Nights", artist: "Frank Ocean", album: "Blonde", duration: "5:07", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Dreams", artist: "Fleetwood Mac", album: "Rumours", duration: "4:14", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Mr. Brightside", artist: "The Killers", album: "Hot Fuss", duration: "3:42", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "All Too Well", artist: "Taylor Swift", album: "Red", duration: "5:29", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Crazy in Love", artist: "Beyoncé", album: "Dangerously in Love", duration: "3:56", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
    ]
  },
  GB: {
    label: "United Kingdom",
    storeCode: "GB",
    styles: ["UK Indie", "Britpop", "UK Garage", "London Lo-Fi"],
    defaultStyles: ["UK Indie", "UK Garage"],
    hero: {
      artCaption: "british sound\nonly",
      titleVerb: "UK",
      subtitle: "Only British Indie, Britpop & UK Garage — tuned to your chosen era."
    },
    playlists: [
      { style: "London Lo-Fi", name: "London Rainy Lo-Fi", count: "UK · Chill", color: "art-blue", art: "LONDON LOFI", query: "uk chillhop lofi" },
      { style: "Britpop", name: "Britpop Guitars", count: "UK · Anthem", color: "art-orange", art: "BRITPOP", query: "britpop british rock" },
      { style: "UK Garage", name: "UK Garage & Two-Step", count: "UK · Beats", color: "art-lime", art: "UK GARAGE", query: "uk garage electronic" },
      { style: "UK Indie", name: "British Acoustic", count: "UK · Indie", color: "art-earth", art: "UK INDIE", query: "british indie acoustic" },
      { style: "UK Indie", name: "Manchester After Hours", count: "UK · Late Night", color: "art-purple", art: "AFTER HOURS", query: "british ambient indie" },
      { style: "London Lo-Fi", name: "Sunday Tea Mix", count: "UK · Soft", color: "art-pink", art: "SUNDAY MIX", query: "british folk chill" }
    ],
    tracks: [
      { title: "Yellow", artist: "Coldplay", album: "Parachutes", duration: "4:26", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Wonderwall", artist: "Oasis", album: "(What's the Story) Morning Glory?", duration: "4:18", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "505", artist: "Arctic Monkeys", album: "Favourite Worst Nightmare", duration: "4:13", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Strong", artist: "London Grammar", album: "If You Wait", duration: "4:35", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Flowers", artist: "Sweet Female Attitude", album: "UK Garage Classics", duration: "3:49", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
    ]
  },
  KR: {
    label: "South Korea",
    storeCode: "KR",
    styles: ["K-Pop", "K-R&B", "K-Indie", "K-Drama OST"],
    defaultStyles: ["K-Pop", "K-R&B"],
    hero: {
      artCaption: "seoul sound\nonly",
      titleVerb: "Korean",
      subtitle: "Only K-Pop, K-R&B, K-Indie & K-Drama OST — no mixed regions."
    },
    playlists: [
      { style: "K-R&B", name: "Seoul Midnight K-R&B", count: "South Korea · Night", color: "art-purple", art: "SEOUL K-R&B", query: "korean r&b chill" },
      { style: "K-Pop", name: "K-Pop Rotation", count: "South Korea · Pop", color: "art-pink", art: "K-POP", query: "korean kpop hits" },
      { style: "K-Drama OST", name: "K-Drama OST Ballads", count: "South Korea · Romantic", color: "art-earth", art: "K-DRAMA OST", query: "kdrama ost ballad" },
      { style: "K-Indie", name: "K-Indie & Acoustic", count: "South Korea · Indie", color: "art-lime", art: "K-INDIE", query: "korean indie acoustic" },
      { style: "K-R&B", name: "Seoul Cafe Lo-Fi", count: "South Korea · Study", color: "art-blue", art: "SEOUL LOFI", query: "korean lofi chill" },
      { style: "K-Pop", name: "Seoul Pop Classics", count: "South Korea · Favorites", color: "art-orange", art: "SEOUL POP", query: "korean pop classics" }
    ],
    tracks: [
      { title: "Spring Day", artist: "BTS", album: "K-Pop Essentials", duration: "4:34", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "instagram", artist: "DEAN", album: "Seoul K-R&B", duration: "4:15", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Through the Night", artist: "IU", album: "K-Indie Acoustic", duration: "4:13", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Love Story", artist: "Bolbbalgan4", album: "Seoul Cafe", duration: "3:29", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Palette", artist: "IU", album: "K-Pop Favorites", duration: "3:37", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
    ]
  },
  JP: {
    label: "Japan",
    storeCode: "JP",
    styles: ["J-Pop", "City Pop", "Anime Lo-Fi", "Japanese Indie"],
    defaultStyles: ["City Pop", "Anime Lo-Fi"],
    hero: {
      artCaption: "tokyo sound\nonly",
      titleVerb: "Japanese",
      subtitle: "Only City Pop, J-Pop, Anime Lo-Fi & Japanese Indie — no mixed regions."
    },
    playlists: [
      { style: "City Pop", name: "Tokyo City Pop", count: "Japan · Groove", color: "art-orange", art: "CITY POP", query: "japanese city pop" },
      { style: "Anime Lo-Fi", name: "Anime Study Lo-Fi", count: "Japan · Focus", color: "art-blue", art: "ANIME LOFI", query: "anime lofi japanese chill" },
      { style: "J-Pop", name: "J-Pop Wave", count: "Japan · Pop", color: "art-lime", art: "J-POP", query: "japanese jpop hits" },
      { style: "City Pop", name: "Shibuya Night Drive", count: "Japan · Late Night", color: "art-purple", art: "SHIBUYA NIGHT", query: "japanese synth city pop" },
      { style: "Anime Lo-Fi", name: "Kyoto Ambient Piano", count: "Japan · Calm", color: "art-earth", art: "KYOTO CALM", query: "japanese piano ambient" },
      { style: "Japanese Indie", name: "Shimokita Indie", count: "Japan · Indie", color: "art-pink", art: "J-INDIE", query: "japanese indie rock" }
    ],
    tracks: [
      { title: "Plastic Love", artist: "Mariya Takeuchi", album: "Tokyo City Pop", duration: "4:51", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Stay With Me", artist: "Miki Matsubara", album: "Shibuya Night", duration: "5:12", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Aruarian Dance", artist: "Nujabes", album: "Anime Lo-Fi", duration: "4:10", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Lemon", artist: "Kenshi Yonezu", album: "J-Pop Essentials", duration: "4:15", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Yoru ni Kakeru", artist: "YOASOBI", album: "Tokyo Pop", duration: "4:21", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
    ]
  },
  LATAM: {
    label: "Latin America",
    storeCode: "MX",
    styles: ["Latin Pop", "Reggaeton", "Bossa Nova", "Latin Rock"],
    defaultStyles: ["Latin Pop", "Bossa Nova"],
    hero: {
      artCaption: "latin rhythm\nonly",
      titleVerb: "Latin",
      subtitle: "Only Latin Pop, Bossa Nova, Reggaeton & Rock en Español — no mixed regions."
    },
    playlists: [
      { style: "Bossa Nova", name: "Rio Bossa Mornings", count: "LatAm · Acoustic", color: "art-earth", art: "BOSSA NOVA", query: "bossa nova brazilian chill" },
      { style: "Latin Pop", name: "Latin Pop Romántico", count: "LatAm · Romantic", color: "art-pink", art: "LATIN POP", query: "latin pop romantic" },
      { style: "Reggaeton", name: "Reggaeton & Urbano", count: "LatAm · Urbano", color: "art-orange", art: "URBANO", query: "reggaeton urbano latino" },
      { style: "Latin Rock", name: "Rock en Español", count: "LatAm · Rock", color: "art-purple", art: "ROCK LATINO", query: "rock en espanol" },
      { style: "Bossa Nova", name: "Latin Lo-Fi Sunset", count: "LatAm · Chill", color: "art-lime", art: "LATIN LOFI", query: "latin lofi guitar" },
      { style: "Latin Pop", name: "Bogotá Late Night", count: "LatAm · Indie", color: "art-blue", art: "LATIN INDIE", query: "latin indie chill" }
    ],
    tracks: [
      { title: "De Música Ligera", artist: "Soda Stereo", album: "Rock en Español", duration: "3:32", color: "linear-gradient(140deg,#c69caa,#796d8c 56%,#393d58)", symbol: "✦", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Hasta La Raíz", artist: "Natalia Lafourcade", album: "Latin Acoustic", duration: "3:41", color: "linear-gradient(140deg,#bfd0b1,#84977b 54%,#394a41)", symbol: "◌", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Garota de Ipanema", artist: "Stan Getz & João Gilberto", album: "Bossa Nova", duration: "5:24", color: "linear-gradient(140deg,#e6c19a,#a77b62 55%,#43534b)", symbol: "✳", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Antología", artist: "Shakira", album: "Latin Pop Classics", duration: "4:14", color: "linear-gradient(140deg,#c5a5a1,#796f7c 53%,#41404a)", symbol: "☾", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null },
      { title: "Rayando El Sol", artist: "Maná", album: "Rock Latino", duration: "4:11", color: "linear-gradient(140deg,#c99a72,#a5634e 54%,#4b3835)", symbol: "☕", provider: null, sourceUrl: null, rightsHolder: null, licenseName: null, licenseUrl: null, redistributionAllowed: null }
    ]
  }
};
