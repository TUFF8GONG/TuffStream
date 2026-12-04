# TuffStream IPTV & Fin Player

**A modern, glass-styled Android player for IPTV and Jellyfin — live TV, movies, series, music and sports info in one app.**

TuffStream connects to your own Xtream Codes provider, M3U playlist or Jellyfin server and gives you a fast, beautiful, frosted-glass interface built with Jetpack Compose. It works on phones, tablets and Android TV.

<p align="center">
  <img src="docs/screenshots/live.png" width="260" alt="Live TV">
  <img src="docs/screenshots/movies.png" width="260" alt="Movies with IMDb ratings">
  <img src="docs/screenshots/series.png" width="260" alt="Series page">
</p>

> TuffStream is a player only. It does not provide, host or sell any content. You bring your own sources.

---

## ✨ Features

### 📺 Sources
- **Xtream Codes** (live, movies, series), **M3U / M3U8** playlists and **Jellyfin** servers
- Multiple accounts, quick account switching
- Everything you add stays on your device

### 🎬 Live TV, Movies & Series
- Fast browsing with categories, search and favorites
- **A–Z fast scroller** with a large magnifier bubble, plus an **Az / New** sort toggle for providers that list newest first (the alphabet strip turns into a draggable scroll bar in "New" mode)
- **IMDb ratings** on posters and detail pages, for both IPTV and Jellyfin
- **Series pages** with a full-screen frosted cover backdrop, glass episode rows and duplicate-episode hiding
- Live channel list with **EPG** (program info) and channel logos

### 🎵 Jellyfin Music
- Dedicated **Music** tab with albums and singles
- Full-screen frosted album art, Spotify-style Now Playing screen with queue
- **Background playback**, gapless transitions and a media notification with lock-screen controls, powered by Google **Media3**

### ⚽ Sports Info
- Match-day screen with date picker, scores and kick-off times
- **Football** front and center, plus EuroLeague basketball

### 🪟 Design
- Frosted-glass pill buttons and panels everywhere
- Light and dark themes plus **Purple / Red / Gold** accent themes
- Smooth splash animation, large-font friendly layouts
- Interface translated into many languages

### 📡 Android TV
- Full **D-pad / remote control** navigation across every menu
- Visible focus ring, simplified player controls (OK to show controls, ◀ ▶ to seek, ▲ ▼ to switch channels, number keys to jump to a channel)
- Leanback launcher banner

### ▶️ Playback
- Powered by **libVLC** for wide codec and stream support
- Landscape player with simple, touch-friendly controls

---

## 🖼 Screenshots

All channel, movie and series names in the screenshots are fictional demo content.

<p align="center">
  <img src="docs/screenshots/sports.png" width="230" alt="Sports info">
  <img src="docs/screenshots/menu.png" width="230" alt="Accounts, themes, languages">
  <img src="docs/screenshots/add.png" width="230" alt="Add account">
  <img src="docs/screenshots/themes.png" width="230" alt="Themes">
</p>

<p align="center">
  <img src="docs/screenshots/player.png" width="480" alt="Player">
  <img src="docs/screenshots/landscape.png" width="480" alt="Landscape Live TV">
</p>

---

## 📥 Installation

1. Open the [**Releases**](../../releases) page and download the latest `TuffStream-vX.Y.Z.apk`.
2. Open the file on your device and allow installation from this source if Android asks.
3. Updates install over the previous version without losing your data.

**Requirements:** Android 7.0 (API 24) or newer.

---

## 🚀 Getting started

1. Launch the app and add an account: Xtream Codes, M3U URL or Jellyfin server.
2. Browse Live TV, Movies, Series or Music from the glass pill bar at the bottom.
3. Tap any item to play. Long lists get the A–Z scroller automatically.

---

## 🛠 Built with

Kotlin · Jetpack Compose · Material 3 · libVLC · Media3 · Coil · GitHub Actions

---

## ⚠️ Disclaimer

TuffStream does not include any channels, streams or media. The developer is not responsible for the content you access with it. Please use only sources you are legally allowed to use.

## 📄 License

Copyright © 2026 TuffStream. **All rights reserved.**

This is proprietary software, distributed in binary form only. You may install and use the official releases for personal, non-commercial use. You may not copy, modify, redistribute, re-package, sell, reverse engineer or create derivative works of the app or its assets. See [LICENSE](LICENSE) for the full terms.
