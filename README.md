# Leumas Launcher

A home screen for the Galaxy Z Fold 8, laid out to match Nuvio + IPTV, so going between the two feels like one app. A full-width hero moves through your favourites, your teams' matches and what's new. Below it, every category is a carousel you can change. Kotlin, Jetpack Compose, Material 3. No ads, no accounts, no tracking.

**Folded, and unfolded held tall:** the dock floats at the bottom and shrinks as you scroll.
**Unfolded held wide:** the dock is the small bar at the top, because that's where Nuvio puts its own.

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
3. **Live TV from Nuvio + IPTV.** In Nuvio, export the Live TV backup to a file, then choose that file in Settings › Live TV. Playlists, guides, favourites, and everything arranged there (your own groups, renamed channels and groups, logos, order and what you hid) come across. Export over the same file later and the launcher picks up the changes. Accounts with a server, username and password come across this way too. You can also choose **Sign in** or **Playlist link** instead, but then Nuvio opens on its home page rather than on the channel. If something can't be loaded, the reason is shown under its name.
4. **Sport.** Pick your teams and competitions in Settings. Nuvio's backup brings your teams with it. Scores can be hidden.
5. **Continue watching.** Allow notification access in Settings. The launcher reads only what a media player says is playing, and keeps it on the phone.

6. **Rows.** Hold a row's title, or open Settings › Rows, to rename, move, hide or resize it, or to switch its cards between poster, wide and square. **Add widgets** and **Add a row of apps** make your own rows.
7. **Folders.** One card that opens to show apps, films and series. Add one from a row's page, or hold an app and choose Folder. Common genres are built in. For one service, such as Netflix, paste the link of an add-on that lists it.
8. **Names.** Hold an app and choose Rename. An empty name brings the original back.
9. **MeeTube.** MeeTube Music fills itself. MeeTube can't share your subscriptions, so add the channels you want to see in Settings.

### Opening Nuvio without a break

The dock is the size, shape and position of Nuvio's bar, and Nuvio fades in over it. When Nuvio is already running, the page simply appears. After it has been fully closed, Nuvio plays its own opening animation, which a launcher can't skip. To keep it running, open Recents, tap Nuvio's icon and choose **Keep open**.

### What opens where

| | Opens |
|---|---|
| Channel or match | That channel or match, in builds that accept `nuvio://livetv/…` links (Nuvio + IPTV and Nuvio + IPTV Mobile). Other Nuvio builds just open. |
| Film or series | Its page in Nuvio. |
| MeeTube rows | The video or song. |

Links the launcher uses are in [`NuvioLinks.kt`](app/src/main/java/com/leumas/launcher/data/live/NuvioLinks.kt) and are also read from whichever Nuvio is installed.

## Where artwork comes from

In order: SteamGridDB, Steam's library art (games), Wikidata and Wikimedia Commons logos, Google image search (only with your own key), then the app's artwork on Google Play and the App Store. Logos also come from SVG Logos, Simple Icons, Dashboard Icons and Lobe Icons (all free, no key). Hold an app to choose for yourself: the picker adds posters, banners and logos drawn from the app's own symbol and colour, and **Search the web**, where you hold any picture to use it. If nothing fits or the phone is offline, the app's own icon is set under glass on a mesh of its colours, and the search runs again later. Pictures are stored on the phone. App names are sent to these services in order to search them.

## Finding your way around the code

| Folder | What's in it |
|---|---|
| `ui/home`, `ui/drawer` | Home for both postures, and search. `Dock.kt` holds Nuvio's measurements |
| `ui/folder`, `ui/settings` | Folders, rows and settings |
| `ui/sorter` | The swipe sorter; its rules are in `SortSession` |
| `ui/art`, `data/art` | The artwork picker and the cover art resolver |
| `ui/live`, `data/live` | Playlists, guide, Nuvio backup and links, fixtures |
| `data/media` | MeeTube, new films and series, add-on lists, and Continue watching |
| `data/db`, `data/settings` | What's remembered |

`./gradlew testDebugUnitTest` runs the tests, which open every screen at both Fold sizes and save pictures to `app/build/screens`. `LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveServicesTest*'` checks the real sport and artwork services.

The typeface is [Outfit](https://github.com/Outfitio/Outfit-Fonts), under the SIL Open Font Licence. Artwork belongs to its owners.
