# Aeri Mobile (Android)

> **Status:** Under aktiv utveckling (*in development*).

En native Android-musikspelare byggd i **Kotlin + Jetpack Compose + Media3 (ExoPlayer)**, inspirerad av [Aeri (ytm-rs)](https://github.com/grapedjuice/ytm-rs) — med fokus på att **importera spellistor från Spotify & YouTube, ladda ner dem och lyssna helt offline**.

## Funktioner

- **YouTube Music-sökning & strömning:** Sök låtar direkt via Innertube och strömma ljud via inbyggd `NewPipeExtractor` + `ExoPlayer` (med bakgrundsuppspelning & låsskärmskontroller via `MediaSessionService`).
- **Importera spellistor:**
  - Publika **Spotify-spellistlänkar** (`https://open.spotify.com/playlist/...`) & **Spotify JSON-export** (`Playlist1.json` / `YourLibrary.json`)
  - Publika **YouTube & YouTube Music-spellistor** (`youtube.com/playlist?list=...`)
- **Offline-nedladdningar (`WorkManager`):** Ladda ner enskilda låtar eller hela spellistor i bakgrunden (med val för **Endast Wi‑Fi** i inställningar) och spela lokalt utan internet.
- **Aeri-teman & design:** Innehåller Aeris temaförinställningar (*Classic*, *Dynamic*, *Apple Music*, *Glassy Blur*, *Darky*, *Fluent*, *Spotifont*, *Minimal*), genomskinlig glaseffekt och dynamisk accentfärg från låtens omslagsbild.
- **Låttext & Kö:** Synkad låttext via `lrclib.net` (klicka på valfri rad för att hoppa), Shuffle, Loop (**Av / Alla / En låt**) och redigerbar uppspelningskö.

## Bygg & kör

Öppna `aeri-android` i Android Studio eller bygg med Gradle:

```bash
gradle assembleDebug
```

Den färdiga APK-filen hamnar i `app/build/outputs/apk/debug/app-debug.apk`.
