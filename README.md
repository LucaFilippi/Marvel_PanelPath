[English](README.md) · [Português (Brasil)](README.pt-BR.md)

# PanelPath

*Your comics. Your universe. Your journey.*

PanelPath is a free, open-source Android app by MOSAIK for keeping track of the comics you read. Pick Marvel or DC, find a series, and save the issues you want to read next. Each universe has its own library, sagas and ratings. Reading history, streaks and goals include both publishers. If existing goals differ for the same period, select which ones to keep.

[Download the Android beta](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.8.1-beta) · [What's new in 2.8.1](release%20notes/RELEASE_NOTES_2.8.1-beta.md) · [Changelog](CHANGELOG.md)

## From discovery to your shelf

| Choose a universe | Find a comic | Browse your library |
| :---: | :---: | :---: |
| [<img src="docs/screenshots/universe.png" width="220" alt="Marvel and DC selection cards">](docs/screenshots/universe.png) | [<img src="docs/screenshots/discover.jpeg" width="220" alt="Catalog results for Iron Man">](docs/screenshots/discover.jpeg) | [<img src="docs/screenshots/library.jpeg" width="220" alt="Saved series filtered by reading status">](docs/screenshots/library.jpeg) |

Search by series title or issue number, such as `Amazing Spider-Man #1`. Save a whole series as one library entry, add individual issues, or enter a comic by hand. Your saved collection, favorites, and reading queue are available offline.

## Follow a storyline and track your reading

| Build a saga | Rate an issue | See your activity |
| :---: | :---: | :---: |
| [<img src="docs/screenshots/sagas.jpeg" width="220" alt="Two custom sagas with progress bars">](docs/screenshots/sagas.jpeg) | [<img src="docs/screenshots/ratings-260.png" width="220" alt="Overall and Story at four stars, Interior Art at three and Cover Art at five">](docs/screenshots/ratings-260.png) | [<img src="docs/screenshots/activity.jpeg" width="220" alt="Reading activity chart and calendar">](docs/screenshots/activity.jpeg) |

- **Custom Library Folders.** Open **Library → Folders → + New Folder** to organize Marvel and DC together. Use **Add content** to select series and issues, or long-press a library card to choose several folders. A dash means only some selected items belong to that folder. Leave the checkbox untouched to keep those memberships.
- **Unorganized** shows series without a folder and saved issues whose parent series and issue both lack a folder. Each series is one direct entry. Add an issue separately to highlight it, even in the same folder. Removing an entry or deleting a folder leaves your comics and progress intact.
- **Library shortcuts.** Tap the magnifying glass to search titles and issue numbers. The three-dot menu next to the filters opens history, the queue and multi-select. Use **+** to add an issue manually.
- **Physical collection.** Tap **In collection** on an issue or use the book icon on its card. In **My Library**, open **Filters and sorting**, choose **Physical collection** and tap **Apply** to see the copies you own and the total for the current universe. Reading progress stays independent.
- **Sagas.** Put series and individual issues in reading order. If an issue appears in two sagas, marking it read updates both. **Continue Reading** opens the next unfinished issue.
- **Detailed Ratings.** Give **Overall**, **Story**, **Interior Art** and **Cover Art** separate scores from 0 to 5. Tap **×** to clear just one. Zero counts as a score. Leave any row blank, even Overall. Your old ratings stay under Overall.
- **PanelPath Wrapped.** Open **Dashboard → Collection** to see your top covers and series, five-star count and averages by publisher. Choose a reading year or all time. Each issue counts once per year, using its current scores. All time also includes covers you rated before reading. The cover minus interior average uses only issues with both scores. A five-star score paired with a lower one earns a spot in the comparison shelves.
- **Go to Next Unread** keeps your last read, next unread and progress at the top of the series. Tap the button to scroll to the highlighted issue. It stays closed and unread.
- **Dashboard.** Log first readings and rereads, explore the activity calendar, and compare your pace with a daily, weekly, monthly, or yearly goal. The forecast estimates when you might finish.
- **Reminders.** Set a daily goal under **Dashboard → Goals**, then enable smart or evening reminders under **Settings → Notifications**. Smart reminders learn from recent reading times. Both types check for unfinished daily goals across both publishers.

## Get started on Android

1. Open the [v2.8.1-beta release](https://github.com/LucaFilippi/Marvel_PanelPath/releases/tag/v2.8.1-beta), download the signed APK under **Assets**, and open it on Android 8.0 or newer. To keep your collection when upgrading, install over your previous official beta.
2. Choose English or Brazilian Portuguese, then select a universe. Choose guest access to try catalog search or start your library with a manual entry.
3. Switch universes in **Settings**. To check for another official build, open **Settings → Updates**. You can read the release notes before downloading the APK.

## Catalogs and backups

**Catalog search** needs an internet connection. In **Settings → Data providers**, choose the search order and whether to try another provider when one fails. Metron accepts a username and password, Grand Comics Database supports guest or account access, and Comic Vine uses a personal API key.

**Backups** work offline. Full JSON backups include empty folders and all memberships. Single-universe files include empty folders and the folders and links for that universe. Merging an older backup preserves your folders. Export both universes or just one as JSON, then preview the file before merging or restoring it. Restore creates a local safety copy and replaces only the universes in the file. New JSON backups include shared goals even for a single universe. Restoring them replaces those goals. The statistics CSV includes global activity and local series and ratings. The reading data CSV covers the active universe. Provider credentials stay on the device. PanelPath tracks your reading and does not host comic pages.

## Build from source

Open the project in Android Studio with Android SDK Platform 35 and JDK 17. The app uses Kotlin, Jetpack Compose, and Room. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
# With an emulator running or a device connected
./gradlew :app:connectedDebugAndroidTest
```

## Credits and license

MOSAIK develops PanelPath. The original code is available under the [MIT License](LICENSE). Marvel and DC trademarks and comic covers belong to their respective owners. Catalog records identify their source. GCD metadata uses [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) except where noted. Comic Vine data is used under its [API terms](https://comicvine.gamespot.com/api/).

[Report a bug or suggest a feature](https://github.com/LucaFilippi/Marvel_PanelPath/issues) · [Release notes](release%20notes)
