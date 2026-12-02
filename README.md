<p align="center"><img src="docs/logo.png" width="128" alt="Mojinga logo"></p>

# Mojinga

Mojinga is an Android browser. Its search box sends your query to Google, Bing, DuckDuckGo, Yandex, Yep and Mwmbl at the same time and shows their answers as one list.

<p align="center"><img src="docs/home.png" width="280" alt="Mojinga home screen with the address bar and the search box"></p>

## What happens when you search

Mwmbl answers a plain request from the app. Google and the others only answer a real browser, so Mojinga opens them in a hidden page and reads the results from there. That page never signs in. Its cookies are wiped each time the app starts, except the ones that keep your cookie banner answer and the safe search setting.

Each engine still sees your query and your IP address.

The answers are merged by how many engines agree, so pages that several engines found move up. Forums and small sites get room near the top, and content farms and the big social platforms move down. When your query is the name of a site, that site comes first.

At the bottom, Mojinga suggests related searches. It builds them from the tag and category pages of the sites in your results, so they use the words those sites use. Keep scrolling and it runs them for you and adds what they find to the list.

In the Images tab, tap a picture and choose Similar images. Google Lens looks for matches first, then the phone compares the thumbnails and puts the closest ones first.

## While you browse

Mojinga blocks ads and trackers with EasyList and EasyPrivacy, along with chat bubbles, survey popups and social media scripts that a site loads from somewhere else. DuckDuckGo's autoconsent answers cookie banners with "reject all".

Once a day Mojinga downloads lists of known malware and phishing sites and checks each page you open against them on the phone. If a site is on one of them, you get a warning page before it loads.

A site cannot start a download or send you to another site unless you tapped something. Before a download starts you see the file name, size and source, with a warning if the file is an app or a program. Mojinga refuses requests for the camera, microphone, location, notifications and file upload. Tap the shield next to the address to see what the current site asked for.

Long press a link to open it in a background tab, or to preview the page in a sheet without leaving the one you are on.

Forget everything and close, in the menu, clears tabs, cookies, history and cache.

## Download

Get the APK from [Releases](https://github.com/mankidev/mojinga/releases/latest), or add Mojinga to Obtainium for updates:

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/mankidev/mojinga"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54"></a>

Android 8.0 or newer.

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
