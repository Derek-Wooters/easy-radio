# Easy Radio

A native Android app that combines live internet radio with a full podcast player — one home screen for both, with first-class support for **Android Auto** and a companion **Wear OS** app.

<p align="center">
  <img src="docs/designs/2a-home-discover-light.png" width="220" alt="Home screen" />
  <img src="docs/designs/6a-now-playing-podcast-light.png" width="220" alt="Now Playing (podcast)" />
  <img src="docs/designs/3a-now-playing-radio-light.png" width="220" alt="Now Playing (radio)" />
</p>

## Features

**Radio**
- Browse and search live stations (via [Radio-Browser](https://www.radio-browser.info/)), filter by city/genre
- Curated presets, one-tap favoriting
- Home-screen genre discovery based on interests picked during onboarding

**Podcasts**
- Search and subscribe (via Apple's iTunes Search API, or your own [podcast-api](https://github.com/Derek-Wooters/podcast-api) server), paginated episode lists for shows with large back-catalogs
- Resume-where-you-left-off, adjustable playback speed, draggable seek bar
- Downloads for offline listening, an "Up Next" queue, playlists
- **OPML import/export** to migrate subscriptions to/from other podcast apps
- **Podcasting 2.0 chapters** — tappable chapter markers on the seek bar, when a feed publishes them
- **Transcript view** — full-screen scrollable transcript, when a feed publishes one
- **New-episode notifications** and optional **auto-download**, checked periodically in the background
- **Sleep timer**, configurable skip-back/skip-forward intervals, **trim silence** and **voice boost** playback options

**Everywhere**
- **Android Auto / Automotive OS**: a full browse tree (Radio → stations, Podcasts → episodes) and playback controls, no phone screen required
- **Wear OS companion app**: control playback from the wrist
- A home-screen widget showing what's playing with play/pause and skip-forward
- Per-day **listening stats** (today / this week)
- Light/dark/system theme

See [`docs/future-enhancements.md`](docs/future-enhancements.md) for ideas that were scoped out (e.g. switching podcast search to a more typo-tolerant backend, cloud sync across devices).

## Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose (Compose for Wear OS on the watch) |
| Playback | Media3 `ExoPlayer` as the playback engine, with a hand-rolled legacy `MediaSessionCompat`/`PlaybackStateCompat` session (not Media3's `MediaLibraryService`) for bit-exact control over what remote surfaces advertise — needed to get real Wear OS media-card support working |
| Local storage | Room |
| Async | Kotlin Coroutines + Flow |
| Networking | Retrofit + OkHttp + kotlinx.serialization (Radio-Browser, iTunes Search), a hand-rolled SAX parser for podcast RSS/OPML/chapters/transcripts |
| Background work | WorkManager (periodic new-episode checks) |
| Home-screen widget | Glance |
| Dependency wiring | A small manual DI object (`EasyRadioGraph`) rather than a DI framework |

## Project structure

Multi-module Gradle project:

```
app/            Phone UI, playback service, Android Auto browse tree, widget
wear/           Wear OS companion app
core/model/     Plain Kotlin data models shared across modules
core/network/   Retrofit/OkHttp API clients, RSS/OPML/chapters/transcript parsing
core/database/  Room entities/DAOs and repositories
core/media/     Playback-adjacent pure logic (sleep timer, browse tree, state mapping)
docs/           Design references, tech-stack notes, future-enhancements log
```

## Building

```
./gradlew :app:assembleDebug
```

Requires a `local.properties` with your Android SDK location (standard Android Studio setup). No API keys are needed — Radio-Browser and the iTunes Search API are both key-less.

## Self-hosted podcast search (optional)

Apple's podcast search often misses partial or misspelled names. To get better results, you can
run your own search server with [podcast-api](https://github.com/Derek-Wooters/podcast-api), a
small Go service built on the free [Podcast Index](https://podcastindex.org) database.

1. Set up the server by following the
   [podcast-api README](https://github.com/Derek-Wooters/podcast-api#readme). It includes scripts
   for Debian with Tailscale, and needs about 20 GB of free disk.
2. Make sure your phone can reach it over **https** (Android blocks plain http).
3. Add the address to `local.properties`, then rebuild the app:

       podcastApiUrl=https://your-server.example:8443

Without this setting the app uses Apple's search. With it, Apple is still used when your server
can't be reached or has no match.

## Testing

```
./gradlew :core:model:test :core:network:test :core:database:testDebugUnitTest :core:media:testDebugUnitTest :app:testDebugUnitTest
```

## License

Mozilla Public License 2.0 — see [`LICENSE`](LICENSE).
