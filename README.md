# AARE

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/prototux/AARE)
[<img src="https://img.shields.io/badge/Discord-join%20the%20server-5865F2?logo=discord&logoColor=white&style=for-the-badge" alt="Join the Discord server" height="40">](https://discord.gg/FHVPUWHU6E)

**Android Auto, without Google.** AARE is an open-source replacement for the phone side of
Android Auto. Plug your phone into the car, or connect wirelessly, and get your navigation, music,
messages and voice assistant on the car's screen, with the apps *you* choose. No Google Play
Services, no account.

<picture><source media="(prefers-color-scheme: light)" srcset="docs/screenshots/main-light.png"><img src="docs/screenshots/main.png" alt="The car screen: Vela Maps guiding on the Champs-Élysées, the music in Tempus, and the bar at the side"></picture>

<picture><source media="(prefers-color-scheme: light)" srcset="docs/screenshots/map-light.png"><img src="docs/screenshots/map.png" alt="A navigation app on the whole car screen" height="300"></picture>
<picture><source media="(prefers-color-scheme: light)" srcset="docs/screenshots/phone-light.png"><img src="docs/screenshots/phone.png" alt="AARE on the phone: ready for the car, with its display, apps, sound and cars" height="300"></picture>

## Highlights

**Your apps on the car screen**

- **Open source navigation apps:** any app built with the AndroidX Car App Library, F-Droid builds
  included.
- **Any music app:** Tempus (Subsonic/Navidrome), podcasts, radio, local players: anything with a
  media library. Browse, search, see what's playing.
- **Messages, hands-free:** WhatsApp, Signal, SMS and other messaging apps, read aloud, marked as
  read, answered with the car keyboard when parked.
- **Your voice assistant:** the steering-wheel button opens the phone's assistant. Car-aware ones
  like [Lapin](https://github.com/prototux/lapin) answer over the map, hear the car's microphone
  and can drive the car screen: *"take me to the nearest charger"*, *"read my messages"*.
- **[AARE Voice](https://github.com/prototux/AARE-Voice)** (experimental): a voice assistant made for
  AARE that runs entirely on your phone, without a cloud service, in English and French.
- **Google Maps and Waze directions:** their next turn shows on the dashboard and on the car's
  instrument cluster. On a rooted phone, an optional module even runs Google Maps, Waze, Spotify
  and the other apps Google locks to Android Auto.
- **Calls:** incoming calls over any screen, recent calls, favourites and a keypad, through the
  car's Bluetooth.
- **And more, when parked:** the phone's own screen in the car, a web browser, ordinary phone apps
  (with root or Shizuku), and the car's live data (speed, fuel, temperatures…).

**Looks the way you want**

- **Fifteen themes:** from AARE's own to glass, high contrast and looks of the 80s, 90s and 2000s, each by day and by
  night ([see them](https://github.com/prototux/AARE/wiki/Using-AARE#styles)). Change one and you get your own copy, which
  you can [share as a file](docs/themes.md).
- **Your dashboard:** map, music, next calendar event, latest notification and weather, shown,
  hidden and ordered as you like, over a wallpaper or your own photo.
- **Your own cards:** clocks and gauges drawn like smartwatch faces, from
  [JSON files](docs/custom-cards.md).
- **Every screen:** wide, ultra-wide (1920x720 and up) and portrait head units, day and night
  colours from the car, and video on the instrument cluster.

**Made for driving**

- Android Auto's driving restrictions, with a **passenger mode** to lift them.
- Touch, **rotary controllers** and the steering-wheel keys (voice, media, home, back).
- The **car's GPS** for your navigation apps, and Do Not Disturb with an automatic reply while
  you drive.

**Private and open**

- No Google services and no tracking. The only connections AARE makes itself: the weather
  ([Open-Meteo](https://open-meteo.com/), approximate position) and the update check (GitHub), both
  can be turned off, and the certificate download you ask for (or turn on to keep it up to date).
- GPL-3.0, in 20 languages.

## Documentation

The long guides are on the [wiki](https://github.com/prototux/AARE/wiki/Home):

- [Tested head units](https://github.com/prototux/AARE/wiki/Tested-head-units): the cars people tried AARE in, and how it went.
- [AA key extraction](https://github.com/prototux/AARE/wiki/AA-key-extraction): getting Android Auto's certificate for head units that need it.
- [Using AARE](https://github.com/prototux/AARE/wiki/Using-AARE): the car screen, the styles and the voice assistant.
- [Apps](https://github.com/prototux/AARE/wiki/Apps): which apps appear, the phone screen, the browser and car data, and apps Google locks.
- [Car audio](https://github.com/prototux/AARE/wiki/Car-audio): how the phone's sound gets to the car.
- [Troubleshooting](https://github.com/prototux/AARE/wiki/Troubleshooting): when something's off, VPNs, and living next to Google's Android Auto.
- [Developers](https://github.com/prototux/AARE/wiki/Developers): status, the desktop head unit, car tools, building and the code layout.

## Will it work in my car?

> [!NOTE]
> **AARE has been tried in 118 cars so far** ([the list](https://github.com/prototux/AARE/wiki/Tested-head-units)): 53 work, 32
> work with issues and 33 don't work yet. Most factory head units only accept Android Auto's
> own certificate: AARE downloads it with one tap ([AA key extraction](https://github.com/prototux/AARE/wiki/AA-key-extraction)).
> Every car is a bit different, so try it **parked** first, and please
> [report your car](https://github.com/prototux/AARE/issues/new/choose), whether it works or not.

**Contents:** [Getting started](#getting-started) · [Using AARE](#using-aare) ·
[Apps](#apps) · [Car audio](#car-audio) · [Compatibility](#compatibility) ·
[For developers](#for-developers) · [Thanks](#thanks)

## Getting started

### What you need

- A phone with **Android 7** or newer; some features need Android 8 or newer, and AARE shows a
  one-time notice of what's limited when it's running on Android 7.
- On **Android 6**, take the APK whose name ends in `-legacy`. It's the same app, built with older
  libraries and maintained in best effort: it lasts for as long as those allow it.

  | Feature | Needs |
  |---|---|
  | Connection notifications in their own channel (so they can be muted separately) | Android 8 |
  | Car audio by screen capture | Android 10 (on Android 8 and 9: the privileged install, or the car's Bluetooth) |
  | Car audio through Shizuku | Android 12 |
  | Car audio through root (su) | Android 12 |
  | WPA3-only car Wi-Fi (wireless) | Android 10 (WPA2 and WPA2/WPA3 work from Android 8) |
  | Signal bars on the car screen | Android 9 |
  | Hanging up or declining from the car | Android 9 |

  Car audio by screen capture asks for Android's consent again after every restart or update.
  Optional: run `adb shell appops set net.prototux.aare PROJECT_MEDIA allow` once from a computer,
  and Android gives it without asking; AARE then takes it back by itself. The *Sound* page shows
  the same tip until it's set.

  On Android 17, wireless head units and the head unit server's network mode also need the
  *Local network* permission (asked during setup): without it, Android silently drops the
  connection to the head unit.

- A car with Android Auto (USB or wireless), or a computer to run the
  [desktop head unit](https://github.com/prototux/AARE/wiki/Developers#testing-without-a-car-the-desktop-head-unit).

### Install

Download `aare-<version>.apk` from the [releases](https://github.com/prototux/AARE/releases) and
open it on the phone (or `adb install -r aare-<version>.apk`), or get it with
[Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/prototux/AARE)
to stay up to date. AARE also tells you on its home screen when a new release is out. Each release
also has the Magisk module (rooted phones, see [Car audio](https://github.com/prototux/AARE/wiki/Car-audio); deprecated, removed in the
next release) and the desktop head unit.

Releases are signed with AARE's release key, SHA-256
`63:EF:0D:E1:DB:2C:09:BB:7F:B2:5C:E7:EA:4A:DC:35:38:AF:42:3B:88:52:78:B5:9D:F2:88:9C:7F:18:28:6F`.
Builds you make yourself are signed with your own debug key, so switching between the two needs
an uninstall first.

### Set up and connect

1. Open AARE and tap *Continue* until it's ready: it asks for the permissions, notification access
   (for messages, directions from Google Maps and Waze, and what's playing) and
   [the sound](https://github.com/prototux/AARE/wiki/Car-audio), one at a time.
2. Have a look at *All settings*. The search there finds a setting by its name, and *Fix a problem*
   has what to try when something doesn't work in the car.
3. Plug the phone into the car's Android Auto USB port. For wireless, pair it with the car over
   Bluetooth first. If Google's Android Auto is installed too, Android asks which app to use:
   choose AARE and *Always*.
4. The first time, AARE asks you to **Trust** the car's certificate (a notification, or AARE's
   home screen). Tap it and connect again.
5. To try it without a car, tap **See the car screen**: it shows the car screen on the phone, with
   the same apps.

### AA key extraction

The steps are on the wiki: [AA key extraction](https://github.com/prototux/AARE/wiki/AA-key-extraction).

## Using AARE

The car screen, the styles and the voice assistant are on the wiki: [Using AARE](https://github.com/prototux/AARE/wiki/Using-AARE).

### The car screen

On the wiki: [Using AARE](https://github.com/prototux/AARE/wiki/Using-AARE#the-car-screen).

### Styles

On the wiki: [Using AARE](https://github.com/prototux/AARE/wiki/Using-AARE#styles).

### Voice assistant

On the wiki: [Using AARE](https://github.com/prototux/AARE/wiki/Using-AARE#voice-assistant), with
[AARE Voice](https://github.com/prototux/AARE/wiki/Using-AARE#aare-voice), which runs entirely on the phone.

## Apps

Which apps appear, the phone screen, the browser and car data are on the wiki: [Apps](https://github.com/prototux/AARE/wiki/Apps).

### Which apps appear

On the wiki: [Apps](https://github.com/prototux/AARE/wiki/Apps#which-apps-appear).

### Phone screen, browser, phone apps and car data

On the wiki: [Apps](https://github.com/prototux/AARE/wiki/Apps#phone-screen-browser-phone-apps-and-car-data).

### Running the apps Google locks to Android Auto (rooted phones)

On the wiki: [Apps](https://github.com/prototux/AARE/wiki/Apps#running-the-apps-google-locks-to-android-auto-rooted-phones).

## Car audio

How the phone's sound gets to the car is on the wiki: [Car audio](https://github.com/prototux/AARE/wiki/Car-audio).

## Compatibility

Cars and troubleshooting are on the wiki: [Tested head units](https://github.com/prototux/AARE/wiki/Tested-head-units) and [Troubleshooting](https://github.com/prototux/AARE/wiki/Troubleshooting).

### Tested on real head units

The list of cars people tried AARE in is on the wiki: [Tested head units](https://github.com/prototux/AARE/wiki/Tested-head-units).

### When something's off

On the wiki: [Troubleshooting](https://github.com/prototux/AARE/wiki/Troubleshooting#when-somethings-off).

### VPN

On the wiki: [Troubleshooting](https://github.com/prototux/AARE/wiki/Troubleshooting#vpn).

### Coexisting with Google's Android Auto

On the wiki: [Troubleshooting](https://github.com/prototux/AARE/wiki/Troubleshooting#coexisting-with-googles-android-auto).

## For developers

Status, the desktop head unit, car tools, building and the code layout are on the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers).

### Status

On the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers#status).

### Testing without a car: the desktop head unit

On the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers#testing-without-a-car-the-desktop-head-unit).

### Car tools for assistants

On the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers#car-tools-for-assistants).

### Car apps that only trust Google

On the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers#car-apps-that-only-trust-google).

### Building

On the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers#building).

### Layout

On the wiki: [Developers](https://github.com/prototux/AARE/wiki/Developers#layout).

### Contributing

Bug reports and pull requests are welcome; development is also discussed on the
[Discord server](https://discord.gg/FHVPUWHU6E). Reports from real cars are the most useful: say which
head unit (make, model, year, or the open-source software it runs), USB or wireless, and attach
AARE's connection log (*Advanced > Verbose protocol log*), or `adb logcat` output around the
connection (`adb logcat | grep -i aare`).

Without adb, turn on *Developer mode* in *Advanced*: AARE then copies what it logs to text
files in `Android/data/net.prototux.aare/files/debug` (Android 11 and later; on Android 8-10 in its
private storage), which *Save developer log* exports. *Hide personal data* (on by default) masks the
addresses, network and device names it recognises, but read the file before attaching it. Turning
developer mode off deletes the files.

Before sending a pull request, read [Design decisions](https://github.com/prototux/AARE/wiki/Design-decisions):
what's settled, why, and what would change our mind. Then run `./build.sh :aap:test` and build the app.

Every car-screen control must be reachable, highlighted and usable by a knob or D-pad, not just by
touch (`Modifier.carClickable` in `ui/car/CarFocus.kt`); a gesture (drag, swipe) needs a key path
too, or stays touch-only with a reason in `CarScreenReachabilityCheckTest`'s allowlist.

## Thanks

### Most valuable contributors

[@dustfeather](https://github.com/dustfeather) did a security review of AARE and fixed what it found. They also made the first test of AARE in a real car.

- the protocol: the handshake order enforced, fragment reassembly capped;
- trust: new or changed head unit certificates need your approval, and the developer head unit server is reachable through adb only unless you open it to the network;
- car apps: the microphone, location and calls need the app's own permission or your action, and artwork and notification images only load from the app that supplied them;
- wireless: open Wi-Fi refused, and the local network permission Android 17 needs;
- the phone screen off by default and paused while the phone is locked;
- GitHub Actions pinned to commits, and Dependabot.

[@HyperCriSiS](https://github.com/HyperCriSiS) ported their fork into AARE and kept fixing it:

- 1.5.0: the fork's fixes: the certificate kept and the Trust button that stays after a dropped link, car apps' permission prompts, navigation apps out of the messaging list, the map card clear of its buttons, and white app icons that stay visible on light themes;
- 1.6.0: the fork's features: settings backup, the car rail's own apps and compact size, the calendar agenda, split screen, video from media apps, the assistant on the car screen and its car links;
- their own fixes: Shizuku audio priority, car keys in the connection log, Recents after a phone app, a fresh USB link replacing a stale retry, and the screen-capture consent kept.

[@JVKeller](https://github.com/JVKeller) brought many features and fixes, by area:

- dashboard: saved layouts per head unit with an editor on the car and on the phone, a gap, border, corner and colour per layout and per card, trip, clock, phone, speed, car health, music queue and visualizer cards, and a tabbed phone editor;
- knob and D-pad: focus areas, a cursor on touch-only screens, panning the map, the music app and its progress bar, the focus glow, the Mazda command-knob focus, and the knob/D-pad check (#320);
- car audio: a stalled Wi-Fi link delays the music instead of cutting it, music back after voice typing and after a recording, asking again when the car refuses the music, and the screen-capture consent that lasts;
- video and cars: the black screen after connecting, videos on the car screen without root, Jellyfin Live TV, a spectrum visualizer;
- calls, messages and voice: the call moves to hands-free at once, the wheel button answers, Mark as read, navigation voice without root;
- tip: the screen-capture appops grant.

### Code and docs

- [@s-ratashnyuk](https://github.com/s-ratashnyuk): zero-panel touch mapping, the map pinch gesture, standalone apps during screen sleep, hiding the car screen bar
- [@jameswynn](https://github.com/jameswynn): a copyable connection log, and the Ford Mustang Mach-E fixes: zero-omitting head units, two media and guidance channels, touch in visible pixels, the wireless Bluetooth wait
- [@pafolol](https://github.com/pafolol): the Samsung USB permission fix
- [@jooray](https://github.com/jooray): README docs for key extraction
- [@KrishnaX12](https://github.com/KrishnaX12): README and key-extraction docs
- [@freezed23](https://github.com/freezed23): the Samsung separate-app-sound write-up
- [@MattMaaaan](https://github.com/MattMaaaan): diagnosing and patching navigation location while the phone is locked, the reverse-camera video restart, car audio through Shizuku, the Ford SYNC 2.5 audio crackle and the home screen's map card
- [@l0rdg3x](https://github.com/l0rdg3x): head units on Google's receiver library, audio focus, pausing and resuming the music with the car, the home screen's music card, "Map always big", the desktop head unit's test options, the developer log and its privacy filter, and vehicles.json errors that say where without quoting it
- [@akanshu-sapra](https://github.com/akanshu-sapra): the black screen on Android 8
- [@filipeniquini](https://github.com/filipeniquini): navigation messages for protocol 1.5 head units, calls through the car on the VW Play, and the OBD2 adapter support with the Cockpit car app
- [@jhahvhi](https://github.com/jhahvhi): the bar that vanished behind a full-screen map, the margin under the map card, the calendar card's week ahead, clock styles and custom cards on the dashboard, wireless fixes for screens that rename their Wi-Fi, the Bluetooth LE knob for touch-only screens (#460)
- [@PCCV](https://github.com/PCCV): one frame per USB transfer, for head units that reset the link otherwise
- [@Charlie284](https://github.com/Charlie284): the Xposed module that actually loads
- [@nightlys](https://github.com/nightlys): touchscreen calibration, per head unit (#172)
- [@Pirrotto](https://github.com/Pirrotto): reply by voice from the car screen (#353)
- [@FedericoGritti](https://github.com/FedericoGritti): H.264 parameter sets sent as codec config, a fix for black screens (#553)
- [@poodle64](https://github.com/poodle64): phone apps on the car screen on Android 17 (#464)
- [@jdarowski](https://github.com/jdarowski): Mazda Connect: the video starts only once the car hands over its screen (#457)
- [@Mister-Link](https://github.com/Mister-Link): a software H.264 encoder option (#439)
- [@NazariiStrohush](https://github.com/NazariiStrohush): fixes from real drives in a Ford F-150 Lightning: music that comes back after a call and is heard after a pause, a quicker wireless reconnect, a sharp picture sooner after a jam, 60 pictures a second from a 120 Hz phone, no black screen in launched apps, play presses and replies that got lost (#650)

### Head-unit reports

Thank you for trying AARE in your car. The cars are listed on the wiki: [Tested head units](https://github.com/prototux/AARE/wiki/Tested-head-units).

[@5A52](https://github.com/5A52), [@6600024d](https://github.com/6600024d), [@a-tse](https://github.com/a-tse), [@AlexDalas](https://github.com/AlexDalas), [@AlexeyBugrov](https://github.com/AlexeyBugrov), [@alkralor](https://github.com/alkralor), [@alv982](https://github.com/alv982), [@amrafa](https://github.com/amrafa), [@arjan-s](https://github.com/arjan-s), [@balkie31](https://github.com/balkie31), [@bbkmanu](https://github.com/bbkmanu), [@bosi72](https://github.com/bosi72), [@breversa](https://github.com/breversa), [@c1fr1](https://github.com/c1fr1), [@cadecomposer](https://github.com/cadecomposer), [@Captainyamez](https://github.com/Captainyamez), [@carelinus](https://github.com/carelinus), [@cfercl](https://github.com/cfercl), [@cinaeco](https://github.com/cinaeco), [@dani203](https://github.com/dani203), [@dazhbog](https://github.com/dazhbog), [@djshag01](https://github.com/djshag01), [@don2ccc](https://github.com/don2ccc), [@essys](https://github.com/essys), [@F4FXL](https://github.com/F4FXL), [@fazlee712](https://github.com/fazlee712), [@fdirson-OpenGateway](https://github.com/fdirson-OpenGateway), [@filipeniquini](https://github.com/filipeniquini), [@frasty](https://github.com/frasty), [@gbakeman](https://github.com/gbakeman), [@gguzzina](https://github.com/gguzzina), [@Gh61](https://github.com/Gh61), [@gitzone83](https://github.com/gitzone83), [@gogoSpace](https://github.com/gogoSpace), [@gralco](https://github.com/gralco), [@Grandioso57](https://github.com/Grandioso57), [@Guarmanda](https://github.com/Guarmanda), [@hisemam-beep](https://github.com/hisemam-beep), [@imjustanotherdude](https://github.com/imjustanotherdude), [@innersh4rK](https://github.com/innersh4rK), [@jackburton79](https://github.com/jackburton79), [@JackWeebguy](https://github.com/JackWeebguy), [@Jojo09092007](https://github.com/Jojo09092007), [@JVKeller](https://github.com/JVKeller), [@KiralyCraft](https://github.com/KiralyCraft), [@koanya](https://github.com/koanya), [@kusznier](https://github.com/kusznier), [@l0rdg3x](https://github.com/l0rdg3x), [@Lenrock67](https://github.com/Lenrock67), [@linuxdoggo](https://github.com/linuxdoggo), [@LittleWorm101](https://github.com/LittleWorm101), [@MadMick69](https://github.com/MadMick69), [@manugerahgunawan](https://github.com/manugerahgunawan), [@masterjuggler](https://github.com/masterjuggler), [@matthias-hoste](https://github.com/matthias-hoste), [@MattMaaaan](https://github.com/MattMaaaan), [@Mcheimech](https://github.com/Mcheimech), [@megadrive](https://github.com/megadrive), [@merdely](https://github.com/merdely), [@mirchisait](https://github.com/mirchisait), [@Murilesco](https://github.com/Murilesco), [@NitpickyPrick](https://github.com/NitpickyPrick), [@NorwegianGoat](https://github.com/NorwegianGoat), [@notsobadd](https://github.com/notsobadd), [@opalek84](https://github.com/opalek84), [@paulhiggs](https://github.com/paulhiggs), [@PCCV](https://github.com/PCCV), [@pgwipeout](https://github.com/pgwipeout), [@Pouch11](https://github.com/Pouch11), [@PuffinDro](https://github.com/PuffinDro), [@QuirtTheDirt](https://github.com/QuirtTheDirt), [@ranjowd](https://github.com/ranjowd), [@Raunholt](https://github.com/Raunholt), [@realdcre](https://github.com/realdcre), [@Reikaze](https://github.com/Reikaze), [@remyzerems](https://github.com/remyzerems), [@rgvxsthi](https://github.com/rgvxsthi), [@Rikardogonc](https://github.com/Rikardogonc), [@RogerAlbrecht](https://github.com/RogerAlbrecht), [@rogerngks](https://github.com/rogerngks), [@rtdtwo](https://github.com/rtdtwo), [@RuneFFF](https://github.com/RuneFFF), [@rutgerputter](https://github.com/rutgerputter), [@Shane11r](https://github.com/Shane11r), [@sheshuv](https://github.com/sheshuv), [@sneak0929](https://github.com/sneak0929), [@SoldierDragon](https://github.com/SoldierDragon), [@spasticmonkey55-glitch](https://github.com/spasticmonkey55-glitch), [@spawnedc](https://github.com/spawnedc), [@Stuart2423](https://github.com/Stuart2423), [@taage](https://github.com/taage), [@ThomasHawaii](https://github.com/ThomasHawaii), [@tid41a](https://github.com/tid41a), [@toas-koas](https://github.com/toas-koas), [@Tux2609](https://github.com/Tux2609), [@tylertneal](https://github.com/tylertneal), [@uberhalit](https://github.com/uberhalit), [@urgali](https://github.com/urgali), [@WamuuWasAwaken](https://github.com/WamuuWasAwaken), [@wancyber](https://github.com/wancyber), [@wisemonkey](https://github.com/wisemonkey), [@xaoc7](https://github.com/xaoc7), [@xseadgdc](https://github.com/xseadgdc), [@Zeit08](https://github.com/Zeit08), [@Zepmann](https://github.com/Zepmann), [@zx-noregrets-xz](https://github.com/zx-noregrets-xz)

### Reports and ideas

- [@sadorowo](https://github.com/sadorowo): a car that stops acknowledging audio (#82)
- [@henkv1](https://github.com/henkv1): connections from the phone itself (#131)
- [@kveld9](https://github.com/kveld9): the translations (#51)
- [@Ronsone](https://github.com/Ronsone): the Audi A3's authentication answer (#43)
- [@pollio2008](https://github.com/pollio2008): more navigation apps on the phone screen (discussion #150)
- [@Delgrey](https://github.com/Delgrey): Open Headunit (discussion #47)
- [@Pirrotto](https://github.com/Pirrotto): navigation with the phone locked (#329)
- [@burtshulman](https://github.com/burtshulman): Android 6 and 7 (discussion #314)
- [@Josvanhout](https://github.com/Josvanhout): TomTom GO and OsmAnd not resizing to full width after leaving the dashboard (#413)
- [@5kat3R](https://github.com/5kat3R): TomTom GO and OsmAnd not resizing to full width after leaving the dashboard (#413)
- [@wisemonkey](https://github.com/wisemonkey): a plaintext service discovery response dropped after TLS (#418)
- [@masterjuggler](https://github.com/masterjuggler): the steering-wheel voice button's long press with no key-up (#423)
- [@kevdpow](https://github.com/kevdpow): found the black screen on a Toyota head unit whose encoder sends no codec config (#572, fix #573)
- [@Lareddz](https://github.com/Lareddz): confirmed the codec config fix on an Audi Q3 with a Snapdragon phone (#573)

### Tips

- [@teccheck](https://github.com/teccheck): the `adb root` audio grant.

## License

GPL-3.0-or-later (see [LICENSE](LICENSE)). The protobuf definitions come from aasdk
(GPL-3.0-or-later, see [aap/src/main/proto/NOTICE.md](aap/src/main/proto/NOTICE.md)).
The fonts are under the SIL Open Font License 1.1: DSEG7 Classic by keshikan for seven-segment digits
([licence](app/src/main/assets/licenses/DSEG-LICENSE.txt)), and for themes Figtree
([licence](app/src/main/assets/licenses/Figtree-LICENSE.txt)) and Inter
([licence](app/src/main/assets/licenses/Inter-LICENSE.txt)), both cut down to Latin, Greek and Cyrillic.

The music in the screenshots is *Tokyomatrix 3000*, from [Robot Wars](https://archive.org/details/Jamendo0006833ogg) by Binärpilot;
its cover is under [CC BY-NC-ND 4.0](https://creativecommons.org/licenses/by-nc-nd/4.0/), not the GPL. The map data is from
[OpenStreetMap](https://www.openstreetmap.org/copyright).

Not affiliated with or endorsed by Google or Apple. Android Auto is a trademark of Google LLC;
CarPlay is a trademark of Apple Inc.
