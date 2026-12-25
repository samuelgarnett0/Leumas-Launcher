# Leumas Launcher

A cinematic home screen for the Galaxy Z Fold 8. Every app is a cover, the one you pick fills a hero banner, and live channels, matches and what you were watching sit on the same screen. Kotlin, Jetpack Compose, Material 3. No ads, no accounts, no tracking.

**Unfolded:** a wide hero, a row of 2:3 posters, and 16:9 shelves for Continue, Live now, Sport, MeeTube and Recently opened.
**Folded:** a compact hero, a two-column poster grid and a floating frosted dock.

## Get it on the phone

**Ready-made:** open the newest run under this repository's **Actions** tab, download `leumas-launcher-apk`, unzip it and open the APK on the phone.

**Build it yourself**, in Android Studio, or in a Codespace (which installs the Android SDK for you):

```
./gradlew assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`. It needs JDK 17 or later, and Android 12 or later on the phone.

> Debug APKs are signed by the machine that built them. If Android refuses an update, the last one came from a different machine: uninstall first. That clears your sorting and pinned artwork.

Then open **Settings › Make it my home screen**.

## Set it up

1. **Artwork.** Covers are found without a key, over the first several minutes, because the free services limit how fast they can be asked. For far better ones, make a free API key at [steamgriddb.com](https://www.steamgriddb.com/profile/preferences/api) and paste it in Settings. Hold any app to change its poster, banner or logo: browse results, paste a link or use a photo. Your choices are never replaced.
2. **Sort your apps.** Tap the swipe icon. First left to bin or right to keep, then left or right between two categories. Swipe up for neither, and the app comes back with the other two. Binning only hides an app; nothing is uninstalled unless you ask, and Android checks with you first. Undo goes back as far as you like.
3. **Live TV from Nuvio + IPTV.** In Nuvio, export the Live TV backup to a file, then choose that file in Settings › Live TV. Playlists, guide, favourites, recent channels and hidden groups come across. Export over the same file later and the launcher picks up the changes. A playlist link works too.
4. **Sport.** Pick your competitions in Settings. Scores can be hidden.
5. **Continue watching.** Allow notification access in Settings. The launcher reads only what a media player says is playing, and keeps it on the phone.

### What opens where

| | Opens |
|---|---|
| Channel or match | That channel or match, in builds that accept `nuvio://livetv/…` links (Nuvio + IPTV and Nuvio + IPTV Mobile). Other Nuvio builds just open. |
| MeeTube shelf | The video. MeeTube shares its MeeTune picks and recents with other apps, but not video history or subscriptions, so videos in progress come from Continue watching. |

Links the launcher uses are in [`NuvioLinks.kt`](app/src/main/java/com/leumas/launcher/data/live/NuvioLinks.kt), if your fork's differ.

## Where artwork comes from

In order: SteamGridDB, Steam's library art (games), Wikidata and Wikimedia Commons logos, Google image search (only with your own key), then the app's store artwork. If nothing fits or the phone is offline, the app's own icon is set under glass on a mesh of its colours, and the search runs again later. Pictures are stored on the phone. App names are sent to these services in order to search them.

## Finding your way around the code

| Folder | What's in it |
|---|---|
| `ui/home`, `ui/drawer` | Home for both postures, and search |
| `ui/sorter` | The swipe sorter; its rules are in `SortSession` |
| `ui/art`, `data/art` | The artwork picker and the cover art resolver |
| `ui/live`, `data/live` | Playlists, guide, Nuvio backup and links, fixtures |
| `data/media` | MeeTube, and Continue watching |
| `data/db`, `data/settings` | What's remembered |

`./gradlew testDebugUnitTest` runs the tests, which open every screen at both Fold sizes and save pictures to `app/build/screens`. `LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveServicesTest*'` checks the real sport and artwork services.

The typeface is [Outfit](https://github.com/Outfitio/Outfit-Fonts), under the SIL Open Font Licence. Artwork belongs to its owners.
