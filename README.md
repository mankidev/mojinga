<p align="center"><img src="docs/logo.png" width="112" alt="Mojinga logo"></p>

<h1 align="center">Mojinga</h1>

<p align="center">An Android browser with one search box for Google, Bing, DuckDuckGo, Yandex, Yep and Mwmbl.</p>

<p align="center">
  <a href="https://github.com/mankidev/mojinga/releases/latest"><img src="https://img.shields.io/github/v/release/mankidev/mojinga?color=a3e635" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/mankidev/mojinga?color=4b5563" alt="License"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-4b5563" alt="Android 8.0 or newer">
</p>

<p align="center"><img src="docs/home.png" width="260" alt="Mojinga home screen with the address bar and the search box"></p>

## Download

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/mankidev/mojinga"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54"></a>

Get the APK from [Releases](https://github.com/mankidev/mojinga/releases/latest), or add Mojinga to Obtainium to get updates. Each release comes with a `SHA256SUMS` file.

Signing certificate SHA-256:

```
a0:06:76:8b:a8:bb:82:fa:75:31:d7:67:97:ff:d1:47:e4:f4:1d:4c:df:f7:55:36:23:c1:82:5e:ff:6e:ef:72
```

## Features

### Search

- Results from six engines in one list, taken in turn from each engine's own order
- Content farms, dead pages and results that miss your words are left out
- Small websites from the [quietweb](https://github.com/mankidev/quietweb) index, searched on the phone
- Sites linked from the top results, and searches inside the sites you found
- Links from curated awesome lists on GitHub that match your topic
- A query that is the name of a site puts that site first
- The search starts while you type, so results are often ready when you press Enter
- Related searches built from the tag and category pages of the sites in your results, run for you as you scroll
- Similar images: tap a picture in the Images tab, Google Lens finds matches and the phone sorts them by how close the thumbnails look

### Privacy and safety

- Ads and trackers blocked with EasyList, EasyPrivacy and the uBlock Origin lists: requests, ad slots hidden on the page, ad scripts stopped before they run, and pop-ups or redirects the tapped link did not ask for
- Cookie banners answered with "reject all" through DuckDuckGo's autoconsent
- Tracking parameters such as `utm_source`, `fbclid` and `gclid` removed from links before the page opens, and the Global Privacy Control signal sent to sites
- Malware and phishing lists downloaded once a day, with a warning page before a listed site opens
- Downloads and jumps to another site only start after you tap something
- A download dialog with the file name, size and source, and a warning for apps and programs
- Camera, microphone, location, notification and file upload requests refused
- The shield next to the address shows what the current site asked for
- Forget everything and close, in the menu, clears tabs, cookies, history and cache

### Tracker test

| | Mojinga | Firefox + uBlock Origin + Privacy Badger |
|---|---|---|
| Score | 90 | 86 |
| Third-party cookies | blocked | kept |
| Link parameters removed | `utm_source`, `utm_medium`, `utm_campaign`, `fbclid`, `gclid`, `msclkid` | `fbclid`, `gclid`, `msclkid` |
| Left after closing | nothing | cookie, IndexedDB |
| WebRTC local IP | visible | hidden |

### Browsing

- Long press a link to open it in a background tab, preview it in a sheet, copy, share or download it
- Find in page, desktop site, page translation, and JavaScript off for a single site
- English, Turkish, German, French, Spanish, Portuguese and Russian, following the phone language

## How search works

<p align="center"><img src="docs/architecture.png" alt="Search flow diagram"></p>

Mwmbl answers a plain request from the app. Google and the others only answer a real browser, so Mojinga opens them in a hidden page and reads the results from there. That page never signs in, and its cookies are wiped each time the app starts, apart from the ones that keep your cookie banner answer and the safe search setting. Each engine still sees your query and your IP address.

To find tags and linked sites, the app also opens a few of the top result pages itself. The quietweb index is downloaded from GitHub once a week, only on Wi-Fi.

## Permissions

- `INTERNET`: loads pages and search results.
- `ACCESS_NETWORK_STATE`: tells Mojinga when you are on mobile data. Then it loads fewer pages ahead, runs fewer related searches and skips the large phishing list.

Downloads go to the Download folder through Android's download manager, so Mojinga needs no storage permission.

## Build

On Android with [Termux](https://termux.dev):

```sh
pkg install openjdk-21 aapt2 apksigner zip unzip
./tools/fetch.sh
./build.sh
```

The APK lands in `build/mojinga.apk`, signed with a local debug key. For a release build, point `MOJINGA_SIGNING_ENV` at a file that sets `MOJINGA_KEYSTORE`, `MOJINGA_KEY_ALIAS` and `MOJINGA_KS_PASS`.

## License

GPL-3.0-or-later. Third-party components are listed in [NOTICE](NOTICE).

Mojinga is not affiliated with Google, Microsoft, DuckDuckGo, Yandex, Yep or Mwmbl.
