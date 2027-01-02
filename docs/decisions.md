# Decisions

Design decisions that aren't obvious from the code, newest last. Each says what was chosen and why.

## Projection margins: explicit UiConfig margins win (second audit)

When the head unit sends `UiConfig.margins`, they replace `width_margin`/`height_margin` instead of
adding to them, as the official phone does: head units keep sending the old fields for older
phones, so adding both would count the margins twice. Without explicit margins, `width_margin` and
`height_margin` are split evenly around the frame. See `car/ProjectionLayout.kt`. Approved by the
owner.

## Navigation focus: asked once per route (second audit)

The phone asks the car for projected navigation focus once when a route starts (a hosted app's trip
or a phone app's guidance), not at every guidance update. A driver who switches to the car's own
navigation mid-route isn't pulled back at the next turn; the next route asks again. See
`SessionStatus.guidanceChanged`.

## Exit to car (issue #46)

The car launcher's last entry, "Exit to car", and a long press on the car's HOME key send a
`VIDEO_FOCUS_REQUEST` for native focus (`VideoChannel.requestNativeFocus`). The phone doesn't drop
focus itself: it waits for the head unit's `VIDEO_FOCUS_NOTIFICATION`, so a head unit that refuses
leaves projection running and in sync. While the car shows its own UI the encoder is suspended but
the session stays up; the head unit's projection icon brings the screen back. The entry exists only
in a car session (not the on-phone preview), sits outside the user's app order, and the assistant's
"open app" tool doesn't match it.

## Deferred from the second audit (owner to decide or check)

- **Setup card and optional permissions (finding 46).** The "Finish setting up" card still waits for
  every runtime permission, the optional ones too (calendar, call log, contacts, phone calls). A user
  who refuses one of those for good keeps the card. Splitting required from optional permissions
  changes what counts as "set up", so it is left to the owner.
- **Translations (findings 50 and 66).** The car-screen and auto-reply texts are string resources now,
  but the new keys (`msg_autoreply_default`, `dash_menu_exit_to_car`, `media_error_*`, `tpl_*`,
  `carapp_error_*`, `common_ok`/`common_try_again`/`common_something_went_wrong`…) are English only
  in all 19 locales. Status: made translatable, translations pending. `msg_autoreply_default` matters
  most, as it is sent to contacts.
- **Rotary focus with the phone locked on Android 14+ (finding 6).** Leaving touch mode with
  `requestFocusFromTouch()` may be refused when the phone's own focused window isn't ours. To check
  on a phone: logcat for "Touch mode switch rejected" with the screen locked and a knob-only unit.
  If it is refused, the car UI needs focus targets that work in touch mode.

## Downloading Android Auto's certificate

*Advanced > Phone certificates > Download certificate* fetches `android-auto/latest/` from
github.com/iscle/android-auto-certificates (raw.githubusercontent.com), only on tap: no background
check, so AARE contacts that host only when the user asks. That repository is a third party, so the
download is accepted only when its chain holds the pinned Google Automotive Link CA, the CA signed
the leaf, and the key matches the leaf (`CertificateDownload.check`). Anything else couldn't pass a
Google-library head unit anyway; the checks keep junk or a swapped file out of the list. A
download replaces the previous one (marked by a `downloaded` file in its directory) because entries
sort by name and an older copy would be offered first. Rejected: bundling the files in the APK
(AARE doesn't ship Google's key) and a periodic background refresh (network traffic the user didn't
ask for). If Google ever replaces the CA, the pin needs an app update.

## Xposed host-shims module (optional, rooted phones)

`xposed/` is a standalone libxposed module (a separate APK, not part of the app, no app dependency
on it). It lets AARE pass for Google's Android Auto host through hooks, for users already on LSPosed,
as an alternative to the Magisk privapp module and the consent dialog. It adds no capability AARE
lacks otherwise. See [xposed.md](xposed.md).

Design choices:
- **Separate module, built on demand, not released.** Hooks touch app and AOSP internals that break
  between versions; keeping it out of the app APK and the release keeps that fragility away from
  normal installs.
- **libxposed (`io.github.libxposed:api`, `compileOnly`), not legacy XposedBridge.** The modern API
  with a declared scope; the framework provides it at runtime.
- **Every hook gated on AARE's package/uid, and falls through to the original otherwise.** A real
  Google session is never altered; no other app or user is touched.
- **System hooks only cover framework-level checks.** Natively enforced permissions (audio capture
  in audioserver) still need the native grant, so the Magisk module stays the way to get system
  audio. The permission hook is best-effort and skips unknown system_server shapes rather than
  risking a boot loop.

Status: see [xposed.md](xposed.md#status-and-risks). Open question for the owner: whether to
ship it as a release artifact later, or keep it build-it-yourself.

## Car screen themes and layouts

The car screen's look is split in two settings: the **theme** (`ui/theme/CarThemeSpec`: day and
night colours, the colours Material has no slot for, type, shapes, app icon shape, sizes) and the
**layout** (`ui/car/CarLayout`: the taskbar with dashboard cards, or the dock with app pages). A
**style** picks both at once; a mix shows as "Custom". Built in: AARE, Android Auto and CarPlay.

- Themes are Kotlin values, not files: new themes come as pull requests, so each is reviewed. A
  theme is plain data, so reading themes from files stays possible later.
- `CarThemeContrastTest` holds every theme to WCAG AA in day and night: 4.5:1 for text, 3:1 for
  icons, app status colours and white on the accent (it only fills icon buttons and big labels).
  A faithful colour that fails gives way to a darker one, commented in the theme.
- Android Auto and CarPlay are reproduced from Google's and Apple's published design rules and
  system colours where they exist, else measured from their screenshots or estimated (each value
  says which). Their fonts (Google Sans, San Francisco) can't be bundled: the system font stands in.
  No code or assets were taken from other projects.
- Android Auto stays black in the day, as the real one does; the car apps still get the car's
  day/night signal, so a map turns light in the day.
- The Material You theme takes all the phone's colours, surfaces included, light in the day and
  dark at night (`CarThemeSpec.phoneColors`, applied by `forPhone` when the settings are read). It
  has no call or status colours, so it uses AARE's by day and Android Auto's by night. Its
  contrast is Material 3's to guarantee: the test checks its Material 3 baseline stand-in.
- The accent colour is its own setting (`CarAccents`): the theme's, the phone's, or a fixed colour
  with hand-picked tones for dark and light surfaces. It swaps only a theme's accent roles. On a
  single-colour theme (`singleColor`: Night, Retro) it colours everything (`tinted`): black,
  surfaces faintly lit, text and app icons in it. Calls and the colours apps use for warnings keep
  their hues there, so a warning still reads as one. The contrast test covers every theme with
  every accent.
- Retro is its own theme rather than an option of Night: a colour alone doesn't make an old
  screen. It adds the phone's monospace font, a glow around text, square corners and outlined
  cards. Its clock is on a seven-segment display: DSEG7 Classic v0.46 (SIL OFL 1.1, approved by
  the owner), bundled in res/font with its licence in assets/licenses, so it ships in the APK.
  The font has digits and a few capitals only, so it is used for the clock and nothing else.
- Android Auto (2019) has its own layout (`ClassicShell`): a bottom bar and the app grid as home.
  It reuses the taskbar's content area, so rotary focus and screen changes behave the same.
- The cluster display follows the main screen's theme and day/night colours.
- Existing users keep their look: the old CarPlay style maps to the CarPlay theme on the dock,
  everything else to AARE on the taskbar. The old `car_style` key is only read.

## Car screen mockups (Paparazzi)

The README's style pictures are mockups drawn on the JVM by Paparazzi (Cash App, Apache-2.0,
2.0.0-alpha05.1, approved by the owner), from `app/src/mockups/.../CarScreenMockups.kt`:
`CarShell` with made-up state (apps, music, an event), generated icons and album art, and a drawn
stand-in for the navigation app's map. `tools/mockups.sh` renders them and copies them to
`docs/screenshots/styles`. The README says they are mockups and that a real screen can differ.

- Opt-in: the plugin and the mockup sources are only added with `-Pmockups`, so ordinary builds,
  unit tests and CI don't carry Paparazzi. It also fails with the configuration cache in this
  project (it reads the generated phone-identity assets before they exist), so the script turns
  the cache off for that one build.
- Not a regression test: the images aren't compared in CI. Re-run the script after a UI change
  that the README pictures should show.
- 1280×720 at 160 dpi (1 dp = 1 pixel), a common head-unit size; the phone status icons show
  layoutlib's defaults (no signal, battery 0), since there is no phone.

## Configurable dashboard

The dashboard is an ordered list of cards (`DashCard`: map, music, next calendar event, latest
notification, weather, smart home, the OBD2 car card, the next turn and arrival, clock, phone,
speed, car health, music queue, visualizer and the month), each shown or hidden and moved up or down in the settings, in
the car and on the phone. By default the screen shape decides the arrangement
(`dashboardSlots`, now also written as `defaultDashLayout`), and the order only decides which card
goes where: the first gets the big space, the others fill what is left (3 cards at most; 2 on small
screens). A card with nothing to show gives its place to the next, the map stands in when nothing is
left, and the last card can't be hidden.

- It replaces the "music first" and "next calendar event" switches; their values give the first
  list. The calendar is read only when a card shows it; the weather when it is next to the clock or
  a card shows it.
- With no event, the latest notification now fills that slot on ordinary landscape screens too.
- *Map always big* (off by default) is the one exception to the first card getting the big space:
  with it on, the map keeps the big space wherever it is in the order and the other cards fill the
  rest in order, so the music can come first with a big map, as with the old "music first" switch.
  The map is then drawn first, on the left like the first card without the setting, and listed
  first in the settings, where it can't be moved; a card that comes and goes doesn't move it. (It
  used to follow its place in the order, so a map after the music went to the right.)

### Saved layouts (free placement and sizes, opt in)

This used to say "no free placement or sizes", because car screens range from 800×480 to 2560×720
and portrait, and one arrangement can't suit them all. Saved layouts answer that by belonging to one
screen: several layouts per car, to switch between.

- A layout is a split tree (`DashNode`: rows and columns of cards, each split with its weights), made
  in the layout editor on the car (Settings, *Personalize layout*) or on the phone (Display,
  Dashboard layout: Custom), which draws the car's screen to scale: resize by dragging a divider (or
  grabbing it with the knob and turning), swap, add and remove cards, *hide when empty* per card.
- *Several cards in this place*, per slot, chosen on the phone (`DashNode.Leaf.more`): they show one
  at a time, with a swipe and, if chosen, by themselves, like the automatic dashboard's cards taking
  turns (the same `CardStack`). Cards with nothing to show are skipped; the slot is empty when all
  are. The map never shares its slot: its surface would be torn down on every change. The first card
  is saved where a slot's only card always was, so an older AARE shows that one.
- A layout's gap, border and corners go from 0; the theme's, the default, is a mark the slider sticks to.
- Layouts are saved per head unit (`HeadUnitKey`: its name and screen size in dp), several per car,
  named, one of them active (`DashLayoutStore`, the `dashboard_layouts` setting, in the backup). A
  different car or a resized screen gets its own, or the automatic one.
- *Automatic* stays the default and is drawn exactly as before (the same arrangement, the cards
  unchanged: checked pixel for pixel against the previous release at six screen sizes). The editor
  is opt in: *Dashboard layout: Automatic / Custom* on the phone; personalizing switches to Custom.
- A saved layout that no longer fits (a card below `DISPLAY_MIN_SIZES`, the screen got smaller)
  falls back to the automatic one rather than drawing cards too small to use. A malformed setting
  never throws: it reads as no layout.
- Switching: once a car has a saved layout, Home pressed on the dashboard (the car's key, or a long
  press on the rail's Apps/Home button or the Dock's) is the layout switch: Automatic, always, and
  the layouts starred in the editor, or every saved one while none is starred (the one shown now is
  always in it). Home from an app still goes straight to the dashboard, so driving gains no step. A
  wheel key can be set to *Next dashboard layout*, going through the same choices. The Classic look
  has no dashboard, so neither there. With the switch on another button (a press or a hold), Home can
  be set to *Home / Apps*, which goes between the dashboard and the app list.
- **The switch is a shelf, not a picker over the dashboard**: a row of the layouts below the cards (a
  column beside them on a very wide screen), and the dashboard itself, laid out smaller, shows the one
  tried. Turning tries the next, a press (or a second tap) keeps it, Back, Home or a tap beside it
  puts the old one back. With *Preview layouts when switching* off, the switch goes straight to the
  next layout and names it for 3 s. A ringing call closes either: the knob is for answering it.
- The smaller dashboard is real, not a drawing of it, as the map card is the navigation app's own
  surface. The few apps restarted when their map changes size (`MAP_SIZED_ONCE`) aren't until the
  shelf is closed (`resizeWaits`), and a layout with a density of its own is tried at the one in use.
- Holding the knob on the dashboard can be the switch too (*Hold the knob to switch layouts*), off by
  default: a short press then waits for the knob's release, and the card under it loses its own long
  press. An action given to holding that button (*Car buttons*) wins.
- Two ready-made layouts, *Commute* and *Music first*, are offered in the editors until added.
  Rejected: adding them to every car, starred. Home would then open the switch for people who never
  made a layout.
- On a saved layout a card can be any size, so its text shrinks to fit (`LocalDashFit`); on the
  automatic layout the cards keep their fixed sizes. Buttons never shrink below the touch target:
  a media card too narrow for previous, play/pause and next shows play/pause alone, and one too low
  for its cover row (800x480 with three cards) drops that row, on either layout.
- A layout can have a screen density of its own (100 to 320 dpi), for more or larger cards than the
  car's density gives. It's in use while the layout shows, for the whole screen, car apps included;
  a *vehicles.json* density wins. Without one the picture is the same to the pixel: the car's margins
  are laid out in pixels, and the display's own density is left alone.
- **A lower density doesn't shrink what is touched**: 76 dp at the car's own density stays the
  smallest target (`carTouchScale`), so targets, and the rail if it would be narrower than one, get
  more dp instead. Rejected: a narrower range of densities, which would also have cut the useful ones
  on cars that report a high density.
- **The format is public and versioned.** The `dashboard_layouts` setting is JSON with a format
  version `"v"` (`DashLayoutStore.FORMAT_VERSION`, 1 today), so other tools and the backup can
  read and write it; a change that older apps can't read gets a new version. A setting without a
  version, or with an older one, reads as no layouts. One from a newer version also reads as none,
  and is never saved over on its own (`fromNewerVersion`): restoring a newer backup into this app
  keeps those layouts for the newer one. Only the user saving a layout in an editor replaces them.
- The editor works with the knob (every control is `carClickable`; the knob steps through the
  editor's controls only, `CarKnobCapture`) and is closed while driving without Passenger mode.

### Clock styles and custom cards (a public file format)

- The clock card has styles, picked on the phone (*Display > Clock and custom cards*): its own
  plain one, the default, so nothing changes for people who update, and nine bundled designs. The
  designs are files of the custom card format (`app/src/main/assets/faces`), so they double as
  examples.
- A custom card is one JSON file, written by hand on a computer and imported on the phone
  (`docs/custom-cards.md`): a canvas and its layers, like a smartwatch face. People will write this
  format, so it is public and versioned: `"aareCard": 1`. A file for a newer version is refused on
  import, saying so, rather than drawn wrongly. An unknown key is ignored (keys starting with `_` or
  `$` are notes); an unknown layer type, icon, value or condition makes the file refused, naming it.
  The version only goes up when a file that is valid today would draw differently.
- A card can't run code or reach the network: it only reads what the dashboard has already. The
  weather and the calendar are fetched for it only while a card that shows them is among the
  dashboard's cards. Limits: 2 MB, 200 layers, pictures shown at 1024 px at most. Pictures are
  decoded off the main thread, once per design.
- The files live in the app's own storage (`FaceStore`), not in the settings backup. A card's id is
  `face:<file id>`, in the automatic card order and in saved layouts alike, so it can be placed
  anywhere a card of AARE's can. A deleted card's place in a saved layout closes up, as an unknown
  card's does; importing a file with the same card name replaces the card and keeps its places.
- A card is drawn inside the slot's own frame like any other (`Card`): the layout's or the card's
  corners, colour, picture, border and padding. A design's `background` shows only when the slot
  has no colour or picture of its own, so a layout's look applies to custom cards too. Their values
  (time, weather, next event, music, car data) come from the same state as AARE's own cards.
- *Cards without room take turns* (off by default, automatic dashboard only): the cards the screen
  has no room for share its last place, one at a time, with a swipe and, if chosen, by themselves
  every few seconds (*Change cards automatically*). The map never takes turns: its surface would be
  torn down on every change. Saved layouts have their own, per slot (*Several cards in this place*).
- Lines in the automatic card list part the big card, the small one above and those below, as on
  the usual three-place screen. Below, the first shown takes the place, the others show only in the
  place of a card with nothing to show, or take turns there with the setting on.

## Wireless bootstrap and USB: compatibility first

Rule: nothing may break a head unit that works today, so every change to the WPP exchange either
only adds a fallback or only applies after a failure.

- Version response: always SUCCESS, echoing the head unit's version (1.0 when it sends none). A
  stricter answer (refusing WPP 2, 3 and 7+, or below 4.5 head units whose Wi-Fi channels the phone
  can't use) is only logged. The channel check takes every frequency of the Wi-Fi bands the phone
  supports: apps can't read the channels it may use where it is.
- Our own WifiStartRequest is never sent on a first attempt. Only after an attempt where the head
  unit answered the version exchange and then sent no WifiStartRequest before the message timeout,
  the connector's redials to that head unit ask it to start (5 s after the version exchange, again
  every 2 s for up to 50 s while it answers "not yet" or "already started").
- WifiInfoRequest is repeated every 3 s; the usual message timeout still decides when to give up.
- SSID and passphrase lose one pair of surrounding quotes below WPP 4.5; if joining that way fails,
  the join is tried once more with them as sent.
- First message after the RFCOMM connect: 12 s, 3.7 s on the first attempt with a wireless adapter
  (Bluetooth name containing "Intercooler" or "AndroidAuto-"), so it is redialled quickly: at once,
  without a wait and without using up one of the retries for a car that isn't ready.
- RFCOMM frames over 1024 bytes are logged, not refused.
- Bad endpoint: reported as WifiConnectionStatus(INVALID_HOST); port 0 is accepted below WPP 4.5 (it
  fails at the TCP connect), a port outside 0-65535 is refused. WifiConnectionStatus carries an
  error text only for PHONE_WIFI_DISABLED, written for the driver.
- The wireless AAP socket keeps its big buffers and gets no read timeout: the ping watchdog allows
  20 s of silence for head units that go off channel to scan. TCP keepalive is off: its first probe
  would come after hours, the watchdog notices a dead link much sooner.
- USB accessories are matched by model only ("Android Auto", "Android Open Automotive Protocol"):
  some head units send another manufacturer. A failed openAccessory is retried once after 500 ms.
- **WPP over TCP is opt-in** (setting "Faster wireless reconnect", off by default).
  Off, nothing is stored or used and WifiSetupInfo and `wpp_info` are only logged: Bluetooth every
  time. Switching it either way forgets every stored configuration and remembered failure. When on:

  - *What is stored.* Per head unit (Bluetooth address): the WPP-over-TCP endpoint, the access
    point's credentials and the head unit's WPP version, from one of two sources.
    `WifiVersionRequest.wpp_info` over RFCOMM is kept for wireless adapters, head units whose
    `head_unit_model` contains "[AAR]", WPP 4.2+, and WPP 4.1 when the car make contains google,
    gmc, buick, cadillac, chevrolet, chevy or bmw (any case); with the credentials that got the
    phone onto the network, unless the access point is DYNAMIC, for use from the next connection.
    A `WifiSetupInfo` (message 11, WPP 4.5+, RFCOMM only: version, `setup_token`, endpoint, access
    point) is kept when its version is 4.5+ (or absent), one of its channels is usable, its
    credentials are usable and the endpoint is an IPv4 literal with a port in 0-65535; then
    RFCOMM is dropped and the attempt goes on over TCP at once. One that fails a check is ignored
    and the exchange carries on over RFCOMM.
  - *A TCP attempt*, made instead of RFCOMM while a configuration is stored (Android 11+): join the
    stored network (10 s at most), TCP to the endpoint (the network's DHCP server for 0.0.0.0),
    10 s per try, 3 tries 1 s apart, no Nagle delay, then TLS 1.2 with the phone as the TLS
    server, the AAP session's phone certificate, and a client certificate required. The WPP
    exchange then runs inside TLS as over RFCOMM, minus the WifiInfoRequest (the phone is on the
    network already); the version response to a WPP 4.5+ head unit carries the `setup_token` of
    its WifiSetupInfo, once.
  - *Failures.* A failure on the TCP path (join, TCP, TLS, WPP) counts against the head unit at
    its WPP version; a TCP attempt that works clears the count. Only 3 failures in a row turn TCP
    off for it, so one slow access point join costs one try, not the feature: the configuration
    is then forgotten and nothing is stored or tried over TCP for it, and its WifiSetupInfo is
    declined, until it reports another version or the setting is switched. A
    WifiConnectionRejection (1 MOBILE_DEVICE_ID_NOT_FOUND, 2 INVALID_SETUP_TOKEN) turns it off at
    once: the head unit does not know the phone. The same attempt goes on over RFCOMM, also right
    after a WifiSetupInfo hand-off, and declines another WifiSetupInfo in that attempt.
  - *Trust.* The head unit's TLS certificate is pinned, as for AAP, not checked against Google's
    CA (open-source head units cannot chain to it), under its own key `wpp:<Bluetooth address>`,
    so a WPP certificate that differs from the AAP one does not disturb the AAP pin. Never on
    first use (owner's decision): a certificate not trusted yet, or changed, fails the TLS
    handshake and gets the "New head unit" (or "certificate changed") notification and Trust
    button, as a refused AAP certificate does; that is not counted as a failure, the attempt goes
    on over RFCOMM and the next connection tries TCP again. A head unit that only accepts Google's
    phone certificate refuses a self-signed one here as it does for AAP.
  - *The car's Wi-Fi password is stored*, in app-private preferences (the app opts out of backups):
    without it the phone cannot reach the endpoint before any Bluetooth exchange (owner's
    decision).
    Forgetting the head unit under *Trusted head units* forgets it, with the WPP certificate.
  - *Never used* with the wireless adapter handshake (its messages are fixed) or with a car that
    names its Wi-Fi anew each time (`changingWifi`): there is no network to come back to.
  - A phone VPN that blocks the car's Wi-Fi ends the attempt with its own message and counts for
    nothing: Bluetooth would end the same way.
  - The TLS socket has a read timeout for the handshake only; afterwards the WPP link has none,
    like the RFCOMM one (pings keep it alive).


## Mazda Connect (Visteon): the video starts once the car hands over its screen (#457)

*Since 2.0.0 every car starts this way, see "The video waits for the car's screen", and the rule below is gone.*

Three PRs fixed the same black screen on Visteon units in three ways: START on focus (#457, Mazda
CX-5), START on focus with a fallback (#162, VW Play), and waiting for the car's offer, a media key
that asks for the screen and a fresh stream on each focus (#477, Mazda 6). One mechanism is kept:
#457's `startVideoOnFocus`, with #162's fallback and #477's exact match.

- **Gated to one rule, matched exactly**: `make` Mazda, `headUnitMake` Visteon, `headUnitModel`
  Connectivity Master Unit (`exact`). Every other head unit keeps the START on its Config, and the
  wire is the same as before for it.
- **The fallback (#162, filipeniquini)**: if the car never answers the focus request, even after
  the three retries, the stream starts anyway, as the car may wait for video first (the Mazda 2 in
  #474). An answer, even a refusal, wins. If the car's focus then comes after all, its stream is
  replaced by a fresh START, so a car whose focus is only late (the CX-5 answered once the phone's
  hands-free link was up) still gets its START after its focus. Accepted: a car that waits for
  video and then gives focus gets that one STOP and START, the same as after its reverse camera.
- **`micSetup: false` is dropped** for these Mazdas: the Mazda 6 log (#476) shows the microphone
  working with its SETUP.
- **`focusOnMediaKey` (#477) is a key, off in the built-in rule**: the media key also asks for the
  screen. It is for a car whose menu entry for the phone sends only that key; whether the Mazda 6
  still needs it with the START on focus is for its owner to say.
- Rejected from #477: `videoFocusAtStart` wait/native (`startVideoOnFocus` already holds START back
  until the car hands over its screen) and `restartVideoOnFocus` for every focus.
- **Locked**: the START decision (focus, chosen configuration, running stream) is under one lock in
  `VideoChannel`. The Config's start runs on the session's scheduler, the car's focus on the reader
  thread and the fallback on the main thread; unlocked, a START could be missed or sent twice.
- Not verified in a car: the fallback and its later restart, and the media key.

## Service idle: one predicate for what keeps the service

`ProjectionService` stops itself 3 s after an idle check finds nothing to stay for. The question is
answered in one tested place, `ServiceIdle.keepAlive(Snapshot)`: a session, the USB permission
dialog, the wait for a dropped USB head unit, the head unit server, a wireless connection on its
way, a reconnect series, a held screen-capture consent, a certificate download. Every check goes
through `scheduleIdleStop()` (same 3 s, posted on the main thread as before).

- **A certificate download keeps the service** until its result is stored and announced. Before, a
  download started from the notification on a stopped service lost it after 3 s: the thread ran on,
  but its result was dropped. Downloads are counted, so a second one started meanwhile is kept too,
  and the end of each asks for an idle check, as nothing else would stop the service then. That
  check is new at that moment, so it also stops a service that was only lingering after a failed
  wireless connection (below) once a download started meanwhile ends; any other start command
  already did the same.
- **A USB accessory that fails to open twice lets the service go:** the second failure forgets the
  accessory (when it is still that one), resets its retry budget and asks for an idle check.
  Before, the service stayed with its "Not connected" notification until the user stopped it. With
  the accessory forgotten, a later wireless session that ends no longer waits for that USB head
  unit: it goes to the idle check too.
- **Deferred (item F2 of the connection refactor plan): no idle check after a failed wireless
  connection** (the final failure in `connectWireless` and its early returns), so that service
  still stays as it did. The owner holds this back until a check on a phone shows that a start from
  the Bluetooth receiver, with the service stopped, still connects: stopping more often makes that
  the common path.
- Every other path is unchanged; `ServiceIdleTest` holds the predicate to the old formula for all
  128 combinations of the conditions it had.
- Not verified on a phone: the two fixes (unit tests cover the predicate, not the service's wiring).

## Steering-wheel key remapper

A user remap is checked once, in `SessionInput.onKey`, before the big `when (code)` that gives each
key its default behaviour; a match returns early (on both the down and up event, not just up) so
a remapped key never also falls through to its old behaviour. The remap only fires on key-up, like
most of the keys it can replace.

- Keys are recorded (code to `KeyEvent.keyCodeToString`) as they arrive, regardless of whether
  they're mapped, so the phone's chooser can show every button this car has — including AARE's own
  synthetic codes for dedicated car buttons (telephone, radio, media, navigation, turn-card),
  which aren't real `KeyEvent` constants and so get a less friendly name from
  `keyCodeToString`, but are still choosable.
- The mapping and the seen-keys list share one encoding (`CarKeyMapCodec`): a `SharedPreferences`
  string set of "code\tvalue" entries, decoded defensively (a malformed entry is dropped, not a
  crash) since it's as easy for a future version to add a new field here as for a hand-edited
  preferences file to break one.
- A button can have a second action for holding it (`carKeyHoldMap`, `KeyHolds`), as few cars have
  buttons to spare. Opt in, button by button: only one that has it waits for its release before a
  short press acts, so the others feel as before. At "Default" a hold does what it always did
  (Home's leaves AARE).
- Such a button is timed by AARE even where it otherwise isn't (Home and the arrows, see
  `KeyInjector`): the user asked for it, and a Bluetooth knob or some cars never flag a long press.
- It wins on every screen, over what holding the knob does on the item under it (an app on the rail
  opens beside the current one): the same gesture doing different things would be worse while
  driving. A finger held on the item still does it.

## Duck the music under AARE's own speech, don't pause it

`CarNotificationListener.speak()` (messages read aloud) tagged its TextToSpeech output
`USAGE_MEDIA`. Two consequences: on the phone itself, nothing asked for audio focus at all,
and for car audio (`CarSession`'s audio-policy/Shizuku capture), `USAGE_MEDIA` is one of
`CaptureMethods.MEDIA_USAGES`, so AARE's own speech shared the "media" channel, whose `Focus`
asks the car for plain `AUDIO_FOCUS_GAIN` (full, pausing other car sound) rather than the
"guidance" channel's `AUDIO_FOCUS_GAIN_TRANSIENT_MAY_DUCK` already used for phone navigation
voice.

- Retagged it `USAGE_ASSISTANT` (one of `CaptureMethods.GUIDANCE_USAGES`): when the car exposes a
  guidance channel, AARE's own speech now rides the channel that already asks to duck, not pause.
- Added an actual phone-side `AudioFocusRequest` (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) around the
  TTS calls, tracked with an utterance-progress listener so it is requested once per burst of
  speech and abandoned once every queued utterance has finished (or failed) — not just on every
  individual `speak()` call, since `QUEUE_ADD` can queue several in a row.
- `TextToSpeech.speak()` refuses an utterance (no listener callback ever follows) while the engine
  is still starting, or after it failed: messages asked for during start-up wait for the engine,
  and a refused or dropped utterance counts as done at once, so the focus (and the ducking) can't
  outlive the speech. The count and focus are behind one lock: the listener runs on TTS's thread.
- AARE has no listening (speech-to-text) of its own to apply the "exclusive transient focus while
  listening" half of the request to: `CarRuntime.openMicrophone` only relays the car's microphone
  to a connected car app (an assistant such as Lapin), which requests its own focus if it wants to.

## Video from media apps: the app itself, parked only

"Show video" on the car's media screen launches the media app on the car screen with the
standalone-app launcher (root or Shizuku), instead of a video path of AARE's own: media sessions
carry no video, and the app's own player already handles its streams and DRM. It is opt-in, under
the standalone apps' switch. The app's screen sits above AARE's controls, or fills the app area
(not the rail). When driving starts, the app stays on its display for its sound, under the cover
art. Parking again hands the display a new surface rather than relaunching the app, because a
relaunch would end the video.

## `aare://` links for assistants without a code path into AARE

`CarControlProvider` lets an assistant running on the car screen call car tools directly, but an
assistant that only answers in a notification or a chat link had no way to act on the car. Added
`AssistantLinkActivity`, an exported activity for `aare://navigate|play|open|call` links, backed
by a pure parser (`AssistantLinks.parse`, unit-tested) that doubles as the whole allowlist.

- `java.net.URI` + manual query decoding instead of `android.net.Uri`: this module's unit tests
  don't pull in Robolectric, and the Android stub jar's `Uri` returns nulls without it.
- Only the chosen assistant may open a link (review fix): no `BROWSABLE`, so no web page can
  start it (AARE's browser included), and the caller Android reports (`getCallingPackage()`, else
  the system-filled referrer, never `EXTRA_REFERRER`) must be the package `Assistants.authorized`
  returns, the same app `CarControlProvider` accepts. Rejected: trusting the allowlist alone with
  any caller allowed, which let any app or page start navigation on the car screen.
- `navigate`, `open` and `call` wait for the driver to confirm on the car screen; only `play` runs
  straight away. A link also needs an already-running car session.
- The log records the action kind, never the link (destination, phone number).
- `open`/`play` accept `app`/`action` with `q` as a fallback alias, so the three link patterns in
  the feature request (`?q=`) and the more specific parameter names both work.

## Plain-language diagnostic trouble codes

The car data viewers (phone and car) showed the car's diagnostics sensor raw, as hex bytes. Added
`DtcCodes`, decoding the two bytes per code (AAP's `DiagnosticsData.dtc` has no documented format
beyond "bytes") per the standard SAE J2012 / ISO 15031-6 bit layout into the familiar P/C/B/U +
4-digit codes, and a catalogue AARE ships (`app/src/main/assets/dtc/generic.json`, ~350 entries,
written from scratch for this PR) for the SAE-generic ones.

- Classification follows SAE J2012's ranges per system: P0, P2 and P34-P39 generic, P1 and
  P30-P33 manufacturer-specific; for C, B and U, 0 and 3 generic, 1 and 2 manufacturer-specific.
  (A plain "second character 0/2" rule got B2/C2/U2 and P34-P39 wrong.)
- The two-bytes-per-code layout is the usual OBD-II one, but AAP doesn't document it: it's a
  guess. So both viewers keep each code's raw bytes next to it ("P0128 (01 28) — ..."), and a
  zero pair is taken as padding rather than shown as "P0000".
- The catalogue is read off the main thread, once, the first time a viewer has codes to show;
  until then generic codes show without a description.
- Manufacturer-specific codes show their family ("manufacturer-specific powertrain code") and no
  description: AARE has no way to know what a given manufacturer assigned to e.g. P1300, and
  guessing would be worse than saying so.
- The catalogue is deliberately smaller than "every code ever assigned" (~350, not thousands):
  common P0 sensor/misfire/emissions/transmission ranges, the best-known P2 codes, the common
  U0 network-loss codes, and a handful of representative C0/B0 ones, covering what a driver is
  actually likely to see.
- Both viewers show one line per decoded code ("P0128 (01 28) — Coolant thermostat below
  regulating temperature") instead of the previous single hex-byte row. The descriptions AARE
  writes itself (manufacturer-specific, unknown) are translated; the catalogue's are English.

## Calls through messaging apps from the car's contacts

The car's contact list also offers a call through a messaging app (`VoipCalls.CALL_MIME_TYPES`:
WhatsApp and WhatsApp Business, by their `vnd.com.whatsapp.voip.call` and
`vnd.com.whatsapp.w4b.voip.call` contact rows) when that app has a self-managed phone
account (it hands its calls to Android's telephony; Android 11+). The entry shows the app's name and
icon with the phone number of the app's own copy of the contact; a tap opens that contact row in
the app (`ACTION_VIEW` on the data row, typed with its MIME type), which starts the call. If the app
hasn't the microphone permission, the car screen says so and a phone notification opens its
settings; the call still starts. Google-only calling apps aren't listed. Not done: VoIP calls
don't show in the car's in-call card (it follows the telephony call state). Android drops the app's
call screen without an error when the phone is locked, or (Android 10+) when AARE has no activity
in front and may not draw over other apps; `VoipCalls.place` checks for those first and reports the
call as failed, so the car says to call from the phone rather than show a call that never starts.

## Setup through Shizuku

When Shizuku runs and allows AARE, the "Finish setting up" card offers "Grant AARE's permissions
with Shizuku", and the Connection page offers to stop Google's Android Auto taking the car. A small
Shizuku user service (`setup/ShellSetupService`, process suffix `setup`, removed after each task)
runs the commands as the shell. See `setup/ShizukuSetup.kt`.

- No call takes a command line: the service only builds the commands in `ShizukuSetup`, for AARE's
  own package and the caller's Android user (`uid / 100000`, the user AARE runs as). It runs
  `pm grant` only for a permission the setup asks for on that release, `cmd notification
  allow_listener` only for AARE's listener, and `pm disable-user` / `pm enable` only for Android
  Auto. Each command and its result go to the connection log.
- The one-tap grant skips each permission's own dialog, so its button says beforehand what it
  grants (microphone, location, contacts, call log, calendar, phone calls, nearby devices, local
  network, notifications and notification access): nothing sensitive is granted without the user
  having read it on the button they tap.
- Android Auto: opt-in, behind a confirmation dialog, `pm disable-user` only. It is never
  uninstalled and its data is never cleared, and "Enable Android Auto again" (`pm enable`) undoes it.
  The state shown comes from PackageManager, not from the command's output.
- Mock location (an app op) and Do Not Disturb access are not granted: the setup card doesn't ask
  for them either.
## Car text size and control size

Two independent settings scale the car screen: text size (a font-scale multiplier on
`LocalDensity`) and control size (a multiplier on `CarDimens`' touch targets, rail width, gutter
and icon size; corner radii are a theme's shape choice, not a control size, so they're untouched).
The two sizes below the default shrink icons, gaps and the rail's spare width only: a touch target
never gets under 76 dp, as it has to be hit without looking.

- `CarTheme()` always resets `LocalCarDimens` to `theme.dimens` (themes are data, swapped whole),
  and the dark-bar rail calls `CarTheme()` a second time for night colours. Scaling `theme.dimens`
  directly inside `CarTheme()` from a new ambient `LocalCarControlScale` (set once in
  `CarRuntime.Root`) survives that nested call; overriding `LocalCarDimens` from outside `CarTheme`
  (as the dashboard-cards editor's `touchTarget` parameter does) would not.
- Text size instead overrides `LocalDensity` once at `Root`'s top: Compose's `MaterialTheme`/
  `CarTheme` never touch `LocalDensity`, so that override already survives nested calls without
  the same trick.
## Night mode from the phone's light sensor

A setting lets "Car's day/night" take its reading from the phone's own ambient light sensor
instead of the car's signal. The decision is hysteresis, not a single threshold: separate
night/day lux thresholds with a dead zone between them, and a new reading only takes effect once
it has held for a few seconds (LightNightDecider). Without this, a streetlight passing by or a
hand briefly covering the sensor would flicker the car screen's whole colour scheme.

- No sunset/time-of-day option: AARE has no sunset calculation anywhere (checked DashboardInfo's
  weather code), and adding one for this alone would be a new, unrelated feature.
- The setting only shows under "Car's day/night": a fixed Dark/Light theme has no night mode to
  source, so showing it there would imply it does something it doesn't.
- The sensor is started and stopped with the setting (and always released when the car session
  ends), not left registered when unused: a light sensor is cheap, but there's no reason to keep
  listening when nothing reads the result.
- The decider starts with no state and reports its first stable reading, so a bright start turns
  the screen light without waiting for a change. The light sensor only reports changes, so a timer
  ends the stability window when no further event comes. The sensor only runs while the colours
  follow day/night and the source is the light sensor.

## Wireless handshake for aftermarket adapters

The Bluetooth bootstrap has two answer orders (`WirelessHandshake`): AARE's own (serial and
phone_info in the version response, pings throughout), which strict built-in head units need, and
the official phone's exact order, which some aftermarket adapters need (status-only answers, the
start request acknowledged before the credentials are asked for, no phone pings). Adapters also get
the head unit's own version back in the AAP version exchange. "Wireless compatibility" picks one.

- The adapter order is opt-in: only the Adapter choice turns it on. Auto (the default) is the
  standard order, exactly the old behaviour, except for a car that last reached service discovery
  with the adapter order (remembered per Bluetooth address, 32 at most), which only happens after
  the driver chose Adapter: a driver with both kinds of car sets Adapter once, connects the adapter
  car, and goes back to Auto. Built-in forces the standard order even for such a car.
- Rejected: guessing the order from the Bluetooth name, and trying the other order after a failed
  attempt. A name is chosen by whoever sells the box (or renames it), and a built-in head unit that
  is slow to start would get an order it refuses; a wrong guess costs a connection the driver
  cannot explain. The adapter names #232 uses for its short first-message timeout are the only
  adapter-name list.
- One `WirelessConnector` serves a whole series of attempts (the "car not ready yet" retries), as
  before: it carries state from one attempt to the next (#232's redial that asks a waiting head
  unit to start, an adapter's one quick first try), and the handshake doesn't change within a series.
- No error text goes to the head unit: a failed WifiConnectionStatus carries the status only (the
  text is for the driver, and ours is a log line).
- The per-car memory moves to `KnownHeadUnits` (#233) once that is merged.
## Phone apps on the car screen through Shizuku on Android 17 (#464)

From Android 17 the display service refuses a virtual display whose package isn't the calling uid's
("packageName must match the owner uid"). Through Shizuku the launch helper runs as the shell with a
context Shizuku made for AARE's package, and the shell package context built from it still sends AARE's
op package and attribution, so no display was made and the app never started (found and fixed by
poodle64, tested on a Pixel 10 Pro with Android 17 and Shizuku).

- **Gated to Android 17 and the shell uid** (`callerIdentity` in `LaunchHostService.kt`): only then is the
  shell package context wrapped in the audio helper's `ShellContext` (package, op package and
  attribution all say `com.android.shell`) and given its own `DisplayManager(context)`, since
  getSystemService on a wrapper answers with the base context's manager. Root, and the shell before
  Android 17, keep the previous path exactly.
- **Reuses `audio/ShellContext` and `SHELL_PACKAGE`** rather than a copy in the launch helper.
- **No AIDL change:** the fix is inside the helper process; `ILaunchHost` keeps its ids.
- Not run on our test phone: it has Android 16, which never takes the new path.

## Sessions: one kind for what a link is (`LinkKind`, `SessionInfo`)

`ProjectionService` told its sessions apart with two booleans: `wireless`, which was true for the
head unit server too (it meant "not USB"), and `wirelessProjection`, the one that meant wireless.
What it remembered of a session sat in four fields and the UI state.

- **`service/LinkKind.kt`**: `USB`, `WIRELESS`, `HEAD_UNIT_SERVER`. The kind answers what the callers
  passed by hand: `notUsb` (what `CarSession` is told as "wireless" and what `replacesSession` reads;
  named so that it isn't taken for `== WIRELESS`),
  `trustOnFirstUse` and `endedByWirelessOff` (wireless only), `watchesBluetooth` (not USB, and a peer
  key that is an address: the head unit server's "tcp" is what keeps it out).
- **A LAN one-shot is not a kind** but `SessionInfo.lanOneShot`: it differs from another head unit
  server session only in what its end does to the listener, and it is cleared once that is settled.
- **`SessionInfo` stays after the session ended** (kind, peer key, start, certificate name): the
  reconnects and the next certificate are decided then. `keepAfterHangUp` reads the certificate name
  from it, not from the UI state.
- **Behaviour kept as it was**, quirks included, and pinned by `LinkKindTest` and the table in
  `SessionReplaceTest`. One fix, in its own commit: the reconnect after a certificate download asks
  for a last session of kind `WIRELESS` and for the wireless setting (`reconnectsAfterCertificateDownload`);
  before, a head unit server session counted, and the setting wasn't asked.
- `Settings.WIRELESS_KEY` names the key the service listens for, after `HOME_ACTIONS_KEY`.
  `SettingsBackup.ALLOWED` keeps its literal: every key in that list is spelled out.
- The boolean `replacesSession` stays, as the rule and as what the table test compares the kinds with.
- `SessionInfo` doesn't enforce that only a head unit server session carries `lanOneShot`: a `require`
  there could only crash the service, and one call site sets the flag.
- Not covered by tests: the order of calls in `startSession` and `onEnded`, which was checked by
  reading; the service itself has no unit tests.

## Rail apps: a flat chosen list replaces the dynamic slots, not alongside them

When the user picks apps for the rail on the phone (`Settings.railApps`), the rail shows exactly
that list, in that order, clickable to open each app directly — it stops binding the nav/media
slots to whatever is "active" and showing recents. Mixing both (the user's picks plus the dynamic
nav/media/recent behaviour) would make the setting's effect unpredictable. An empty list (nothing
chosen, the default) keeps today's dynamic rail untouched. Resolution happens at render time from
live `CarUiState.apps` (`resolveRailApps`), so an uninstalled app's key is skipped without special
handling and nothing needs to be recomputed when the app list changes.
## Rail widgets: battery split out of the network icons, which stay unconditional

`PhoneStatusIcons` (wifi/signal + battery, together) stays for the layouts that already show it
as one unit (the dock, the classic bottom bar). The configurable rail (`Settings.railWidgets`)
only lists what the feature asked for — clock, outside temperature, phone battery, weather — so
`NetworkStatusIcons` (wifi/signal) was split out of it and kept as unconditional rail chrome next
to the chosen widgets, rather than inventing a "network" widget nobody asked to configure or
folding wifi/signal into the "battery" pick where turning battery off would silently drop them too.

## Rail buttons: the driver's end can be chosen, Apps/Home always stays

The buttons at the driver's end of the rail or the taskbar are a list, the one in the corner first
(`Settings.railButtons`, `RailEndButton`): the voice button, Apps/Home and one for the dashboard's
layout picker, which only a held button or the car's Home key opened before. The default is the
voice button and Apps/Home, as it was.

- **Apps/Home can be moved but not left out**: it's the only way home on a car with touch alone.
- The voice button left out comes back while it's the one that stops the assistant.
- The layout button shows once there's a saved layout to pick, as the picker does.
- A third button on a side rail takes its room from the rest as a shorter screen would
  (`sideRailFit`). Like the rail's apps and widgets, this is the Taskbar look's only: the Dock and
  Classic keep their own bars.

## Outside temperature: the car's sensor is always Celsius, shown with an explicit unit

The fetched weather already carries the right symbol for the phone's locale (°F in the US...), but
AAP's `Environment` sensor has no locale: converting it would need a units setting nobody asked
for. The temperature widget shows the car's own reading as "<value>°C" when the car reports one,
falling back to the weather (with its own unit) only when it doesn't.

## Calendar agenda: a day-only widening of the query window, gated on the count

`DashboardInfo.nextEvents(context, limit)` only widens its ContentResolver window (12 hours to a
week) when `limit > 1`. At the default (1), the window and the single returned event are exactly
what `nextEvent` returned before, so turning the setting on is the only way to see anything new —
nothing shifts for someone who never opens the new setting. The day label itself
(`labelAgenda`, in `car/DashboardInfo.kt`) takes a clock and zone instead of reading the real one,
so it's a plain JVM-testable function; `CalendarAgendaCard` calls it with the real clock and zone
and still renders a single event exactly as `CalendarCard` always has, so the on-screen look at the
default setting is unchanged, not just the data behind it.

A calendar card kept on screen when empty (a saved layout's slot without *hide when empty*) is
the "always show it" choice; there is no setting of its own for that. With nothing in the next
12 hours it shows the coming week's first event instead (`laterEvents`: `selectAgenda` with
`weekAhead`, the first day that has one, so a meeting next week doesn't hide today's all-day
event), and "No events" when there is none. The check for whether the card has something
(`hasContent`) still looks 12 hours ahead, so a slot set to hide when empty, and the automatic
dashboard, behave as before. The week is read only while the 12 hours have nothing and the
dashboard uses the calendar; an agenda (more than one event) already looks a week ahead.

## Reconnecting a wireless link that dropped

A wireless session that failed without a bye-bye from either side is reconnected by itself: 5 single
attempts, after 3, 6, 9, 12 and 15 s (`WirelessReconnect`),
apart from the initial connect's "car not ready yet" retries. A Disconnect, the car's bye-bye and
the phone's Stop all say goodbye first, so they are never reconnected.

- Ignition off drops the link without a bye-bye too; it is told apart by the car's Bluetooth
  disconnecting (ACL_DISCONNECTED) up to 20 s before the drop or any time after it. Further back
  doesn't count: some adapters hang up their Bluetooth link right after the bootstrap.
- A reconnected session that drops again within a minute continues the same budget, so a link
  that keeps failing is not reconnected forever.
- **Also when it failed before the car screen was up** (it used to take one that had been there): some
  cars close their first session while they are still starting, and the drive then began without
  projection until the driver connected by hand. Not after a refused certificate, which needs the user,
  nor after a goodbye from the car, however early. A hang-up during the TLS handshake that AARE takes
  for a dropped link (`keepAfterHangUp`, once in a row) counts as one here too. Only a session that
  was on the car screen starts a fresh budget, so a car that never gets there gets 5 attempts in all.
- **The phone is kept awake** (a partial wake lock) while a wireless link is made or made again, the
  waits between the tries included: with the screen off and no charger it could sleep through them, and
  the reconnect came late or never. The lock ends with the series, is taken anew for each try and runs
  out by itself after 5 minutes (`CONNECTING_AWAKE_MS`). Waiting between drives still holds none.

## One-tap wireless: companion device association

On Android 13+ the user can associate a car already used wirelessly (its Bluetooth address is a
trusted head unit's key) as a companion device (`CarCompanion`). Android then binds
`CarPresenceService` when that car's Bluetooth connects, which starts the wireless connection,
and lets AARE start its foreground service from the background (no "tap to connect" notification).

- The association is with the car's Bluetooth address. Android approves a WifiNetworkSpecifier
  request by itself only when an association matches the access point's MAC (the BSSID), which
  head units rarely share with their Bluetooth address (`WifiApproval.Way.COMPANION` handles the
  ones that do).
- Otherwise, opt-in and only for associated cars, a Shizuku helper (`ShellWifiService`) runs the
  Wi-Fi service's shell command `cmd wifi network-requests-set-user-approved <pkg> yes` right
  before the request, and `no` once it is answered. That approval is per app, not per request: while
  it is on, every network request AARE makes is approved, and it would stay on if AARE were killed
  before `no`. So `no` runs in a finally (also after a failed `yes`), and a note written before
  `yes` (`shell_wifi` preferences) makes the projection service take a leftover approval back when
  it next starts (`ShellWifi.recover`, never while a join holds one; the note stays until `no`
  works). The network request stays AARE's own (app-only, local-only, never the default network).
  If the command fails, Android asks as before.
- No automotive companion profile: it needs a permission only Android Auto's role holder gets.
## Phone assistants on the car screen (no car app)

The voice button's fallback for an assistant without a car app (Google Assistant and most others)
opened it on the phone (`Assistants.startOnPhone`). An opt-in setting
(`Settings.assistantOnCarScreen`) instead shows it on the car screen through the same virtual-
display launcher as standalone apps (`AppLauncher`), in a bar positioned like the car-app assistant
bar rather than full screen.

- Off by default (today's behaviour kept); only offered when the launcher is available (root or
  Shizuku), same gate as standalone apps.
- It opens the assistant's voice UI (`ILaunchHost.startAssistant`: `ACTION_VOICE_COMMAND`, else
  `ACTION_ASSIST`, as `Assistants.startOnPhone` does), and the app's main activity only if it has
  neither, not `getLaunchIntentForPackage`'s home screen.
- Parked only, like other launched phone apps: it is an ordinary phone app mirrored with injected
  touches, not a car template. While driving (`ui.drivingRestricted`, so passenger mode lifts it)
  the voice button opens the assistant on the phone, as with the setting off, and a bar left open
  is closed when driving starts.
- On a launch failure (no root/Shizuku binder, nothing to open) it falls back to
  `Assistants.startOnPhone`, same as when the setting is off.
- It shares `LaunchedAppSurface` with `StandaloneAppScreen`, and installs no Back handler: the
  car's Back closes the bar first.

## Launched apps: the screen's decisions live in `LaunchState`

What a launched app's screen does next (connect, start, hand over a surface, open a place, move the
keyboard, release) is decided by `launch/LaunchState.kt`, a pure function of state and event that
gives the next state and a list of effects, tested in `LaunchStateTest`. `StandaloneAppScreen`,
`LaunchedAppSurface` and the assistant bar only run the effects (the helper calls among them
through a `LaunchSession`, see below): a change to the launch flow goes in the model, with its
test, not in a composable.
`launch/LaunchModel.kt` holds the state for the composition, which reads `started`, `phase` and `failure`.

- The first step changed no behaviour, so it kept the quirks of before, each pinned by a test and
  to be flipped on purpose in a later step. Still kept: a dead helper's notice is only cleared by a
  start that works (a new start that fails leaves "stopped", not its own reason); an "audio only"
  app is restarted after a drive, because its caller's `audioOnly` is false again by then.
- Flipped: a start that fails no longer shows "Starting" for ever. The helper's `start` returns a
  code instead of a display's id (`launch/LaunchOutcome.kt`: -1 no display, -2 the display was made
  but the app did not start on it), and no helper at all is a third; the screen shows one short
  line for each, and the diagnostic log gets one line (package and reason). The helper removes a
  display the app did not start on, instead of leaving it to show as a black screen. The next
  surface (parking again, reopening) tries again, and says "Starting" from its first frame;
  nothing retries by itself, and the app is not opened on the phone instead.
- Known gaps of that, left as they were: the helper counts any start result of 0 or more as
  started, though the platform has a few positive results that are not a start (such an app still
  shows as started over a black display); when the helper goes between connecting and starting,
  the line is "no display", not "no helper"; and on the "didn't start" line with a helper
  connected, the car's Back still goes to the helper, which has no display to send it to.
- A place the helper did not open in a launched navigation app raises the notice of a "navigate
  to" with no navigation app, rather than being dropped in silence. A place still waiting when the
  start fails raises none: the screen already says the app did not start. The notice is raised
  even when the screen closed while the helper was asked, as the place is lost all the same, and
  the helper is asked even when the screen's effect restarts first (it used to drop the place then).
- The assistant bar shares the surface's steps only: it keeps its own "started", and gives up
  (release, open on the phone) when the start fails, which the diagnostic log notes with the same
  line as a launched app's.

## Launched apps: a helper per app

Each launched app's screen binds a helper of its own: `AppLauncher` takes a key per role and
package, `launch:<package>` for a launched app and `video:<package>` for a media app's video
(`AppLauncher.appKey`, `videoKey`). Before, every launched app used the one key `launch`. Shizuku
keeps one user service per tag, and going from one app to another on the rail has both screens
live for a moment: the screen that closed unbound, with remove, the helper the new screen had just
bound. The new app showed "stopped", and after a few quick switches "no root or Shizuku" with
Shizuku running.

- The Shizuku tag and the process name's suffix are both `AppLauncher.helperName(key)`: letters,
  digits and underscores. Replacing the other characters alone would give `a.b_c` and `a_b.c` one
  name, so such a key gets eight hex digits of its SHA-256 after it, and at most 64 characters of
  the key before it. A key that is already plain (`assistant`, `location`, `command`) is its own
  name, so those three helpers are the ones they were. Only ASCII letters count as plain (package
  names have no others).
- Cost: one helper process per live launched screen, removed when the screen releases it. One
  launched app at a time is as before. Root always started a process per launcher, and still does.
- Over Shizuku, an app open both as a launched app and as a media app's video now has two helpers
  and two displays at once, as it always had over root; before, the shared helper closed the first
  display when the second started. Android then moves the app's one task from one display to the
  other. Not checked on a phone.
- The same app closed and reopened at once (same key) could still lose its new helper to the old
  screen's release: closed by the queue per key of the next section.
- Tested in `HelperNameTest` (names legal, distinct, stable) and `HelperBindingTest`, where
  `FakeUserServices` plays Shizuku's one helper per tag. What Shizuku itself does with two tags of
  one service class is checked on a phone only.

## Launched apps: the helper's calls leave the main thread

A launched app's screen made its helper's calls itself: touches, the Back key, resizes and the
stop of a release on the main thread, connect and start on a thread per surface. Each is a call
into another process, so a slow or hung helper froze the car's interface. `launch/LaunchSession.kt`
(not a composable) now owns the screen's `AppLauncher`: `StandaloneAppScreen`, `LaunchedAppSurface`
and the assistant bar hold a session and no launcher, and every call (connect, start, resize,
touch, key, view, keyboard, release) is queued and made on a worker, in the order asked.
`LaunchState` still decides the steps; `ILaunchHost` is unchanged. No setting: the calls and their
order per app are the ones of before.

- One serial queue per helper key, for the whole process (`HelperQueues`), shared by every screen
  of that key. A screen that closed has its stop and unbind done before the same app's next screen
  binds, which closes the gap the section above left (A, B, A quickly: over Shizuku a late unbind
  removed the new screen's helper). Two keys never wait for each other. Threads come from a cached
  pool, one only while a helper has something to do. A call that throws is logged and the queue
  goes on: a key's queue is for the life of the process.
- A release is queued last: what was asked before it is done first, then `stop` (the focus
  hand-back to the phone), then the unbind. What is asked after it is dropped; a place to open
  still counts as lost and raises its notice. Leaving the screen returns before the helper has stopped.
- Two things a release still does at once, as it did when it ran on the main thread. A helper
  still being bound is given up (`abandonConnect`: the connect waiting for it returns, and the
  session connects no more), so a screen closed on "Starting" does not hold its key's queue, and
  the same app reopened, for the rest of the 8 s. A helper already bound is left for its stop. And
  the screen hears no more of its helper: a death between the release and the unbind, which now
  come apart, is not reported (the assistant bar would open the assistant on the phone for a bar
  that has closed).
- While a helper is let go (the stop, up to its 3 s, then the unbind) the session has none:
  touches are dropped and Back goes to the car, as when the release took the helper first.
- A `stop` that does not answer is waited for 3 s, then the helper is unbound all the same, which
  ends its process (and the stuck call with it). A connect is bounded as before (8 s, or the
  release, see above; over root the bind itself blocks and is not cut short, as before). A `start`
  that hangs is not bounded: it holds its key's queue, so that app's screen stays on "Starting"
  when reopened, where before the main thread hung on the release behind it.
- The steps of one start (connect, start, the stale-surface release) run as one piece of the
  queue, as they did on their thread: nothing asked meanwhile comes between them.
- Touches waiting for a busy helper are thinned by `TouchQueue`, a pure function: a MOVE replaces
  the MOVE waiting just before it in the same gesture (same down time and pointer). DOWN, UP and
  keys are never dropped and nothing changes place, so a key between two points keeps both. A
  helper that keeps up gets every point.
- A touch or key with no helper bound is dropped when it happens, as before, not kept for the
  helper being bound: a tap on "Starting" must not land in the app seconds later. A resize, the
  keyboard's place and a place to open are queued whatever the helper's state, and do nothing
  without one when their turn comes.
- The `Surface` made for each view callback is released once the next one was handed to the
  helper (which has its own copy), on the worker so no waiting call still needs it. The last one
  is left to the collector, as all of them were.
- Tested in `TouchQueueTest`, `HelperQueuesTest` and `LaunchSessionTest` (fake transports, an
  executor the test holds, or real threads where the order across screens is the point): order,
  stop before unbind, drops after release, a hung start, a hung stop, a stale surface's release, a
  bind given up, a death after the release, and a reopen on the same key with `FakeUserServices`
  while the old stop hangs. Not checked on a phone: the timing against a real helper,
  and that releasing a replaced `Surface` leaves the display's picture alone.

## A launched app's picture: never a black screen that waits for a touch

A launched app is on a display of its own, and a media app's video stays there through a drive and gets a new surface when its screen
comes back. Three things left the screen black (found in #650, in a car and then in the simulator):

- **The same size again.** The display gets a new surface and no new size. Android 17 sends no picture into it until the app draws
  one, and an app that stands still draws none: black until a touch. The helper makes the display 2 pixels shorter for 100 ms then
  (`LaunchHostService.resize`), which always brings a picture.
- **The app had gone.** Its own Back closed it, or it was opened on the phone during the drive, which moves it there. It is opened
  again on the car's display (`LaunchHostService.relaunchIfGone`).
- **The display is off.** The app's display is a screen of its own to Android, which turns it off after the phone's screen timeout without a
  touch. Waze asks for a screen that stays on, but that counts only while Waze is in front. In a drive the phone's call screen came up over
  it, ten seconds later Android turned the display off, and nothing in the car turned it on. At a desk the phone's "Stay awake while
  charging" hides it. The helper holds a wake lock for that display alone, in every drive (`LaunchHostService.holdAwake`), and takes it anew
  with each surface, which turns on a display that is off all the same. The phone's own screen still goes off as it likes: the lock is only
  held for a display that Android really gave a display group of its own (`hasOwnGroup`). In the phone's group it would keep the phone's
  screen on, so there only "No-sleep mode for standalone apps" holds it, as before.

`PictureWatch` notes each surface in the connection log ("app picture"): how long its first picture took, or that the screen was black, and
then it asks for the picture once more. If none comes in three seconds, the app is opened on a new display, once until a picture is seen.

## A call's screen belongs on the phone

Android opens what comes up by itself on the display touched last. In a drive that is the car's, so the phone's call screen or an alarm
covered Waze. The helper moves such a screen to the phone (`LaunchHostService.sendToPhone`): one of another app, over the app the driver
opened, that is made to show over the lock screen or to turn the screen on. What the driver opens from the app itself, such as a link,
stays with it. Calling apps that set this only while they run are not recognized; their screen stays in the car.

Not done: a display that never takes the focus (`OWN_FOCUS` with `STEAL_TOP_FOCUS_DISABLED`). Android then opens these screens on the phone
by itself, but the car's on-screen keyboard no longer comes up in the app: no search in Waze.

## Car microphone for phone apps

On unless turned off (`Settings.carMicForPhoneApps`; opt-in before 2.0), where Shizuku or root is allowed, on Android 10+. The Shizuku helper
registers, as the shell, an audio policy with an injection (recorder) mix matched to the
DEFAULT, MIC, VOICE_RECOGNITION and UNPROCESSED capture presets, and watches the phone's recordings
(`AudioManager` recording callbacks: the shell sees each app's uid). When another app records with
one of those sources, AARE opens the car's mic (shared with car apps in `MicRouter`), pipes its PCM
to the helper, and the helper plays it into the mix; 1.5 s after the last such recording stops, the
car's mic closes. See `audio/PhoneAppsMic.kt`, `CarMicForApps.kt`, `ShellMicInjector.kt`.

- Lazy, not always on: the mix's track plays only while the car's mic delivers. Android moves a
  matching recording to the mix only while its track plays, so the recording starts on the phone's
  mic and moves to the car's a moment later (the input is reopened under it; apps on AAudio may see
  a disconnect). Keeping a silent track playing for the whole session would avoid the move, but
  apps would record silence whenever the car refuses or lacks a mic, and the phone would run an
  audio path all drive long.
- Not VOICE_COMMUNICATION (calls and VoIP keep their own route), not CAMCORDER, not hotword.
  AARE's own recordings are excluded by uid where the platform's recorder mixes take a uid rule;
  where they don't, they could only ever hear the car's mic, so there is no loop.
- No voice-session message to the car for phone apps (car apps send one): it announces an assistant
  session, which head units may answer with their own UI or by lowering their sound; a voice note
  in a messenger doesn't call for that. To revisit if a car only sends its mic during one.

## A car that doesn't answer the microphone request

A head unit may send its microphone's sound without answering the request, or do neither.

- **Sound counts as the answer** (`MicrophoneChannel`). A refusal still stops it.
- **Neither for 2 s: the phone's microphone fills in** for a car app (`MicRouter`), and leaves as soon
  as the car's comes. The car isn't told, so what it receives stays the same, and a slow one works as
  before.
- Not for the phone's own apps (`CarMicForApps`): giving up there means closing the car's mic, a new
  message to a car that may only be slow. The owner's call.

## The phone's keyboard over the mirrored screen while driving

The map stays on the car screen when someone types on the phone, but the car's touches aren't passed on
from then on, so nothing can be typed from the car. Android tells an accessibility service when a keyboard
opens, not when it closes (that takes reading the phone's windows, a right AARE doesn't ask for): touches
come back with the next app window, Back, or once parked.

## Reply by voice, opt-in

The messages screen answers with the car keyboard only when parked. *Reply by voice* (off by
default) adds a button that dictates the answer, while driving too, as Android Auto does:

- Listening uses the phone's own speech recognizer (`SpeechRecognizer`, the one voice typing
  uses), so AARE handles no microphone for it: with *Car microphone for phone apps* on
  (`CarMicForApps`) the recognizer hears the car like any app, otherwise the phone's mic. No new
  permission (RECORD_AUDIO is already asked for in setup) and no new connection.
- Nothing is ever sent by itself: what was heard is read back ("…, send it to Anna?") and sent
  only on a spoken "yes" or *Send*. The answer is listened for once the read-back is over (so it
  doesn't hear itself); a "no" anywhere cancels and wins over a "yes", so "no, don't send it"
  never sends; anything else, or silence, leaves it to the buttons. The words are strings
  (`msg_voice_reply_yes_words` / `_no_words`, comma-separated) so each language gets its own,
  and the English ones always count. *Again* dictates anew, *Cancel* or back drops it. Late
  recognizer callbacks can't change a reply waiting for its answer, and a reply is sent once
  (`VoiceReplyStep`, unit-tested).
- While driving the dictated text isn't shown, like messages: it is read aloud instead.
- While listening AARE holds transient exclusive focus with the assistant usage, so the music
  pauses and the car goes back to it; the read-back ducks it like a message read aloud. A
  recognizer that neither answers nor fails is given up after 15 s, so the music never stays
  paused. Before listening AARE stops its own voice (*Again* during the read-back), so the
  recognizer can't transcribe it, least of all through the car's microphone.
- A weak signal (tunnels, driving), a server error or a busy recognizer offers *Again*; only no
  recognizer or no permission is final.
- It sends through the same reply action as the keyboard reply (`CarNotificationListener.reply`).

## Hidden apps and launched phone apps (owner, 2026-12-10, PR #158)

A phone app picked as a launched (standalone) app shows in the car's app list **even when its
package is hidden** on the phone (`CarRuntime.inAppList`): picking it is the later, more explicit
choice. Its native entries (car app, media, messaging) stay exactly as hiding left them: a pick
never replaces or removes them. The launched version is parked-only by default, so with Spotify
picked, removing the native media entry would lose the one that keeps working while driving.
The phone's app order and rail lists follow the same rule (a hidden package's pick is listed there,
once per package). Rejected: letting a pick take over the package (the PR's first version).

## Car apps' own colours

A Car App Library app can declare a car theme (`androidx.car.app.theme` meta-data on its service,
else on its application, else its application theme) with `carColorPrimary`/`carColorPrimaryDark`
and `carColorSecondary`/`carColorSecondaryDark`. CarColor.PRIMARY and SECONDARY in that app's
templates take those colours (day or night variant), for every app and API level. Everything else
on the car screen, and a pair the app doesn't set, keeps the car theme and its accent: the app's
colours only reach what the app itself asked to be coloured. The theme *style* an app can report
from Car App Library 1.9 (`getAppTheme`) only changes progress-bar end caps, which the library
version AARE builds against can't express, so it isn't asked.

## Car app action countdowns

In a row of actions (Pane, Message, SignIn and map pane buttons, a list row's actions) the default
action (`Action.FLAG_DEFAULT`) counts down 10 s, its button filling up, and then clicks itself.
In a row without one, a few listed apps (`TemplateQuirks`: Waze, Uber Driver, the library samples)
can give an action their own countdown with a title variant "TimedActionParams|duration:N"
(seconds, held to 3-60 s so an app can't make a button click itself before the driver can read it,
or wait forever); only the first such action of a row counts down, and those variants are never shown as
text, for any app. The countdown is time-based, not an animation, so phones with animations off
don't click the action at once; a template refresh with the same action keeps counting.
Alerts keep their own timeout, not their default action's countdown.

## Car app screens: refresh or new screen

A new template from a car app is a refresh of the screen on show (keeping what's typed, pan mode
and the scroll position) when the screen stack has the same depth and screens and the top
template has the same class. For the apps in `TemplateQuirks.mapHeaderStartsScreen` (Waze from
versionCode 1030423, the library samples), a MapTemplate whose header title changed (or whose
header came or went) is a new screen too. Other content checks (a pane's header, its loading
state, the rows) aren't made.

## Home actions: one shared connection, secrets apart, plain http only at home

Smart-home actions and tiles (`docs/home-actions.md`) run through one process-wide `HomeHub`, shared
by the car session and the on-phone preview: two connections with the same MQTT client id would
knock each other off the broker. Arrival triggers run only for a car session. The MQTT client is
AARE's own (MQTT 3.1.1 without QoS 2 or wills): a few hundred tested lines instead of a new
dependency. The broker password and every header value go to a private preferences file of their
own (`home_secrets`), not the main settings, so a settings export can't carry them whichever way it
is built; header values all count as secrets because that is where tokens go.

Plain `http://` (maintainer's decision): https stays the default, and http is allowed only to the
home network (localhost, `*.local`, RFC 1918, 169.254/16, loopback, `fc00::/7`), only when the HTTP
server's *Allow plain http on my home network* is on, with a warning. Public http stays refused.
Opening cleartext in the network security config was rejected: it can't be limited to address
ranges and would apply to the whole app (the browser too). Plain http goes instead through AARE's
own small HTTP/1.1 client (`PlainHttp`), to the very address that passed the check, so a name
can't pass as private and then connect elsewhere.

Arrival triggers (maintainer's decision): opt-in per action (off by default), and they never send
by themselves: the car screen always asks for one tap, whatever the action's *Ask first*, because a
position can be wrong and nobody watches the screen when it fires.

## Automatic Bluetooth pairing for calls (Shizuku, opt-in)

Builds on #229 (maintainer's decision): `BluetoothPairing` and `PairingCheck` handle the car's
authentication data (BluetoothAuthenticationData) and match it with Android's pairing request,
for everyone. This option only adds what an app can't do: when the car answers AARE's Android
Auto pairing request with "not paired" and the user turned it on (Android 12+), AARE starts the
bond itself (createBond, an app's own BLUETOOTH_CONNECT), and a Shizuku helper
(`ShellBluetoothService`) answers what `PairingCheck` accepted: setPairingConfirmation for a
matching numeric comparison (it needs BLUETOOTH_PRIVILEGED, which only the shell has here), or
setPin when AARE's own setPin was refused. The helper can do nothing else.

- Scope: only the address the head unit announced on its Bluetooth channel, checked again on every
  broadcast; nothing else is ever bonded or confirmed.
- A numeric comparison is only confirmed when `PairingCheck` found its passkey equal to the one the
  car sent, so a different device can't slip in under the car's address; a mismatch is never
  confirmed. Anything else is left to Android's dialog, which stays up (the pairing broadcast is
  not aborted) and is the fallback for every failure.
- On Android 10 and 11 the option does nothing (AARE uses Shizuku only on 12+), and the log says
  that is why.

## Bluetooth on for the drive, opt-in (PR #292)

Calls go to the car over Bluetooth hands-free, so with the phone's Bluetooth off they stay on the
phone, and nothing says why. *Bluetooth on when connected* turns it on through Shizuku or root, or
shows a notification with Android's own question.

- Off by default: many keep Bluetooth off on purpose, and every car that takes calls would do it.
- Once, when the car connects. Turned off during the drive, it was the user: only the notification.
  Airplane mode counts as the user's choice too.
- *Off when disconnected* only undoes AARE's own change. That AARE turned it on is saved
  (`bluetooth_turned_on`), so after a crash the end of the next drive still turns it off; not
  AARE's next start, which can be a reconnect in the middle of the drive. Never during a call.
- The helper is not shared with the one that answers the car's pairing: it ends after its one command.

## Video: no more frames than the head unit offered to take (2027-01)

A head unit's video configuration says 30 or 60 frames a second. AARE gave that number to the encoder,
which only plans its bitrate with it. What was really sent followed the phone's screen: 120 frames a
second from a 120 Hz phone. In the two reports of a picture that falls further behind the longer the
drive lasts, up to minutes (#475, #668), the logs show exactly that, to cars that confirm each frame
as it arrives and only then decode it, so the phone never notices.

- The encoder's input now drops what comes faster than the configuration's rate (Android 10+, where
  the system can do it). The newest dropped frame isn't lost: it is repeated once the picture rests.
- It changes what every head unit receives from a phone that draws faster than the car's rate, so a
  vehicles.json key turns it off: `"limitFrameRate": false`.
- Measured with the desktop head unit and a 60 Hz phone, the car screen moving all the time: a car
  offering 30 got 59 frames a second before and 30 after. A car offering 60 got 59 before and 57 after:
  frames that come a little early are dropped now and then. No car has been tried.
- Not done: telling the virtual display itself to refresh more slowly (Android 14+). It would save
  the phone the drawing too, but frames drawn between two of its beats can get lost (see #650).

The limit spares the car, not the phone: with its screen on at 120 Hz it still drew 120 frames a second
and threw half of them away. So the car screen's UI now has a clock of its own (`CarFrameClock`, from
#650) that skips every other beat of such a screen, and a launched app's new picture waits for the
UI's next frame, 8 ms at most (`AppPictureView`).

- 60 for every car, also one that offers 30: the encoder takes its 30 out of them as before.
- `"limitFrameRate": false` turns this off too: a car with it still gets a frame at each refresh.
- The encoder's limit stays a hair above the offered rate. #650 had it a tenth above, as the UI's 60
  frames come so close to it that one is dropped now and then, as on a phone with a 60 Hz screen. But
  a phone whose screen runs at 90 or 144 Hz would then send a car 66 a second where it takes 60.
- Not done: asking a launched app's own display for 60. It still draws as often as the phone's screen
  refreshes; only the car's picture is drawn less often.

## What a car doesn't know yet

A recorded drive of an F-150 Lightning (#650) showed that a car may say things it doesn't know. It answers the first request with a stand-in,
a battery at 94%. Seven seconds later the level has no value, and the gauge says 0% and 0 km without its low battery warning. The true
level came after 130 seconds. Switched off, it says 87 °C outside, the byte 254 for "unknown". Car apps were told all of this.

So `CarData` leaves out what can't be meant: nothing left without the warning, a level without a value, a temperature no battery or air
has, and the first energy model's level until a different one or 15 seconds have borne it out (the same again may be the stand-in
repeated). An electric car that knows its battery at once shows it up to 15 seconds later than before.

## Where the sound plays: one choice, and one per car

Maintainer's decision (2027-01-01), asked for by people whose car plays AARE's sound badly and by those with two head units, one of
them only a screen: *Car audio* starts with where the sound plays. **Car, through AARE** is the default and works as before; the others are
**Bluetooth**, **Phone speaker** and **Headphone jack**. The car connected last can have its own choice (`KnownHeadUnits.soundOutput`).

- With anything but the default, AARE leaves the car's sound channels closed. Two cars played Bluetooth music well that way over USB (D470);
  with the channels open but unused, one of them switched to its own player. So nothing is captured or muted, and AARE's videos and voice
  engine play on the phone.
- The car taking its sound back doesn't pause the music then: it isn't the car's.
- A session keeps the choice it began with, since the car's channels open only once.
- Keeping the sound on one output while others are connected needs the shell's right to set a preferred device (`ShellOutput`, Shizuku or
  root, Android 11). Bluetooth and the jack are only held next to each other, the speaker always. Without the right, Android picks.
- It's undone at the end of the drive, and at AARE's next start if it was killed. A choice another app made is left alone. Calls too.
- The car's Bluetooth channel stays open, because some cars show nothing without it. A `skipServices` rule can still close it.
- Not done: a choice per kind of sound, and which Bluetooth device when several are connected.

## Two APKs: the normal one for Android 7, a legacy one for Android 6

Maintainer's decisions (2027-01-01), replacing the move to Android 7 of 2026-12-22. Nothing but AARE's
own code kept Android 6 from working: a recording listener every session built, and a few Java
classes Android has from version 7 on (`CompletableFuture`, `ConcurrentHashMap.newKeySet`,
`Map.merge`), now replaced. But newer versions of Compose, which draws AARE's screens, need Android 7.
So from 2.0.0 on the same code makes two APKs (`productFlavors`):

- **`modern`**, for everyone: Android 7 and newer, the newest libraries. `aare-<version>.apk`.
- **`legacy`**: Android 6, with the last Compose (BOM 2026.09) and core-ktx (1.19.1) that run there.
  `aare-<version>-legacy.apk`. **Best effort**: it goes the day a library or Compose's own changes
  would need code only for it. The release page, the README and a notice in the app say so.
- Same app id, signature and version code: one installs over the other and keeps the settings.
- The legacy version only announces an update when that release has a legacy APK.
- Its two held versions are written in `app/build.gradle.kts`, not in the version catalog, where
  Dependabot would raise them together with the normal ones.
- Shizuku's own manifest asks for Android 7: the legacy manifest overrides it, and its provider is off
  below that.
- Code that only Android 7 and newer can run needs a version check, as for any other version.
- Not on Android 6: touching the mirrored phone screen from the car (services can't touch the screen
  before Android 7), pausing music while a phone app records (Android doesn't say), and turning a
  photo taken sideways for the background.
- What crashed or did nothing on Android 7 is fixed since 2026-12-22: the certificate download, the
  app list, the root check, dictation, the setup's permission list, and the car picture itself
  (#433). Answering a call from the car needs Android 8, so the button isn't shown below that.
- CI builds both, and runs lint's `NewApi` check on the legacy one (`lintLegacyDebug
  -Paare.apiCheck`), and only that check: it finds calls the oldest Android doesn't have, which no unit test or newer phone shows. Missing
  translations don't fail it. It doesn't cover the `aap` module (plain JVM, no Android lint): there,
  compare with the "Added in API level" of the Java class.
- Nobody has run this on an Android 6 or 7 phone yet.

## Android 6 and 7 supported (minSdk 23): the first round

Maintainer's decision: lower `minSdk` from 26 (Android 8) to 23 (Android 6), so AARE installs on
older phones too. Android 8 stays the better-supported baseline; a one-time notice on the home
screen (`OldAndroidNotice`, `ui/HomeNotices.kt`) tells Android 6 and 7 users what's limited there, with a
"Don't show again" choice (`Settings.oldAndroidNoticeDismissed`); OK alone shows it again next
launch. Behaviour on Android 8+ is unchanged — every fix here only adds a branch for `SDK_INT < 26`
(or rewrites something to work identically everywhere, see below), never changes what already ran
on 8+.

What the lower `minSdk` touched:
- **Notification channels (API 26) and `startForegroundService` (API 26).** `ProjectionService`
  gained `ensureChannel`/`notificationBuilder` helpers: a channel (and its own `Notification.Builder`
  overload) from Android 8, the deprecated single-argument builder with `PRIORITY_LOW` below that
  (same look, but it can't be muted separately from AARE's other notices in system settings — the
  one thing the notice calls out). `CertificateUpdates` and `VoipCalls` share the same helpers.
  Starting the service now goes through `ContextCompat.startForegroundService`, which already picks
  `startService` below Android 8.
- **`AudioFocusRequest` (API 26).** `CarNotificationListener`'s read-aloud focus now falls back to
  the deprecated `requestAudioFocus(listener, streamType, durationHint)`/`abandonAudioFocus` below
  Android 8; same `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` behaviour either way.
- **`AdaptiveIconDrawable` (API 26).** `MediaDiscovery`'s Spotify icon fix (a black backing layer)
  only runs from Android 8; below that Spotify's icon is used as shipped (no black backing, a
  cosmetic difference only).
- **`CompanionDeviceManager` (API 26).** Already gated well above the new floor (Android 13), so
  behaviour doesn't change; `CarCompanion` only needed `@RequiresApi`/`@ChecksSdkIntAtLeast`
  annotations so lint can see that its own `supported()` guard covers it.
- **`java.time` (API 26), without core library desugaring (a new dependency, and the owner's call to
  skip it).** `CalendarIcon.msUntilNextDay` and the calendar agenda (`DashboardInfo.selectAgenda`/
  `labelAgenda`, `DashboardWidgets`) were rewritten on `java.util.Calendar`/`TimeZone` instead of
  `ZonedDateTime`/`LocalDate`/`ZoneId`/`DayOfWeek`: a day is the epoch millis of its local midnight
  (comparable and orderable), `Calendar.add(DAY_OF_MONTH, 1)` keeps DST handling (a 23- or 25-hour
  day), and `AgendaDay.Later` carries a `Calendar.DAY_OF_WEEK` int instead of `java.time.DayOfWeek`.
  This runs the same way on every supported Android version, not just below 26; the existing
  timezone-edge-case unit tests were ported to the new types to check it. `NavigationUi`'s one
  `ZoneOffset` (building a fixed-offset `TimeZone` for a head-unit-supplied UTC offset) became a
  plain `SimpleTimeZone`, also unconditionally.

The Xposed host-shims module (`xposed/`) stays at `minSdk 26`: unlike the app, it hooks framework
internals that are no safer to assume down to Android 6 without testing against that framework,
and it isn't released, so there's no user-facing reason to lower it.

**Overriding Shizuku's own `minSdkVersion 24` (owner's decision).** `dev.rikka.shizuku:api`
declares `minSdkVersion 24` in its own manifest, which the manifest merger otherwise refuses
under `minSdk 23`; `AndroidManifest.xml`'s `<uses-sdk tools:overrideLibrary="rikka.shizuku.api" />`
lifts that check. This is safe here because the override only removes a build-time refusal, not a
runtime guarantee, and nothing in AARE calls into Shizuku below API 24 regardless: every call site
is either behind an explicit `SDK_INT` check at or above Shizuku's own floor (Android 12,
`PrivilegedState`'s car audio, launcher, Wi-Fi approval and Bluetooth pairing gates, read through
`Privileged`) or behind `Shizuku.pingBinder()` finding a live
binder — which it never can below API 24, because `ShizukuProvider` (the component that would set
that binder) is declared `android:enabled="@bool/shizuku_provider_enabled"`, false in
`values/bools.xml` and true only from `values-v24/bools.xml`, so it never starts with the app
there. The `AppLauncher`/`ShellBluetooth`/`ShellWifi`/`ShellAudio`/setup-helper `UserServiceArgs`
builders (plain object construction, not a platform call) are either behind the same checks or,
where a caller could reach them without one (`AppLauncher`, used by the root-or-Shizuku standalone-
apps launcher), built lazily so they're never constructed unless a Shizuku bind is actually
attempted.

## Background location, opt-in (#329)

A navigation app hosted by AARE keeps the position with the phone locked only if AARE's
foreground service has the location type. It takes that type from Android 10 on. Since Android 14 a service started from the background
(AARE started by the car's USB or Bluetooth) only gets it when the app may use location all the
time, so AARE declares `ACCESS_BACKGROUND_LOCATION`. Declaring it grants nothing: the user turns it
on from *Location > Navigation with the phone locked*, which opens AARE's app settings (Android 11
and later only allow "Allow all the time" there). Without it nothing changes, and the connection
log says what to turn on when the location type was refused. Tested by a user on a real car with
the same one-line manifest change (#329).
## Driving limits also by speed

The limits (keyboard, long lists, parked-only apps, video) went by the car's driving status alone.
A car that never sends it, or always says "unrestricted", never got them. They now also come on when
the car is moving by its speed (`car/MovingBySpeed.kt`): the wheels' if the car sends it (from
0.5 m/s), else the car's GPS, else the phone's (from 1.5 m/s, as GPS drifts). They stay on for 10 s
after it stops, so the screen doesn't flip in traffic.

- With no speed from anywhere, the car's status decides alone, as before. Assuming "driving" until
  told otherwise was rejected: it would lock the screen of a parked car that tells nothing.
- The phone's GPS is only on while the car gives no speed and the limits aren't on already, and only
  if AARE has the location permission.
- Passenger mode lifts these limits too.

## Launched apps while driving: a rule per app

Each launched phone app has a driving rule, stored by package (`launch/DrivingRules.kt`): parked
only (the default, for every app), audio only, or navigation. "Navigation" is offered only to
navigation apps (the phone screen's `KNOWN_NAVIGATION`, or an app whose category is maps): it shows
the app while driving and makes it the car's navigation app. There is no "allowed" rule for other
apps: a passenger who wants one while driving uses passenger mode (ignore driving), which lifts
every parked-only limit, these rules included, on the driver's responsibility. "Parked only" pauses
the app's media session as well as hiding its screen (before, the card said "paused" while the
sound went on), which is what tells it apart from "audio only". `StandalonePlaybackGuard` pauses
it when driving starts and again each time it starts playing until driving ends (an autoplayed
next track or video), whether or not its screen is open; not for a package that is also a hosted
media app, whose sound is allowed while driving.

## Phone navigation apps launched on the car screen

(From #244.) A launched phone app (root/Shizuku launcher) counts as the car's navigation app when
its driving rule is "navigation", which only navigation apps are offered (above). It then takes
the rail's navigation slot, receives "navigate to" as an `ACTION_VIEW` of the same `geo:` URI hosted
apps get (through the launcher's `view`, which only accepts `geo:`, as the helper starts activities
with shell or root rights), and stays on screen while driving, like the phone screen's navigation
apps. The dashboard's map card doesn't show its map: the launcher has one display per app, owned
by the full-screen view, and moving it between the card and full screen would restart the app and
its route at each switch. The card offers to open it, and shows its directions once it posts them.
No Home/Work shortcuts: AARE has none for hosted navigation apps either.
## Settings export and import

Exports and imports go through an allow-list (`SettingsBackup.ALLOWED`): each setting that may move
between phones, with the `SharedPreferences` type `Settings` reads it with. A setting added later
stays out until someone adds it there on purpose.

Every key `Settings` uses has to be in one of three lists: `ALLOWED`, `BLOCKED`, or
`NOT_BACKED_UP` (this phone's or car's own state, bookkeeping, and anything personal or secret). A
test scans `Settings.kt` and the `settings` package and fails on a key in none of them. Without it, a new setting is silently
left out of backups, and nobody notices until a phone is replaced.

- An import file is not trusted. An entry with an unknown key, a blocked key or another type than
  the allow-list's is skipped (and counted in the "imported" message), never written: an Int where
  Settings calls `getBoolean` would throw `ClassCastException` on every launch, a crash loop the
  user can only leave by clearing the app's data.
- `SettingsBackup.BLOCKED` is never exported or imported, though these are ordinary settings: the
  head unit server and its LAN, LAN-once, localhost and mirror options (network or other-app
  exposure), passenger mode (lifts the driving restrictions), root audio, standalone phone apps
  (root/Shizuku, behind a warning) and their driving rules, the other root or Shizuku options, the
  assistant's links and certificate auto-update (a third-party download). Each must
  be switched on by hand on the phone itself. A test checks the two lists never overlap.
- A file carrying a blocked key (hand-edited, or from a version that exported one) leaves it
  unchanged on import, in particular `hu_server_localhost`, `standalone_apps` and
  `cert_auto_update`; the import message names those keys in one line ("not imported, for
  safety"), apart from the unknown/invalid count, and `Settings.restore` refuses them a second time.
- Device-specific state (instance id, update and certificate caches, the phone's Bluetooth MAC,
  connection history, already-asked permissions) and anything secret (home-automation servers,
  MQTT hosts and users, tokens, passwords) are simply not allowed. Trusted head-unit certificates
  live in a separate preferences file (`PinnedHeadUnits`) and are never read here.
- A "custom" wallpaper is left out on import: the photo itself isn't in the file.
- Each value is tagged with its type rather than stored as a bare JSON value: the exported text has
  no int/long/float distinction of its own, so an untagged `180` wouldn't say which
  `SharedPreferences.Editor.put*` call it came from.
- The file is read and parsed off the main thread, and refused past 1 MB (a real export is a few
  KB). Failures show a fixed message and log only the exception's kind: a JSON error's message
  quotes the file. After an import the settings screen is rebuilt (`key` on a generation counter),
  so no card keeps showing, and on its next tap writing back, a value from before the import.

## Hiding the car screen's bar behind a button (PR #154, 2026-12-10)

An opt-in setting (`Settings.hideBar`, **off by default**) hides the bar (the rail, the dock, the
classic bottom bar) behind a small round button over the content (`HiddenBar.kt`). Pressing it
brings the bar back over the content for 4 s.

- **Not while driving.** The bar only hides with no driving restrictions (parked, or Passenger
  mode, `barHideable`): while driving, home, the voice button and the apps stay one tap away.
  Nothing in the driving rules names the bar, so this is the cautious reading; lifting it is one
  line in `barHideable`.
- **The wait restarts on every touch in the bar, and the bar never hides while the knob's focus
  is in it** (`barHidesAgain`). Brought back with the knob, the focus goes into the bar.
- **The button is a full car touch target** (`LocalCarDimens.touchTarget`, `carClickable`) in its
  own floating knob area, so a knob reaches and presses it. A long press and drag moves it (touch
  only); the place is kept as fractions of the screen and reset when the bar changes side.
- **The setting reaches the car through `CarUiState`** (`hideBar`, `barButtonPosition`, set by
  `CarRuntime.applyScreenSettings`; the drag is saved through `CarActions.moveBarButton`), not by
  reading `Settings` inside the composable.
- **Backed up:** `hide_bar`, `bar_button_x` and `bar_button_y` are cosmetic, so they move with a
  settings file like the other screen settings.

## The car's position on the phone: the providers belong to the process

`car/PhoneLocationFeed.kt` kept the set of test providers it had added per feed, so per session.
When an old session's teardown ran after a newer session's feed had started, its `close()`
removed the providers the newer one fed, and every later fix of that drive was refused: the
phone's apps were back on the phone's own position.

- **`car/PhoneLocationOwner.kt`** (pure, JVM-tested): the providers that are on are kept once for
  the process in an `OwnedSlot`, owned by the feed that added them last. A feed's `stop()` or
  `close()` removes them only while it is that owner; the last owner's removes them as before.
- **With one session at a time nothing changes**: the same calls to the location service, in the
  same order, on the same threads (`PhoneLocationOwnerTest` pins them). Also kept: a new feed
  adds the providers itself at its first fix although the old one has them on, an old session's
  late fixes are still set while both run, and a `stop()` forgets a refusal.
- **A new feed takes over what is on**, also a provider only the old feed could add, so it feeds
  and its end removes every one of them (before, each feed set and removed only what it had added
  itself). A new feed that is refused takes nothing and sets nothing: the old one still removes.
- **One lock for all feeds** (the owner) instead of one per feed: two sessions' threads meet here.
- **`TestProviders`** (add and enable, set a location, remove) is all the model sees of the
  location service. The real one, `LocationManagerProviders`, is a thin wrapper that only runs
  on a device: **not covered by the JVM tests, and the overlap itself is unverified on a car**.
- **The clean-up at service start is unchanged** (`PhoneLocationFeed.recover`): it removes every
  provider once when AARE is the mock location app. It has no marker of its own, unlike the
  full-volume one: removing a provider that is not on is refused and ignored.
- The teardown order of `CarSession` is unchanged.
- **Known gaps**, pinned in `PhoneLocationOwnerTest` (`knownGap...`). The providers go to the
  feed that added them last, which is not always the newest session's:
  - a replaced session that stops sharing and shares again before its teardown takes them back,
    and so does one whose first fix comes after the new session's. Its end then removes them
    although the new session still feeds (the same shape as the full-volume marker's gap);
  - a new session that ends before the old one removes them, and the old one doesn't add them
    again.

  In both the feed left without providers drops its fixes **silently**: before, each one logged
  a refused `setTestProviderLocation`. Closing them (a feed that adds the providers again when
  it finds none on) changes behaviour beyond this fix: to decide.
- Not done here: moving `OwnedSlot` to a neutral package now that it has a third user.

## Split screen: which app can take the second pane

`CarAppConnection.surfaceAvailable` only ever has one surface owner per connection (an onSurfaceDestroyed before a new onSurfaceAvailable), and an app is never in both panes, so two *different* hosted Car App Library apps (two `CarAppConnection`s, two bound services, two surfaces) run side by side without sharing anything.

One app replacing another in the same place (the dock layout, the second pane, the dashboard's map card) is a new screen, keyed by its connection in `CarAppScreen`: a map surface reports to the app it was made for, so it is never kept for the next one. The cluster's map is keyed the same way.

So split screen (`ui/car/CarSplit.kt`, `CarUiState.secondaryAppId`) puts built-in screens and hosted car apps in the second pane (`canOpenBeside`). The phone mirror and a launched phone app stay full screen only. A car app in the second pane gets Back like any other; when it finishes, the other pane's app is left alone on screen (`leftAlone`). The primary pane is unrestricted (today's one-app slot).

Opened by a long-press on a rail app icon ("open beside"), not the launcher grid: the launcher is one screen away from the dashboard, not reachable without leaving the app that's already open, while the rail stays on screen the whole time.

Dragging the divider moves an overlay handle only; the real pane weights (and so a hosted app's map surface size) update once, on release, per the project's rule against resizing a surface on every drag frame.

`screenBack` (a single field for "the screen with its own back stack") became a map keyed by app id (`registerScreenBack`/`unregisterScreenBack`), since split screen can now put two such screens on screen together (e.g. the browser beside messaging) where before only one app was ever visible at a time.

Scoped to the taskbar layout and screens ≥900 dp wide (the brief's number); the dock and classic layouts keep their current one-app behaviour.

An app is never in both panes (`openInPanes`): opening one that is already beside the main app (from the rail, or the phone during a call) moves the focus to its pane instead of opening it a second time in the main pane; any other app takes the main pane and the one beside it stays.

## Knob/D-pad reachability check (issue #320)

Every car-screen control must be reachable, highlighted and usable by a rotary knob or D-pad, not
just by touch: on knob-only head units (most Mazdas, older iDrive, Lexus/Mercedes touchpads) a
control the knob can't reach is unusable. Two had slipped through before this: the dock's tap
targets and the dashboard settings' card rows. Proposed by @JVKeller in #320; approved by the owner.

- **`Modifier.carClickable(shape, onClick)`** (`ui/car/CarFocus.kt`) pairs the existing
  `carFocusHighlight` with the click itself, so the knob-friendly way is also the easy way. Car
  screen clickables (`ui/car`, `media`, `host`) moved over to it.
- **`CarScreenReachabilityCheckTest`** (`app/src/test/java/net/prototux/aare/ui/car/`) is a plain
  text scan of those packages' sources for raw `.clickable`/`.toggleable`/`.selectable`/
  `combinedClickable`, tap/drag gesture detectors, and Material `Slider`/`Switch`/`Checkbox`. No new
  dependency: no Robolectric, no UI test framework. A justified exception goes in its `allowlist`
  with a one-line reason (kept short; migrating to `carClickable` is preferred). The phone UI isn't
  checked.
- **Deferred:** `Modifier.carAdjustable(onStep)`, for a value a gesture changes rather than a tap
  (a seek bar, a drag-to-resize handle) — built when a real case needs it, per the issue. Until
  then those stay allowlisted.
- **`Modifier.carAdjustable(shape, vertical, onStep)`** (`ui/car/CarFocus.kt`), built for the split
  screen divider, its first real case. Select (knob press, D-pad centre) starts adjusting; then
  each knob detent or D-pad press along the control steps the value by one, and select again (or a
  D-pad press across it) stops. A mode rather than always-on, because the knob's turn and the
  D-pad also move the focus: a control that always took them would trap the focus on it. The
  divider steps from rest point to rest point (`stepSplitRatio`) through the same commit as a drag,
  so stepping past two thirds closes that pane like dragging to the edge. The scan accepts a drag
  detector with `.carAdjustable(` in the lines just before it, so the divider left the allowlist.

## Stopping the assistant: the voice button, or a red stop

*Stopping the assistant* (Voice assistant settings) picks how the driver stops it, the steering
wheel's voice key included:
- **The voice button turns into Stop** (default): while the assistant is on (listening, or its bar
  or car-screen view showing), the voice button is red with a stop icon, and a press stops it. The
  bar keeps a plain close button that stops it too.
- **Red stop button, the voice button asks again**: a big red stop on the assistant bar; the voice
  button starts a new request, as before 1.6.0.
- **Red stop button, the voice button stops too**: the red stop, and a second press stops as well.
Stopping closes the assistant opened on the car screen, or closes the bar and takes its app's
microphone away (told through its stop-recording callback), or makes an assistant app open full
screen stop listening. An assistant opened on the phone runs as a session with its own bar, stopped
the same ways (see "Phone assistants: a session like a car app's").

Stopping the assistant bar (its big red stop button, the back key, or the voice button again) sends
back to the assistant first, while its app is still started (hiding the bar stops it): Lapin takes
back as "stop" and ends listening, thinking or speaking. The car's microphone is then taken back
too, for an app that doesn't. The bar closing by itself after an answer doesn't send back, so a
reply still being spoken isn't cut.

## Root car audio: music and navigation voice apart, through one su helper

With root alone (the normal APK, no Magisk module, no Shizuku app), car audio used to be the
phone's whole output, navigation voice mixed into the music. Now the root helper registers the
same audio policy as the Shizuku path, so music and navigation voice go to their own car channels.

- **Where the policy is registered:** in the su helper (`SuAudioMain mux`), which first drops from
  root to the shell uid (`dropRootToShell`), then calls `ShellAudioService.openPolicy`: the very
  code the Shizuku process runs (`startPolicy` now wraps it). Root itself would pass the
  MODIFY_AUDIO_ROUTING check, but the policy's recorder is a remote-submix one, which needs
  CAPTURE_AUDIO_OUTPUT on the recording uid: root doesn't hold it, the shell does.
- **One helper, one stdout, framed** (`SuAudioWire`): music and navigation voice start at
  different times, each with its own rate and channels (the guidance channel is often 16 kHz
  mono), and either can stop and start again. So the helper takes commands on stdin
  (`policy <id> <rate> <channels> <usages>`, `stop <id>`) and sends frames on stdout
  (`[id: 1 byte][length: 4 bytes, big-endian][payload]`; id 0 is control text: `started`,
  `failed <reason>`, `ended`). Rejected: one su process per channel (no framing, but two root
  grants, toasts and app_process instances per connection, and the two would need their own
  coordination for the fallback); two named pipes or unix sockets (paths or SELinux labels to get
  right between an app and a root process, for nothing a framed pipe can't do).
- **No stream holds up the other:** AARE's reader thread puts each stream's PCM in its own ring
  (`PcmRing`, one second), which drops its oldest sound, in whole sample frames, rather than block.
- **No orphan root process:** end of stdin (AARE closed it, or died) stops every stream and ends the
  helper; so does any failed write to AARE, as before. AARE closes the helper's stdin first when
  the last stream stops, since killing the su process alone may not reach the helper.
- **A main Looper, prepared, not looped:** `SuAudioMain.main` calls `Looper.prepareMainLooper()`
  first, as scrcpy's server does: the system context (`ActivityThread.systemMain`) creates a Handler
  on the calling thread, and a bare app_process main thread has no Looper (every root session
  failed with "Can't create handler inside thread ..."; Shizuku's process has one). It isn't
  looped: the helper's callbacks go to its own policy HandlerThread, so the stdin loop stays on
  the main thread with its exit paths unchanged.
- **Fallback:** a refused policy comes back as `failed <reason>`, written to the connection log
  ("root audio routing refused (…)"); the method is then marked failed for the session and AARE
  uses today's whole-output capture through su (`SuSource`, unchanged), as the Shizuku policy
  path falls back to Shizuku's whole output.
- **Shizuku and the privileged install don't change:** the new method (`ROOT_POLICY`) comes after
  both, and only when Shizuku isn't running.

## Touchscreen calibration

For head units whose touches still land in the wrong place after the automatic mapping
(`TouchMapper`), *Display > Touchscreen calibration* lets the user measure the car: set the
visible area from the phone (an L marks each corner on the car screen), touch 4 targets, then a
centre target to confirm. The 4 raw touch-downs give a least-squares affine map from raw panel
coordinates to the frame, which covers a wrong range or offset, swapped or mirrored axes and a
slight tilt.

Design choices:
- **The phone drives every step.** The car's touches can't be trusted before calibrating, so from
  the visible-area step on they go to the tool only, never to the car UI hidden under it.
- **Parked only.** It can't be started while the driving restrictions are on, and a run in progress
  ends with nothing saved when they come on (`CarRuntime.onDrivingRestricted`).
- **Nothing is kept without a confirming touch.** The new map must put the centre tap on the
  centre target within 15 s; a miss, a timeout, a cancel or a video restart keeps the mapping in use
  before. A tap that doesn't fit the other 3 is asked again.
- **Saved per head unit.** In `KnownHeadUnits`, by the head unit's key (`carKey()`, like its "Car
  quirks" choices), not its display name, which two cars can share; forgetting the car forgets it.
  The map and the margins are fractions of the frame, not pixels, so it holds at any resolution.
- **Part of the layout.** `layoutOf()` applies its visible area and `showLayout()` gives the map to
  `TouchMapper`, so a UI config update from the car keeps it, and saving or resetting lays the
  projection out again in place, with no new encoder.
- **It wins over the automatic mapping and `vehicles.json` margins.** It is what the user measured
  on that car; *Reset to the car's values* removes it.

## Wireless: a head unit that restarts its setup while the phone dials it

A wireless adapter that reset mid-drive rejoined, announced a new AAP server, then, while the phone
was still dialling it (and timing out), sent a new WifiVersionRequest over Bluetooth: it had started
its setup over. AARE ignored it ("during the session") and spent its three TCP attempts on the old
port, every time.

- **Only before the TCP connection is up:** `WirelessBootstrap.hold` treats a new WifiVersionRequest,
  or a WifiStartRequest for another port, as a restart only until the connector calls
  `sessionConnected()`. From then on both are ignored, as before. A head unit that never sends a
  second request sees no change on the wire.
- **End the attempt, redial at once:** the bootstrap fails with `setupRestarted` ("the head unit
  restarted its wireless setup"), the connector closes the TCP attempt under way, and
  `ProjectionService` dials again at once (two such redials per connection), so the new attempt
  reads the new server from a fresh handshake. Rejected: answering the new request on the same
  RFCOMM link, which would mean running the negotiation a second time inside `hold`; a fresh
  attempt reuses the tested path.
- **No race with the connect:** `sessionConnected()` and the restart check share a lock; a connect
  that completes after a restart is dropped, not used against the old setup.

## Car audio overhaul: capture methods and their settings (plan)

Owner's decisions, 2026-11-24. The car audio screen guesses which capture method runs (its own copy
of the fallback order, `AudioSettings` in `ui/AudioScreen.kt`), never shows a fallback or a failure,
puts root and Shizuku in one row, and counts root only after a tap on that row (`root_audio`), a flag
the app launcher reads too (#396). Reports (#128, #159, #325) show users can't tell which method runs,
or why another doesn't.

**Methods, in the automatic order.** Names say how each works; what the user gets is shown apart.
1. *Audio routing (root)*: the audio policy, registered by the root helper.
2. *Audio routing (Shizuku)*: the same policy, registered by the Shizuku helper.
3. *Output recording*: the phone's whole output, through root or Shizuku, for phones that refuse the
   policy. Navigation voice and music are mixed together, notification sounds come too.
4. *Screen capture*: the user's screen-capture authorization; music only.

Root now comes before Shizuku (owner's choice): a phone with both moves from the Shizuku helper to
the root one, to note in the release. Shizuku methods are only tried when Shizuku is installed and
running. Nothing changes on the wire.

- **The root helper hands AARE a binder**, the same `IShellAudio` the Shizuku helper offers, as
  `LaunchMain` already does for the launcher. It replaces the stdin/stdout framing (`SuAudioWire`) of
  "Root car audio" above; the helper still drops to the shell uid. One code path for root and
  Shizuku, so the car microphone for phone apps works on root too. The handover must reach AARE
  only: check it against `LaunchMain`'s. Rejected: extending the framing with a way back for the
  microphone and its callbacks, a second protocol to keep in step with the Shizuku one.
- **Root is one app-wide permission.** AARE looks for `su` without running it; "Root found: tap to
  allow" runs it once; a visible switch replaces the hidden `root_audio`, and the launcher and every
  other root user read it. Migration: `root_audio` on means allowed.
- **Magisk module (privileged install): deprecated** in the 1.6.0 notes, removed in the next release,
  and not shown on the new screen. Removing it breaks existing setups, so that release is 2.0.0
  (owner).
- **Xposed plays no part in audio**: audioserver checks the permission natively (see "Xposed
  host-shims module").
- **Forcing a method**: *Automatic* by default; a forced method never falls back. The selector
  carries a warning instead of a label.
- **The screen shows the session's state, not its own guess**: `CarSession` publishes each method's
  result (in use, backup, failed with the reason, needs setup, not available).
- **Refusals are remembered per phone**: which method the phone refused at the last drive. Before a
  drive the screen says "expected" and counts it; AARE still tries that method first, in case it was
  a one-off.
- **Screen capture is only offered when nothing else can work**, so nobody grants a right AARE won't
  use. If it becomes the only way during a drive, the car says to open AARE on the phone, where
  Android's dialog appears.
- **No links that push other apps** (no "Get Shizuku"): requirements are only stated. "Open
  Shizuku" stays for a Shizuku that is installed but stopped.
- **Defaults**: full volume to the car on for new installs only (existing ones keep theirs, so no one
  gets much louder sound at the first drive after an update); the car microphone for phone apps on
  when root or Shizuku works, where the user never set it.

**The screen.** A status card: *Audio working*, *Music and navigation apart* (a neutral "partly"
mark for output recording, red only when navigation voice is missing), *Phone speaker quiet*, then
the active method. Below it the method selector, *Tried in this order* (names and one status word),
*Why not the others?* (folded: requirement tags, the reason, the action), *What the methods are*
(folded, one plain line each), then the car microphone and sound settings.

**Order of work**, one PR each:
1. Extraction, no behaviour change: one capture-method registry holding the order and each method's
   result (today `CaptureMethods.best`, `CarSession.startAudio` and the screen each have a copy), a
   focus controller out of `CarSession`, the hidden-API policy code shared by `AudioPolicyCapture`
   and `ShellMicInjector`, one microphone lease for `MicRouter` and `MicTakeover`. Tests for
   `CarAudioOut` and the order.
2. The root helper over a binder; the car microphone for phone apps on root; root as an app-wide
   permission (with its migration).
3. Root before Shizuku, the published per-method state, remembered refusals, forcing.
4. The new screen, the car's screen-capture notice and the new defaults; translations before the
   release tag.
5. The Magisk module removed: tools, release workflow, README.

## F-Droid groundwork: no built-in certificate, an update-check switch

Owner's decisions, 2026-11-24, ahead of a possible F-Droid submission (discussion #169).

- **The built-in phone certificate is gone.** Release builds carried a self-signed certificate from
  the `AARE_PHONE_CERT` / `AARE_PHONE_KEY` secrets, kept for a vendor or CA to sign one day. It was
  never signed, head units that accept it accept the generated one too, and a secret baked into
  the APK rules out building it from source alone (F-Droid) or reproducibly. It can come back if a
  signed certificate ever exists. A car that last worked with it is offered the next certificate.
- **`-Paare.updateCheck=false`** builds without the GitHub release check (`BuildConfig.UPDATE_CHECK`)
  and without its settings section, for stores that update the app themselves. A Gradle property,
  not a product flavour, so CI, the test commands and the release workflow stay as they are.
- **The certificate download stays** for now: the owner will ask F-Droid whether they accept it.

## F-Droid: store listing in the repository, the version in the build file

Owner's decisions, 2026-11-24: AARE is ready to be submitted (the owner consents to anyone doing
it), the certificate download stays (nothing in F-Droid's rules forbids it), and the repository
carries what F-Droid reads. See [fdroid.md](fdroid.md).

- **Store listing** under `fastlane/metadata/android/en-US/`, from the README; a changelog per
  version code from now on.
- **The released version lives in `app/build.gradle.kts`**, raised in each release commit: F-Droid
  builds the tag from source and reads it there, while the release workflow passed it as
  `-PversionName`/`-PversionCode` only (the file said 1.0.0). The workflow still passes them, and
  now refuses a tag the file doesn't match. Rejected: computing the version from the tag in
  F-Droid's recipe (a second formula to keep in step, in someone else's repository).

## Root helpers hand their binder back behind a one-time token

Owner's decision, 2026-11-24 (option A of three). A root helper (`su` + `app_process`) can't pass a
live binder over a pipe, so it broadcasts it to AARE. That receiver has to be exported (the helper
is another uid), and it checked nothing: any installed app could hand AARE a binder of its own
during the connection window, and get the car screen's surface and touches (the launcher), or the
car's microphone and the sound sent to the car (the audio helper, once it hands a binder too).

- **`RootHandover`**: each start makes a random 256-bit token and writes it to the helper's stdin;
  the helper puts it in its broadcast, and AARE drops any broadcast without it (compared in constant
  time). Only AARE and the helper see it: not on the command line, not in the root manager's log.
- **The helper ends with its stdin** (AARE closes it, or dies), so no root process outlives AARE;
  killing the su process alone may not reach it.
- Rejected: a callback through which AARE checks the helper's uid (`Binder.getCallingUid`): no
  shared secret, but another round trip and more code at every start; a permission on the receiver:
  depends on how each root manager runs su, which can't be tested here.

The audio overhaul's step "share the policy reflection, one microphone lease" (1d) was dropped:
`MicTakeover` (when phone apps' recordings open and close the car's microphone) and `MicRouter`
(who shares the one car microphone) aren't duplicates, and the two policy builders share about 15
lines of reflection that only run on a device, where no test reaches them.

## Screens that rename their Wi-Fi each time (`changingWifi`)

Some aftermarket screens give their access point a new name on every connection and start their
setup over when the phone hasn't joined within about 16 s. Android's join dialog scans once when
asked and then only every 10 s, so it kept missing them. The `changingWifi` quirk (a built-in,
opt-in rule for screens that report themselves as Google "Linux Sink", and a *Car quirks* row)
handles them; **nothing changes for any other car**:

- **Wait for the network in a scan** before asking Android for it (up to 10 s), so the dialog's
  first scan finds it. Skipped at once without the precise location permission or with Location
  off (`scanUnusable`): a scan shows nothing then, and the wait would only use up the screen's time.
- **Retry longer** (9 times instead of 2) while the screen is still connected over Bluetooth, and
  count "nothing took the Bluetooth connection" as not ready yet (`wirelessCarNotReady`,
  `wirelessRetryBudget`).
- **Identity by the wireless address, for these screens only** (`identityKey`). They announce no
  Bluetooth address, so who they are was never kept and the quirk could not apply before their
  next session. Every other car is still kept only by the address it announces, because the
  wireless address can be an adapter passing a head unit's identity through.
- **Stop reconnecting once the screen is switched off.** These screens keep Bluetooth up while
  they're on, so during a reconnect series a Bluetooth drop also cancels the attempt under way, and
  no attempt starts while the screen has no Bluetooth link (`reconnectEndsWithoutBluetooth`, using
  `WirelessConnector.connectedOrUnknown`; when Android won't say, the link counts as up). Other cars and adapters are reconnected as before.
- Rejected (from the first version of the pull request): a 15 s Bluetooth timeout and ending a
  reconnect on any Bluetooth drop for every car; both could break adapters that work today.

## Car audio: what follows a capture's end, decided in one tested place

A step of the capture refactor. It first changed nothing; since then a capture that died after it
worked is started again before the next method is tried (below).

- **The capture says how it ended:** `CarAudioOut.Ended`, `REFUSED_AT_START` (the source's `start()`
  failed) or `DIED` (it started, then a read ended it). A `stop()` during either reports nothing, as
  before.
- **`CaptureRecovery.decide` is pure** and returns what the session does next, plus whether the
  failure is kept as the phone's refusal. `CaptureRecoveryTest` holds the whole table; a change of
  behaviour is an edit of that table.
- **A refusal** (`REFUSED_AT_START`) gives what every end gave before: the next method (the other
  channel too for `CaptureOrder.FAILURE_MOVES_BOTH`) and a remembered refusal.
- **A method that died after it worked is started again:** its helper died (Shizuku's or root's
  restarted, the audio server did), and a new one usually works, while the next method down often
  doesn't right then (the mixed "Shizuku or root" method was refused its recorder after the Shizuku
  helper died, so the car went silent). The car sees the stream stop and start, as on a step down.
  - **Limits** (`CaptureRestartLimiter`, one per method, pure with an injected clock): 3 restarts in
    any 60 s, after 0.5 s, 1 s and 2 s. Past that the method is left as before: the next method,
    and the refusal remembered.
  - **Not held against the method:** such a death is neither added to the session's failed methods
    nor stored in `Settings.captureRefusals`; the exhausted limit is both.
  - **A forced method** restarts the same way. Past the limit it is `GiveUp`: left with no other to
    take, so the driver gets the notice a refused forced method gives. Never another method.
  - **One restart per method:** the split methods run both channels on one helper, so both report
    `DIED`. The second report while a restart waits is `Wait`: its channel joins that restart. The
    restart then starts the channels that ended and, for `FAILURE_MOVES_BOTH`, the other one too,
    as a step down does. Teardown drops the waiting restart.
  - The restart starts "what's best now" (`startAudio`), which is the same method unless it was
    refused or lost what it needs during the wait. A consent change during the wait leaves the
    waiting channel to the restart, and takes over a waiting screen-capture restart itself.
  - **During the wait** (2 s at most) the channel has no stream. One that something else started
    meanwhile (a new offer from the car, the video player giving the channel back) is not started
    a second time; a method refused meanwhile takes its waiting channels to the next method at
    once. The car audio screen keeps showing the method (no flicker to "none"), and a session that
    ends then still pauses the music.
  - **Known limits of these numbers:**
    - A restart whose start is refused (the new helper isn't up after the delay) is a refusal like
      any other: next method, remembered. The 1 s and 2 s delays are only reached when the
      restarted capture starts and dies again. Whether the helper is always back within 0.5 s is
      **to confirm on a phone**; if not, the table edit is "a refused restart attempt is a restart
      candidate while the limiter allows".
    - A method that dies less often than three times a minute never fills the window: it is
      restarted for the whole session (a short gap each time) and never left.
- **`hadWorked`** is "the source's `start()` succeeded in this session", from `onStarted`: the pump
  has no first-sound signal, and a capture of a silent phone reads silence, not nothing. It is kept
  per method, not per channel (a split method that started on the media channel has worked for a
  refusal on the guidance channel too), and for the whole session, a withdrawn capture consent
  included. "Had worked before this attempt" or "gave sound" would need a new signal.
- **`DIED` implies `hadWorked`** (the capture that died had started, and `onStarted` reaches the
  main thread first), so in the session every `DIED` is a restart candidate and `hadWorked` decides
  nothing there. That is accepted: a source that starts and dies at once, every time, costs three
  short restarts (3.5 s) before the step down, where it cost none. The table's `DIED` rows without
  `hadWorked` keep the function total and step down at once.
- **The car microphone for phone apps is bound again too** after its helper died, while the
  setting or a phone assistant's session still wants it (it stayed off for the session before).
  It has no capture method, so it has its own pure decision, `CarMicRecovery.decide` (bind again,
  or stay off), and its own `CaptureRestartLimiter` with the same numbers: 3 in any 60 s, after
  0.5 s, 1 s and 2 s, then off as before. `CarMicRebinder` holds the one waiting rebind on
  `CarMicForApps`' own thread; `CarMicRecoveryTest` covers both.
  - The rebind is a plain bind: the helper's lease replaces the dead helper, and the mic injection
    is installed again. A phone app that was recording through the car loses the car's mic at the
    death, as before; what records after the rebind gets it again.
  - Turning the feature off drops the waiting rebind, and so does the session's end. Asking for
    it again while a rebind waits (a phone assistant's session starting or ending does) leaves the
    rebind its delay: a bind before it would find no helper yet, and nothing would try again.
    After it gave up, asking again binds at once, as before. Nothing changes while the helper
    lives, and there is no setting.
  - A helper that is already dead when its death watch is set counts as a death (it showed
    "ready" and stayed silent for the session before).
  - A rebind that fails (the new helper isn't up after the delay, or the policy is refused) leaves
    it off, like a first bind that fails: only a death after a bind that worked is a candidate,
    as for a capture. Whether 0.5 s is always enough is **to confirm on a phone**.
- Not covered: AARE's voice engine and the video player's stream have no capture method, so their
  ends don't go through `decide`.

## Root car audio over the helper's binder

Replaces the stdin/stdout framing (`SuAudioWire`, `SuAudio`, `SuSource`) of "Root car audio: music
and navigation voice apart, through one su helper" above; the rest of it (dropping to the shell uid,
the prepared Looper, falling back to the whole output) holds. Owner's decision for the overhaul.

- **One helper, the same binder as Shizuku's:** `SuAudioMain` drops to the shell uid and serves
  `ShellAudioService` itself, handed back through `RootHandover`. `RootAudio` and `ShellAudio` (the
  Shizuku one) are both an `AudioHelper`, and the captures (`PolicySource`, `OutputSource`) take
  either: root and Shizuku run the same code, so the car microphone for phone apps can use root too.
- **Why a capture was refused** still reaches the connection log: `IShellAudio.lastFailure()`
  (the root cause of the system's refusal), which the framing used to carry.
- **The helper stops with the last capture** (its stdin closes) and with AARE; a capture of a helper
  that died and was started again doesn't release the new one.
- Rejected: extending the framing with a way back for the microphone and its callbacks, a second
  protocol to keep in step with the Shizuku one.

## The car audio page (proposal D)

Built as decided in "Car audio overhaul" above, from `CaptureStatus.report()`: a status card (audio
working, music and navigation apart, phone speaker quiet, the active method), the method selector
under a warning, the methods in the order tried with one word each, then "Why not the others?" and
"What the methods are", folded. The system-app method shows only where AARE is one. Screen capture's
authorization is offered only when no other method can work.

- **Forced, and refused at the last drive:** the card expects no sound (red, "none (forced)"): a forced
  method never falls back, and it was refused last time. AARE still tries it at the next drive.
- **Defaults** (`Settings.settleDefaults`, once, before anything else writes a setting): full volume to
  the car on for a new install, unchanged for an update; the car microphone for phone apps on unless
  the user turned it off.
- **The car's notice** when only screen capture is left and it isn't authorized: open AARE on the
  phone, where Android asks.

## A USB head unit's serial that changes at each connection

A trusted certificate is kept under the accessory strings the head unit reports (`UsbPeerKey`):
maker, model and serial. Some head units send a Java array reference as their serial (`[B@1a2b3c`),
new at each connection, so they asked for *Trust* every time (#452).

- **Such a serial is left out of the key;** every other serial is kept, so no car trusted today
  loses its trust.
- Safe because the key only says where to look: a new certificate under a known key still needs
  the user's *Trust*.
- Rejected: dropping the serial for every car (two cars of the same make and model would then share
  one key, for no gain on cars whose serial is stable).

## Slow USB head units: a longer wait before giving up

A head unit opens the conversation with its version request. A Mazda 6 took up to 25 s to send it
over USB, and AARE had already given up after 15 s.

- **45 s over USB, still 15 s on every other link:** the head unit server's LAN listener and the
  wireless retries are built around the short wait.
- The wait doesn't outlive the cable: unplugging ends the read, and with it the session. A head unit
  that attaches again replaces a session it never answered (`replacesSession`).
- After a dropped link the head unit has 30 s to come back (was 10 s), five times in a row (was three).
- The count starts afresh only after a session that got as far as the head unit's list of services:
  a long wait alone isn't a link that worked, and would retry for ever.

## The notification's Stop becomes Disconnect during a drive; the capture consent outlives it

Screen capture is the only car-audio method without root or Shizuku, and Android asks for its consent
on the phone each time the service that holds it starts. Before this, the notification's Stop ended the
drive and released the consent with the service, so the next drive asked again, on a phone that is
usually out of reach by then. This changes it for everyone, not only for people who turn the new
options on:

- **While connected, the action is Disconnect** (`ProjectionService.disconnect()`): it ends the drive
  and stops reconnecting, like Stop did, but keeps the service while it holds the consent. Without a
  consent the service goes away as before.
- **Between drives, Stop** releases the consent and ends the service, as before. The waiting
  notification uses its own channel at minimum importance (no status bar icon), and Android still
  lists the service under Active apps, where it can be stopped too.
- **The cost of waiting is next to nothing:** no wakelock and no capture outside a session; only the
  service and its notification.

## Videos: cleartext allowed in the manifest, the browser still blocks it; media3 for the player

- **Cleartext is allowed app-wide** (`res/xml/network_security_config.xml`, system CAs only). Jellyfin
  defaults to https://, but many home servers only speak http://, and a network security config
  can't limit cleartext to an address the user types in. So the manifest allows it, and AARE's own
  code decides: Jellyfin goes to plain http:// only when the user turned on "allow plain http on my
  home network" for that server and the address is on the home network (`HomeNetwork`, checked
  before every connection and every redirect hop, playback included).
- **The car Browser blocks plain http:// pages itself** (`BrowserScreen`, in its `WebViewClient`):
  the manifest no longer does it for the Browser, and a page from the open internet over http is
  never loaded.
- **Redirects carry the sign-in only on the same server:** API calls and playback
  (`SameHostHttpDataSource`) follow a redirect only to the same host, and never from https down to
  http.
- **media3 ExoPlayer (+ HLS) is the new dependency** for the car's video player: local files and
  Jellyfin, including the server's HLS re-encodes. It's AndroidX's player, already used through
  `media3-session` for the media controls, so it adds no new vendor. Android's `MediaPlayer` gives
  no access to its decoded sound, which `CarVideoPlayer` taps to send to the car's media channel.
- **A video left for another app stops**, keeping its place, unless *Keep videos playing in a small
  window* is on (`video_small_window`, off by default): the window can cover part of the map, so it has
  to be chosen. The dashboard's Video card is put there by hand, so it takes the video either way
  (`placeAfterLeaving`); leaving the dashboard then stops it.

## One privileged state for Shizuku and root

`privileged/Privileged` is the one place that knows what AARE may do with elevated rights now:
Shizuku (its binder answers, version 11+, and it allows AARE) and root (allowed by the user, an su
binary found), with a named gate for each feature that uses them (`PrivilegedState`: car audio,
the Shizuku audio helper, the car mic for phone apps, the app launcher, the location switch, the
Wi-Fi approval, Bluetooth pairing, the setup grants).

- **Code about to use a helper reads it now** (`Privileged.now`), as each feature did before with
  its own copy of the Shizuku check. **Screens collect `Privileged.state`** (`rememberPrivileged`),
  which Shizuku's binder-received, binder-dead and permission-result listeners keep current while
  a screen watches it, and `Root.ask`/`forbid` and every resume refresh. So the location, standalone
  apps and assistant options follow Shizuku being granted or revoked without leaving the screen.
- **The gates are the ones the features had, unchanged.** Some look stricter than needed (the
  launcher, location switch, Wi-Fi approval and Bluetooth pairing share car audio's Android 12+
  gate; the car mic's root path needs 12+ where its Shizuku path needs 10+). Loosening one is a
  behaviour change of its own, not part of this.
- The gate logic is pure (`PrivilegedState.read` with injected answers) and tested on the JVM.
- The listeners are added only from API 24, Shizuku's own floor (see the `minSdk 23` section above).

This is step 1 of 6 of a refactor of the privileged helpers, each its own pull request:
1. this shared state;
2. one helper-binding layer (Shizuku and root) with timeouts and binder-death handling;
3. process hygiene (commands that time out, drained output);
4. hardening;
5. fixed commands, including the phone-location bridge (#424) and the assistant's voice session;
6. a registry of permissions and capabilities (each one's check, gate and fix).

**Step 2: one helper-binding layer.** `privileged/HelperBinding` is how every privileged helper is
bound: a small state machine (idle, binding, bound, dead, released) over a `HelperTransport`, either
`ShizukuHelper` (a user service: its args, its own connection, the remove flag the caller chooses) or
`RootHelper` (the su handover). Both watch the helper's binder for death. The audio helpers (shared,
reference-counted), the setup grant, the Wi-Fi approval, Bluetooth pairing and the app launcher all
use it, each keeping its own wait (8 s launcher and setup, 5 s audio, Wi-Fi and Bluetooth), process
name and remove flag (the Shizuku audio helper still stays up after its last user).

- **An answer after release is ignored, and its helper ended.** Only the audio helper guarded this
  before. The launcher also reconnects after a release or a death (its single-use latch made a second
  connect return with no helper), and connecting while connected no longer starts a second root helper.
- **A helper's death reaches its caller**, never after a release (removing a helper kills it on
  purpose): the standalone app screen shows that the app stopped (the existing placeholder) until a
  new surface starts it again, the assistant bar opens the assistant on the phone as for a failed
  start, a Bluetooth pairing is left to Android's dialog, and the audio helpers log it (their captures
  already failed over through the closed pipes).
- **The assistant bar has its own launcher helper** (key `assistant`; the location switch keeps
  `location`): sharing the launched app's made `startAssistant`, which stops the helper's display
  first, close that app's display.
- **No fallback from Shizuku to root**: a failed Shizuku bind still gives up. Adding one is a
  behaviour change left for later.
- AIDL files and transaction ids are unchanged. The state machine is tested on the JVM with a fake
  transport (late answer, timeout, death, double release).

**Step 3: process hygiene, and root that stops working.** `privileged/runFixed` runs a fixed command
without a shell, reads its output on a thread of its own while it runs, kills it at the timeout
(asked to end, then forced) and keeps only the start of the output. Plain JVM, so the app and the
helper processes share it, and it is tested with real commands of the build host.

- **The timeouts now fire.** Root.ask (10 s, the root manager's prompt included) and the setup helper
  (15 s) read to the end before their timed wait, so a hung command blocked them for ever; the
  display wake-up had no timeout and now has 5 s. The location switch (10 s) and the Wi-Fi approval
  (5 s) keep theirs. A root helper's stdout is drained as well as its stderr.
- **A root refused by su is unavailable until asked again.** When su refuses AARE (Root.ask gets a
  clear no, or a root helper ends with su's denial or su can't be run), `Privileged` marks root
  refused for this run: `PrivilegedState.rootRefused`, and every root gate reads `rootUsable`. So the
  Shizuku paths take over, the car audio screen offers to allow root again, and the root card shows
  it off and refused. Asking again (the card, the audio screen) or AARE's next start checks su again;
  the stored setting doesn't change. A prompt left unanswered, or a helper that fails otherwise, is
  not a refusal.
- **The mixed car audio method ("Shizuku or root") records with Shizuku** when root is refused or
  root's own method already failed in the session (`CaptureOrder.mixedHelper`, tested): before, it
  took root whenever the setting was on, and a drive with su refusing lost its sound once Shizuku's
  own method died.
- **A Wi-Fi approval left on by a killed run** is tried back at five starts at most, then the note is
  dropped (logged once): the next join ends with "no" anyway.

**Step 4: hardening.** A second lock on each helper, for a binder that leaks (only AARE receives
them: Shizuku hands them over, the root broadcast goes to AARE's package). AARE's own calls are
unchanged.

- **Only AARE's uid is served.** Each helper's Stub checks every call in `onTransact`
  (`privileged/HelperCaller`, pure and tested) and answers any other uid with a SecurityException.
  The helper learns AARE's uid when it starts: from the Context Shizuku builds for AARE's package and
  user, or, for the root helpers, from the package AARE gives them (the package manager; without it
  the helper hands nothing back). The framework's own calls (interface name, ping, dump) are open,
  and teardown is also open to the helper's own uid: Shizuku's server, which runs as that uid, sends
  it when AARE removes a helper.
- **No input without a display.** The launcher dropped nothing: a touch or key with no virtual
  display went to the phone's own screen. It is now dropped, logged once until the next display.
- **Only what AARE sends** (`privileged/HelperInput`, tested): installed packages of the usual name
  form for start, the assistant and view; real key codes; one finger's down, move, up or cancel,
  kept on the display (a drag leaving the car's view goes on along its edge); for the audio policy,
  only the media and guidance usages (`CaptureMethods`), never a call's; PCM of 8 to 192 kHz, mono or
  stereo.
- **The su command line quotes every word** (`RootHandover.command`, tested with hostile strings run
  through `sh`).
- **Left for the owner to decide:** the root launcher (`LaunchMain`) still runs as uid 0, unlike the
  audio helper, which starts again as the shell. Dropping it may change which display flags and
  input injection Android allows it, and needs testing on phones first.

**Step 5: fixed commands.** `privileged/PrivilegedCommand` is every command a helper runs, each a
fixed argv (no shell; the only input a package name `HelperInput` accepted), tested on the JVM: the
location switch, the display wake-up, and two new calls of the launcher's helper (the only one over
both Shizuku and root), `startLocationBridge` (16) and `showVoiceSession` (17), ids 9 to 14 left
unused. AARE calls the new ones on a helper of their own (`AppLauncher.command`, key `command`):
bound, called, released, one at a time, never a helper that hosts a display.

- **The assistant from the background.** `showVoiceSession(pkg)` accepts an installed package with a
  voice command or an assist activity (ChatGPT has only the latter). If it is the active voice interaction service's package, it runs
  `cmd voiceinteraction show` (its session, as the assistant gesture shows it); otherwise, or when
  that fails, `am start -a android.intent.action.VOICE_COMMAND -p <pkg> -f 0x10000000 --display 0`
  (or `ASSIST`). Without the display Android opens it where the last touch was, over the map. Run by the
  shell or root, both open while AARE is in the background, where AARE's own start is dropped. The
  voice button uses it for an assistant opened on the phone when the launcher's gate allows; else
  AARE opens it itself as before, and the car screen says to open AARE once on the phone when AARE
  isn't in the foreground (Android would drop the start). Not verified: whether the shell may run
  `cmd voiceinteraction show` on every Android version (the fallback covers it).

**Step 6: one registry of permissions and capabilities.** `permissions/Capability` lists every
right AARE checks before it uses it: the setup's runtime permissions, notification access, Do Not
Disturb access, the touch service, mock location, background location, the screen-capture consent,
a companion car, Shizuku, root and the privileged audio. Each has its check (`granted`), the Android
versions where it exists (`appliesOn`), the screen that grants it (`fixIntent`, AARE's app settings
as the fallback) and whether the Shizuku setup grants it (only the runtime permissions and
notification access, with its existing commands). Behaviour unchanged.

- **One copy of each check.** Notification access was written four times, the touch service checked
  in the settings while the mirror asked the running service: screens and features now ask the
  registry. Where a feature needs the service running now (the bound notification listener, the
  connected touch service), it still asks the service's `instance`: running, not only allowed.
- **The "Finish setting up" card** (`permissions/SetupChecklist`, tested) keeps its rows and their
  order: the Shizuku shortcut, the runtime permissions, notification access, the car audio.
- **Checked before trying:** the phone location feed checks it is the mock location app before it
  adds its providers, and Bluetooth pairing checks BLUETOOTH_CONNECT before it starts the bond.
  Same outcome, without the exception.

The refactor's six steps are done. Left for the owner to decide: loosening the Android 12+ gates
the launcher, location switch, location bridge, Wi-Fi approval and Bluetooth pairing share with car
audio; whether the root launcher (`LaunchMain`) stops running as uid 0; whether the card also lists
the rights asked for on feature screens (DND, the touch service, mock and background location, a
companion car); Shizuku grants for mock location (appops) and Do Not Disturb.

## Location for car apps: a bridge service Shizuku or root starts (#424)

When AARE's foreground service starts from the background (the car's Bluetooth or USB, the phone in
a pocket), Android gives it no while-in-use location, and car apps bound with
BIND_INCLUDE_CAPABILITIES inherit nothing: their map has no position until AARE is opened. A location
foreground service started by the shell or root does get the capability, for AARE's whole process,
and the car apps inherit it (tested in a car with Shizuku in #424). So at each session's start
ProjectionService has the launcher's helper run
`am start-foreground-service -n <AARE's package>/net.prototux.aare.service.LocationBridgeService`.

- **Exported, behind INTERACT_ACROSS_USERS_FULL.** The shell (Shizuku) can only start an exported
  service. Only the system, the shell and root hold that permission (as for the ShizukuProvider);
  root could start it unexported, but Shizuku can't, and one entry serves both.
- **No one-time token.** The service reads nothing of its intent and returns nothing. During a drive
  it runs in the foreground with the location type; without a session it stops at once, never with
  that type. So whoever starts it can only give AARE, during a drive, the capability it should have
  then. A token would guard nothing more, and the shell, root and the system can already do far more.
- **A fixed command.** The command is built in the helper with the package the helper was built
  with (BuildConfig), not one AARE sends.
- **Its lifecycle.** Started with startForegroundService, it calls startForeground before anything
  else (stopping first would crash AARE): the location type during a session, otherwise, or if
  Android refuses it, the connected-device type, only to keep that promise, and stops. It stops
  itself when ProjectionService's state goes unconnected (the session's end, or the service's
  destruction), and dies with the process. ProjectionService never stops it: a stop that arrived
  between the shell's start and the bridge's startForeground would crash AARE.
- **One notification.** The bridge shows ProjectionService's own notification: same id and channel,
  same content. Android keeps a foreground notification that another foreground service of the app
  still uses, so there is exactly one AARE notification: when the bridge stops first (the usual
  case: at the session's end) ProjectionService's stays; if ProjectionService stops first, the
  notification stays until the bridge stops a moment later, then goes. A minimal silent channel was
  rejected: a foreground service's notification is always listed, so it would be a second one.
- **When.** At each session's start, when the setting is on, `PrivilegedState.locationBridge` (the
  launcher's gate) allows it and AARE has a location permission (Android refuses the type without
  one: `bridgeStart`, tested). Whether AARE already has the capability isn't checked: a second
  start changes nothing. One log line says it started, or why not.
- **On by default** (Settings > Location > Location for car apps): it only acts where the user
  already allowed Shizuku or root. A plain boolean, so it is in the settings backup.

## Phone assistants: a session like a car app's

Owner's decision: when the voice button opens a phone assistant (no car app: Google, Gemini,
Dicio...), AARE runs it as a session, for that session only and without changing the opt-in
settings: the music pauses while it listens and speaks and plays on after, it hears the car's
microphone, and the car screen shows a small bar with a stop. It works while driving (it's voice);
nothing of the phone's screen is shown. `host/PhoneAssistantController.kt`, `PhoneAssistantSession.kt`.

- **The music: audio focus, as a voice reply does.** AARE holds transient exclusive focus with the
  assistant usage from just before the assistant opens to the session's end. Media apps pause on
  the transient loss and play on when it is given back, and what the driver paused by voice ("stop
  the music") stays paused, since the app itself was paused. The assistant's own focus requests (to
  speak) go over AARE's and come back to it, so they aren't fought. Rejected: pausing and playing
  the media session (the car-side pattern of *Pause while recording*): it would play again music the
  assistant was asked to stop. Not covered: an assistant that takes permanent focus makes the music
  app drop it for good, as it would without AARE. *Pause while recording*, if on, waits for the
  session's end before playing on. Focus refused (a call): the assistant still runs.
- **The microphone: the session's time window.** The car's microphone for phone apps
  (`CarMicForApps`) is turned on for the session when Shizuku or root allows it, even with *Car
  microphone for phone apps* off, and back to the setting at its end. Not only the assistant's uid:
  the injection matches capture presets, and a uid-matched recorder mix is a new helper interface no
  phone here could test; during a session any voice recording hears the car, which is the assistant
  in practice. No voice-session message to the car, as for phone apps (see "Car microphone for phone
  apps"); to revisit if a car only sends its mic during one.
- **The end** (`PhoneAssistantSession`, pure, JVM-tested), from AARE's own view of the phone's
  audio (no privilege: recordings without uids, and only the streams that play): the assistant's
  recording (voice sources of `PhoneAppsMic`, Android 7+) and its voice (the assistant usage, or
  speech that isn't navigation or a call, Android 8+; counted once it has listened, so a podcast
  fading out doesn't count). It ends 1.5 s after its voice and recording stop; after listening with
  no answer yet, 6 s (the answer is looked up); 30 s with nothing from the start (it never opened,
  or Android 6, which reports neither); 2 min in all; on Stop; when the car goes (`CarRuntime.stop`).
  A new press with *the voice button asks again* starts the session again, keeping focus and mic.
- **The bar** sits where the assistant bar does: the assistant's name, Listening / Speaking / On the
  phone, and the assistant bar's stop (a car-screen control at the full touch target, the knob
  reaches it; red per *Stopping the assistant*). Stop, Back and the voice button (per that setting)
  end the session and ask the assistant to close: `hideVoiceSession` (launcher helper, call 18) runs
  `cmd voiceinteraction hide` only when the package AARE names is installed and the active voice
  interaction service, so it never closes another assistant's session. The music then waits for it
  up to 3 s, so it doesn't play over the last words. An assistant opened by its voice command
  activity can't be closed so: only AARE's side ends. The notice "it opened on the phone" is gone:
  the bar says so; a failed open still gives its notice, and ends the session at once.
- Not verified on a phone: that the shell may run `cmd voiceinteraction hide` on every Android
  version, and which usage each assistant speaks with (Google's uses the assistant usage).

## Software H.264 encoder: an opt-in, with the default encoder as fallback

Some head units play the phone's default (hardware) H.264 stream as a slideshow, while the phone's
software encoder plays smoothly on them (reported on a Pixel with a factory Nissan unit). Under
**Force H.264**, the setting **Software H.264 encoder** (`software_h264_encoder`, off by default)
encodes the car's video in software:

- **Picked from what the phone lists** (`VideoEncoder.softwareH264Encoder`): `c2.android.avc.encoder`
  first (Android 10 and later), then `OMX.google.h264.encoder` (older releases). No name is forced.
- **Video never breaks over it:** with no software encoder, or if it refuses every configuration
  or fails to start, the encoder is started exactly as with the setting off. The diagnostic log
  says which encoder ran and why the default was used.
- **Off: unchanged.** With the setting off (or the stream not H.264) the encoder path is main's.
- **In the settings backup**: a car-side workaround, not phone-specific or secret.
- Costs more CPU and battery than the hardware encoder; it is a workaround for one kind of car,
  not a default.

## The car always gets a codec config before the first frame

The rule lives in `video/CodecConfigGate` (pure, `CodecConfigGateTest`), one per encoder instance,
so the cluster's encoder gets it through `VideoEncoder` too. Follow-up to #553.

- **An encoder that emits its config buffer first is left alone**: same calls, same order, same
  thread.
- **For one that emits none** (H.264 and H.265) the gate supplies it: from the parameter sets in
  front of a key frame's first slice, or else from the encoder's output format (`csd-0`, `csd-1`),
  which also covers `videoHeadersOnce` and a first frame that is not a key frame. The output
  format's config is used only when it holds every parameter set with start codes; otherwise the
  gate keeps looking at key frames.
- **With neither**, the frame goes out as before and the log says so once; later key frames are
  still tried. The frame itself is never changed.
- **A config buffer that arrives after the gate supplied one** is sent unless it is byte-identical
  to the supplied one. Every identical copy is skipped, not only the first, until the encoder
  sends a different config; from then on all of them pass. The comparison is on bytes: the same
  parameter sets with another start code length count as different and are sent, as before.
- VP9 and AV1 pass through untouched.
- The log lines go where the encoder's other lines go (`SessionAapLog`: logcat, and the in-app
  log with the verbose protocol log on).

## A session that ends late leaves the newer session's state

A car session's teardown runs a moment after the session is let go (after its goodbye to the car),
on the main thread. When the service replaces a session, or is destroyed and started again, a new
session can already be running by then, and the old teardown reset state the new one had set: the
capture status of the car audio page, the notification sink (no more message banners for that
drive) and the full-volume marker (no repair after a kill).

- **One helper, `car/OwnedSlot.kt`** (pure, JVM-tested): a value with the owner that set it last,
  `clear(owner)` does nothing unless that owner still holds it. The owner is the `CarSession`,
  compared by identity, as `CarData.reset(owner)` and `ObdReader.stop(owner)` already do.
- **Capture status**: `CaptureStatus.publish(owner) { change }` and `clear(owner)`; the screen
  reads `live` as before. A session's first change starts from an empty state instead of the
  previous session's (with one session at a time that state was already empty).
- **Notification sink**: the session keeps its sink in a field and clears `sink` and `removed`
  only while `sink` is still that one (as for `CarPlayerAudio.listener`).
- **Full-volume marker** (`car/FullVolumeMarker.kt`): the session whose captures set
  `carAudioFullVolumeLeft` holds it. An ending session clears the setting as before, also when it
  only repaired or never captured, except while a newer session holds it. The setting stays the
  only thing that survives a kill: the repair at the next capture is unchanged.
- **The media hub needs no guard on destroy**: after `release()` its playback is null and it has
  no target, so the late teardown's pause-if-feeding-the-car does nothing (read, not changed).
  The hub belongs to the service, so on the replace path it is not released: see "Not covered".
- `OwnedSlot` has no lock of its own (its two users call it under theirs) and lives in `car`,
  which `audio/CaptureStatus.kt` now depends on. Accepted for this step; a neutral package is
  worth it once the phone location feed uses the helper too.
- The order of the teardown is unchanged. Rejected: a list of closing sessions, and waiting for
  the teardown in `onDestroy` (the goodbye can take seconds; the service must not block on it).
- Not covered: "the last one to set it owns it" still fails for an old session that sets again.
  A session only knows it ended in its teardown (`closed`), so between the service letting it go
  and that teardown it can still act, and its teardown then clears what the new session had set.
  Behaviour there is as before this step. A session that knows it was let go is the fix, in a
  later step; no extra `closed` check helps (every caller already returns on `closed`).
  - Capture status: any publish by the old session (a capture restart or a failure) takes the
    status over. The new session's next change then starts from an empty state (its earlier
    failures are not shown, and `active` is empty until it publishes a method again), and the
    old teardown clears the page if it comes first.
  - Full-volume marker: an old capture restart takes the marker, and the old teardown clears the
    setting while the new session records at full volume (no repair after a kill). Two JVM tests
    named `knownGap...` pin this and the capture status case.
  - Notification sink: an old session that only reaches "running" after the new one overwrites
    its sink, and the old teardown clears it: no message banners for that drive.
  - Music: on the replace path the old teardown still pauses the player when the old session was
    feeding it to the car, also when the new session already plays it there.
  - The phone location feed is a later step.
- Not verified on a phone: the two-session order is only covered by the helpers' JVM tests. The
  sink guard and the two marker call sites in `CarSession` are compiled, not tested.

## App quirks: one table, bounded by version

Every per-app workaround is a list in `AppQuirks`, each entry a package and the versionCodes it
covers ("package:min:max", an empty bound open-ended). The template quirks (own action countdowns,
a new map header title as a new screen, the map sized once per session) and the surface taken
from a hidden app are lists there too, with the packages and bounds they had; `TemplateQuirks`
only holds their rules. A workaround for an app's bug ends by giving its entry an upper bound when
the app is fixed, not by a code change; none has one yet. An empty lower bound is 0, and a
versionCode can be negative on older systems, so the entries of a rule that never looked at the
version (the map sized once, the samples' map header) start at the lowest value instead.

What an unreadable version means is the rule's choice, not the list's. Most quirks are off then
(`matches`). The map sized once is on (`matchesOrUnreadable`): leaving such an app alone would
leave its map at the old size, and restarting one that didn't need it only costs its screens.
It reads the version the app catalog saw (it is asked at every surface), the map header rule a
fresh one, once per connection: with an upper bound, an app updated past it is still restarted
until the catalog is built again.
An app is restarted for its map's size at most until its process has had 40 sessions (`AppSessionCount`). Each session
leaves a display open in the app, the library never closes it, and Android refuses an app its 51st: OsmAnd then crashed in
the middle of a drive. Past 40 the map keeps its size, until the app's process is a new one.
A session restarted for a quirk writes one line to the diagnostics log, with the package and the
quirk's name, so a report shows which workaround ran.

Whether an app is a navigation app is still decided where it was (five places): those aren't
workarounds for particular apps and weren't moved here.

## Car apps: answers of an ended session are dropped

A car app answers the host's calls later, on its own time (oneway done-callbacks), and its binder's
death is reported later still. `CarAppConnection` took whatever arrived for the session running at
that moment, so after a restart (a new map size, "Try again") the previous session could act on the
new one: a late failure failed the new connect, a late handshake success after the 10 s wait ran a
second `onAppCreate`, and the old binder's death ended the new session.

- **A token per session** (`host/ReplyGate.kt`, pure, JVM-tested): `connect()` opens the gate,
  `cleanup()` closes it. `call()` and the death recipient keep the token they started under and do
  nothing once it is stale (a stale failure still gets its logcat line); the recipient is unlinked
  first thing in `cleanup()`, where the gate closes. Answers of the running session are handled as
  before, on the same threads.
- The latch of the surface wait counts down for a stale answer as well: the app did let go.
- The connect timeout keeps its own counter (`connectSeq`): it has to tell attempts apart, and it
  ends one with `fail()`, which closes the gate.
- **A failed start and a stopped app write one line to the connection log**: the package and a
  reason in AARE's words (no answer, not bound, refused, the API level, the call that failed with
  the exception's class). Never the exception's text or a stack trace: they are the app's and may
  hold anything, and the log is posted with reports.
- Rejected: one sequence number for both the timeout and the answers. `connectSeq` only moves on a
  new connect, so an answer between `cleanup()` and the next connect would still pass.
- Not covered: `onServiceDisconnected` and `onBindingDied` carry no token; they rely on the unbind
  before every new connect. Not verified on a phone.

## Car apps: what a session is told, as pure rules

`CarAppConnection` decided what to tell a hosted app and told it in the same lines: the order of
the lifecycle and surface calls could only be checked on a phone. The decisions are now functions
in `host/CarAppSessionRules.kt` (pure, JVM-tested in `CarAppSessionRulesTest`, written from the
connection's behaviour before it was rewired) that return the steps in order; the connection asks,
then runs them. The calls to the app, their order and their thread (main) are unchanged.

- **Shown or hidden** (`visibilityCalls`): shown is start, resume, then the surface it holds;
  hidden is pause, stop, with "surface gone" first for an app listed in
  `AppQuirks.SURFACE_GONE_WHEN_HIDDEN`, once per surface.
- **A surface arrives** (`surfaceCalls`): another owner's surface is released first; the same
  owner's at another size is destroyed before the new one is sent; a hidden app already told its
  surface is gone keeps the new one until it is shown, and no destroy goes out for the old one; the
  resize check is scheduled for apps that size their map once, at every surface.
- **A new map size** (`resizeRestart`): a new session only when the app is ready and the size
  differs from its session's first.
- **A new configuration** (`configurationDue`): only to an app that is up, and only when something in
  it changed. Before its session exists an app answers one with a failure, which ends the start;
  what changed while it started (the car's day signal) goes out when it is ready.
- **The app died** (`afterDeath`): ignored when idle or failed; on screen, three reconnects, after
  1, 2 and 3 s, then given up; the count starts afresh after 60 s up; off screen nothing is counted.
- The connection keeps its state, its threading and its host binders, and the checks that need a
  live object (is there a surface callback to call). A step that only changes state (`KEEP_NEW`,
  `HOLD_UNTIL_SHOWN`) is in the list because its place among the calls matters.
- Rejected: a full state machine for the session. The four decisions don't share enough state to
  pay for one, and the handshake and the reply gate already have their own.
- Not covered: the tests check the steps the rules return, not that the connection runs them; that
  part is a `when` per step, compiled, not tested. `setVisible`'s own choice (connect again when
  opened after a stop) stays in the connection. Not verified on a phone.
- Left for a later step: `MapSizedOnceTest` and `RetriesAfterCrashTest` still test
  `mapNeedsNewSession` and `retriesAfterCrash`, which now live in `CarAppSessionRules.kt`; they
  were left untouched here and can be folded into `CarAppSessionRulesTest`.

## Car apps: the configuration follows the slot

A hosted app was told two sizes that disagreed: its map surface and visible area were its slot's
(full screen beside the bar, a split pane, the dashboard's map card), its configuration
(`screenWidthDp`, `screenHeightDp`, orientation) the car screen's whole content area, never updated
when the slot changed. An app that places things by its configuration put them outside the card.

- **The slot's size, from its layout** (`CarAppConnection.setSlot`, called by `CarAppScreen`): the
  configuration is the slot's from then on, before the slot's surface comes, and again when the app
  moves to another slot. An app not drawn yet (or only in the assistant bar) has the whole area.
- **Created with the whole area, then told its slot.** The library makes the app's display once, from
  the configuration the app is created with, and its display metrics stay those for the session.
  The first slot is often the dashboard's card: created with that one, an app that reads the metrics
  would stay card-sized full screen, which works today.
- Rejected: a new session for each slot, as for the apps that size their map once: it loses the
  app's screens and its route.
- Not changed: the cluster's session is still told the main screen's size.
- Not verified on a phone or in a car: which apps place things by the configuration. An app that
  reads its display metrics instead is helped by neither this nor what was there before.

## One lease for the shared audio helper, Shizuku or root

The Shizuku and root audio helpers were shared by two hand-written counters in `PcmSources.kt` with
different rules. They are now two configurations of `privileged/HelperLease` (JVM-tested with the
fake transport of `HelperBindingTest`), which is the root one's rule: the first `acquire` binds, the
last `release` unbinds, and a binding that is dead or released is let go and replaced at the next
`acquire`, whatever its users still hold. `release(service)` counts only for the helper the current
binding handed out, so the service is the generation token.

- **What changes, Shizuku only:** after its helper died, the next capture binds a new one even
  while the guidance stream or the car microphone hasn't released the old one yet (it got null at
  once before, until every user had gone), and those users' late releases no longer count against
  the new helper. The rebind is bounded by the same 5 s wait; the helper is still left running
  (`remove = false`). The price: if that rebind hangs, each attempt made while the old users still
  hold costs its thread the 5 s (it cost nothing before); for the car microphone that is its own
  handler thread, so a stop asked meanwhile waits behind it.
- **Root, two details differ from its own old code:** a helper counts as gone when its binding saw
  the death, not when `isBinderAlive` says so (the same event, a moment later); and the lock is no
  longer held during the start, so a second capture that asks while the first one's `su` start is
  running waits for that same start and fails with it, instead of making a second attempt of its
  own after it. Rejected: holding the lock through the bind for both (a release on the main thread
  would wait behind a 5 s Shizuku bind), and a retry by the waiters (a Shizuku waiter would bind
  again straight after a timeout, and wait twice).
- **Root, three smaller ones, accepted:** the "may root audio run" check is read before the lock,
  not under it. The line "the root helper could not be started" is now written once per capture
  that got no helper, so also for each one that waited on a failed start, and for a helper that
  started and died (or was replaced) before it could be handed out.
- **Root's wait is 12 s.** Root answers before its bind returns, so the lease's wait only bounds a
  capture that joins while another one starts the helper. 12 s covers the whole start (the process,
  the handover's own 8 s, its end), so a joiner waits for it, as it did behind the old lock.
- Not verified on a phone: the Shizuku rebind after a real helper death.

## Wireless connect: what follows a failed attempt is one pure rule

The catch block of `connectWireless` decided inline what to do after a failed attempt. The rules
are now `transport/wireless/WirelessRetry` (pure, JVM-tested): `classify` reads the failure once,
`next` returns the step, and the service only runs it. Nothing changes in what the driver or the
log sees.

- **The rules, in order:** an adapter's quick first try is redialled at once and counts for
  nothing; a head unit that restarted its setup is redialled at once, twice per series, then falls
  through to the next rule; a car that isn't ready yet waits 3 s, 7 s, then 20 s each time, up to the
  budget; a link that failed (below) waits 3, 7 and 20 s; anything else ends the series, with the VPN text when a VPN was in the way and the raw
  reason otherwise. With a session already there, nothing is retried.
- **Kept as they were:** `quickTry` is read on the thrown exception only, the other flags anywhere
  in its causes. The budget (a Bluetooth check for `changingWifi` screens) is asked only once the
  two redials are ruled out, and then even when the series ends; the session is looked at only by
  the rule that needs it. Both are passed as functions for that reason. A reconnect
  (`retryWhenNotReady = false`) keeps the two immediate redials and only loses the waits.
- **The first wait is short.** In two days of a Ford F-150 Lightning's connection log (SYNC 4, 16 starts) five hung up
  Bluetooth once, 3 to 11 s after it came up, and took the next try each time; that came after a fixed 10 s. There is
  one more try now, after 3 s. The two from before follow 10 and 30 s on, so a car that needs that long (the Mach-E, #74) sees
  them as it did.
- **A join that failed says more in the log.** Android gives no reason, but the time tells: a network that wasn't found is
  given up on after the whole 40 s, one that turned the phone away mostly after 3 to 11.
- **Rejected: always waiting only 3 s in a reconnect series** once the car's server has refused. It would spend the five
  attempts in a fraction of the time, and lose a car that takes longer to come back.
- **A failed link is tried again too, three times:** nothing took the Bluetooth connection, the phone didn't
  get onto the car's Wi-Fi, or the car's server took no connection. One such failure used to end the
  automatic connection, e.g. with a car whose Wi-Fi comes up late. Only while the car is connected over
  Bluetooth, out of the same count as the "not ready" waits (so the two never add up), and not in a
  reconnect series, which has its own five attempts. A failed join only where Android can't have shown
  its dialog (a companion access point, Shizuku, Android 9 and older): the driver may have declined it,
  and would be asked again each time. Not with the phone's Wi-Fi off, unusable credentials or a VPN in
  the way: waiting doesn't help there.
- **Stays in the service:** the pre-checks, the one connector per series, the counters, the status
  and log lines, the wait itself and the look at the session after it, and the reconnect job with
  its own budget (`WirelessReconnect`).
- `wirelessCarNotReady` and the retry counts are in `service/WirelessConnection.kt`, next to what uses them.

## Now playing visualizer: a tap on what the car plays, parked only

- **The bars read the PCM AARE sends to the car's media channel** (`CarAudioOut` → `PcmTap`), not a
  capture of its own: they follow what the car actually plays, whatever the capture method, AARE's
  own players included. No new permission, and nothing more is captured.
- **The tap costs nothing while nobody listens:** one volatile null check per chunk. A visual on
  screen copies each accepted chunk into a small ring; guidance is never tapped.
- **Off by default**, and each place is switched on its own (now playing, full screen, the
  dashboard's media card). With them off, the screens are as before.
- **The dashboard's media card keeps its buttons** unless *Hide the media card's buttons* is on
  (`media_card_buttons_sink`, off by default): a hidden button takes two taps, which has to be chosen.
- **Nothing moves while driving** (`ui.drivingRestricted`): now playing shows the plain player with
  its controls always there and the usual top bar, the media card has no bars, and the tap is let
  go. The full screen is parked or passenger mode only. The animated player buttons (the island,
  which folds the transport buttons away after a few seconds) only exist with the visual on, so a
  driver never needs two taps to pause.
- **After a voice input the full screen comes back** (within 30 s, music playing, the same screen):
  the voice button, the assistant or a car app on the car's mic close it so it doesn't cover them.
- Rejected: Android's `Visualizer` effect on the phone's output. It sees what the phone plays,
  not what goes to the car (AARE's own players, a capture with the phone muted).

## Car audio: a silent car's capture is planned again when the phone's means change

A car that connected before Shizuku started, before root was granted, or with "Car audio" off
stayed silent until the next connection: the capture was only planned when the car set up its
audio channels (and when the screen-capture consent changed).

- **`CaptureReplan.decide` is pure** (`CaptureReplanTest` holds the cases): it says whether to
  start the capture, and which of the session's failed methods get another try.
- **Three events, no timer:** `Privileged.state` changing (the session watches it for the drive),
  the screen-capture consent (`onCaptureConsentChanged`, which already started the media stream
  and is left as it was), and the "Car audio" and forced-method settings
  (`Settings.CAR_AUDIO_KEY`, `Settings.CAPTURE_METHOD_KEY`). Teardown removes each. The consent
  doesn't go through `CaptureReplan`: its hook only notes the consent in the rule's snapshot, so a
  screen capture that failed after it isn't taken for news by the next event.
- **The session watches `Privileged` for the whole drive** (`Privileged.watch`): Shizuku's
  listeners stay registered and `Privileged.state` stays current with no screen open. Only screens
  read it otherwise.
- **Only a silent media channel is started:** no stream on it, no restart waiting for it, and not
  the video player's (also when the player's own stream failed: that stays silent, as before). A
  restart waiting for a split method counts too: it starts the other channel again. A running stream is never swapped for a better method mid-drive, and its
  failed methods are left alone too. With a split method the navigation channel follows, as at
  connection.
- **Switching "Car audio" off mid-drive doesn't stop the capture** (owner): as before, it applies
  at the next connection. Only the start direction was added.
- **A failed method stays excluded** unless something it needs arrived since it failed (Shizuku
  absent then present; for the mixed method, root or Shizuku): the same phone would refuse it the
  same way. Forcing a method that failed in this session doesn't bring it back either.
  Accepted: nothing bounds this per drive. A Shizuku or root that comes and goes gives its method
  one more try each time it comes back (an event each time, never a timer), and each failure is
  recorded as usual.
- **Nothing to plan is silent:** no notice and no log line; one log line when a capture starts,
  saying what changed. "Car audio" switched on with no method at all therefore shows no notice
  mid-drive (the car audio page says what is missing).

## Navigation voice without root: AARE as the phone's voice engine

Android lets a normal app capture media, game and "unknown" sounds, never navigation guidance, so
without root or Shizuku a navigation app's prompts can't reach the car's guidance channel. Many
navigation apps (CoMaps, Organic Maps, OsmAnd...) don't play prompts themselves: they hand the text
to the phone's chosen voice engine. AARE can be that engine.

- **`CarTtsService` speaks through the user's real engine** (`DelegateEngine`, the best installed
  one or the one chosen in AARE), with `synthesizeToFile`: the only public way to get an engine's
  audio instead of having it play. With a car connected, the prompt goes to the car's guidance
  channel (`CarVoice`) and nothing plays on the phone; without one it plays on the phone, as any
  engine's would. It needs no permission: the user picks AARE in the phone's voice settings.
- **A shorter close-after-silence, for this source only** (`CarAudioOut.VOICE_ENGINE_SILENCE_MS`,
  800 ms instead of 3 s): the engine sends finished prompts, so the car's own sound can come back
  soon after one ends, and 800 ms still covers the pause between two sentences. Captured navigation
  voice (root, Shizuku, screen capture) keeps 3 s: it can't tell a prompt's end from a pause.
- **Off by itself when not chosen:** until the user selects AARE as the voice engine, nothing changes;
  `Settings.carVoice` turns the car side off without changing the phone's engine.

## Calls to the car: off by default (owner, 2026-12-10)

Moving a call to the car's hands-free link as soon as Android lists it (#525) changes where calls go on
every car, so it is an opt-in switch (*Move calls to the car*) until reporters confirm it. The
connection log names the call device by kind only: a car's or a headset's Bluetooth name is often a
person's name.

## Video watch: asking for the focus again and redrawing a quiet screen, as one pure model

`CarSession` decided two things inside timer callbacks: how often to ask the car again for a video
focus it didn't answer, and when to redraw a projected screen whose encoder went quiet. Both are
now `car/VideoWatch` (pure, JVM-tested); the session keeps the timers and does what it returns.
Nothing changes in what the car, the driver or the log sees.

- **The rules:** 3 s after the video's start, and after each ask, the car is asked again while it
  has said nothing about the focus, 3 times; the next check gives up, once. Every 500 ms, a
  projected screen with no frame for more than 1 s is redrawn, at every check until a frame comes;
  only the first redraw of a stall is logged.
- **Kept as they were:** the stall count starts again when the projection is shown and at each
  focus answer (the encoder is paused on the car's own screen). A stall isn't ended by the car
  taking its screen back, only by a frame, so it isn't logged twice. Times are passed in, as in
  `FocusRetry`: the frame time is written from the encoder's thread, the rest is the main thread.
- **Two differences, neither one visible:** the stall check now reads the frame time after the
  focus instead of before it, so a frame landing in between saves one redraw. The model gives up
  only once per video start; the session never posted a check after a give-up, so it never
  repeated one either.
- **Stays in the session:** the timers, the requests to the channel, the redraw, and what follows a
  give-up: the channel starts the video anyway for a car with `startVideoOnFocus`, and its answer
  picks the log line. `StartFocusAsk` (`askProjectionSeconds`) is not folded in: it is already a
  tested model with its own clock (`uptimeMillis`) and its own timer.
- **Not here:** telling the driver, and doing more than a redraw about a stall, are later steps.
  The driver's message is for the session to pick from the result (it needs translated strings),
  not another log line in the model; counting redraws of one stall would be new state in the model.
- **Telling the driver (S7b):** when the asks go unanswered, the phone's status (notification and
  home screen) says the car hasn't shown AARE and to switch to the car's own screen and back, which
  is what brings the picture on such cars. Only the car's own "projected" answer puts "Projecting
  to" back: a start made without an answer (`startVideoOnFocus`) doesn't, as the car may still show
  its own screen. Phone side only, nothing on the wire.

## Knob areas: turns stay inside an area once the car has tilted

A rotary knob used to walk every focusable item on the car screen in layout order, so getting from
the rail to a card's button took many detents. The screen is now cut into **areas** (`rotaryArea`:
the rail, each dashboard card, the dock, the bottom bar, the call strip, a banner, a keyboard):

- **A tilt (D-pad direction) moves to the next area that way**, landing on its first item; a
  keyboard keeps moving key to key. Only on a car that has sent a knob turn this session
  (`CarFocusVisibility.rotary`): a D-pad without a knob keeps moving item to item as before.
- **A turn moves within the area and loops at its ends** (`rotaryWrap`), but only once the car has
  sent both a turn and a tilt (`CarFocusVisibility.tilt`). A knob that only turns and presses has
  no other way out of an area, so its turns keep walking the whole screen, as before.
- **A tilt is remembered**, so turns loop from the first one in the next sessions, without tilting
  the knob again after every connection: per head unit with its touch calibration
  (`KnownHeadUnits.tilts`, forgotten with the car), and for the Bluetooth knob with its pairing
  (`Settings.bleKnobTilts`, forgotten with the knob). The Bluetooth knob's counts from its first event, not
  when the session starts: the knob may be off, and the car's own may only turn. The keys a car
  says it has aren't used: that a car names the D-pad doesn't tell that its knob tilts. A direction
  the user gave another action (*Car buttons*) isn't a tilt: it doesn't move the focus.
- **Every car gets the areas as focus groups**, D-pad-only ones too: the order a D-pad or a turn
  walks items in may differ where it used to cross an area's edge midway. Nothing else changes for
  them.
- **A banner on a knob car** stays while the knob is on it and for 15 s instead of 8 s (reaching it
  takes a tilt and a turn). Other cars keep 8 s.
- Rejected: Compose's own focus-exit veto to keep turns in an area. A vetoed move counts as a
  failed one, and Compose then wraps around the whole screen.

## Knob cursor: a pointer on touch-only screens, once the car has turned and tilted

The phone's mirror, a hosted phone app and a web page only take touches: there is nothing in them
for the knob's focus to land on, so a car driven by a knob could not use them. On those screens a
**cursor** (`CursorPane`, `CarCursor`) now stands in for the finger:

- **Tilting moves it** (a nudge, then faster while held), **pressing taps or holds under it**,
  **turning scrolls** (a short swipe per detent). Tilting against the pane's edge moves the focus
  on that way, out of the pane, as a D-pad press would from any other element.
- **Only once the car has sent both a knob turn and a tilt** (`CarFocusVisibility.cursor`, which is
  `rotary && tilt`, the same flags as the knob areas). A knob that only turns and presses can't
  move a cursor, so its turns keep walking the focus through and out of the pane, as before; touch
  screens and D-pads without a knob never see the cursor either.
- **Its touches go only into the car screen's own view**, as the head unit's touches do: nothing is
  injected into the phone's system, and the screen under it needs no touch handling of its own.
  The keys reach the cursor (`CarCursors.onKey`, in `ProjectionDisplay`) before the page under it
  can take them; the dashboard editor's knob capture still comes first.
- **Bounded:** a held tilt stops after 8 s (a lost release must not leave it running), knob detents
  queued for scrolling are capped at 3 and one swipe at 70 % of the pane's height, and losing the
  focus or the pane cancels any touch still down.
- Not driven in a car yet: built against the head unit's input reports, not tried on a car whose
  knob tilts.

## Play with no player running

Play, on the card or the wheel, went to the player that is loaded, or else to the one whose page was opened. At the start of a drive there is neither: Android had ended YouTube Music's
process an hour before, and the press did nothing until the app was opened. Now it starts the app the card names (`PlayerStart`), which takes one or two seconds. AARE's
connection to the app's media service is what lets it play from the background. An app that turns AARE's media browser away, as YouTube Music does, has no such connection: it gets a
press of play for it alone, as a headset sends, and AARE holds its media service for ten seconds around it (`MediaConnection.startPlayer`).

Only the driver's own press does that (the car's keys, the card, the voice tool's "play": `MediaHub.playPausePressed`), never what AARE plays again by itself after a call, a prompt or a
recording. The app can take up to ten seconds to answer, so it is asked again then whether the music is still wanted: not once the driver paused, the car took the sound, a microphone
opened, another app plays or was picked, a call is on, or the drive ended (`MediaHub.forgetPress`).

The car's own play key (`KEYCODE_MEDIA_PLAY`) starts no app with nothing loaded, as before: some cars send it by themselves.

## Media: one app plays at a time; talking apps and the car's mic pause it only if chosen

Three rules for what the phone plays while connected (`othersToPause` and `talkOver` in
`media/DefaultMediaHub.kt`, `onMicStateChanged` in `car/MusicPauses.kt`):

- **One app plays at a time, always.** When a media app (one with a media browser, the kind that can
  be picked) starts playing, the others still playing are paused. Android's audio focus should do
  this, but some OEMs keep apps' focus apart and some apps ignore transient losses, so two players
  ended up mixed in the car. An app without a media browser starting doesn't count: it can't be
  started again from AARE, so pausing the music for it for good would lose the music.
- **An app talking pauses the music: opt-in, "Pause while an app talks", off by default.** An app
  with a playing session but no media browser starting is "talking" (an app reading aloud, an
  assistant answering, but also a video app or a navigation app with a session). The media apps
  playing pause, and play again 2 s after it stops (a voice can drop its player between sentences).
  If the talking went on for more than 5 minutes it was a video or the like, and the music stays
  paused. A media app starting meanwhile drops the plan: the user chose what plays now. Off by
  default because a video or navigation app with a session pauses the music too.
- **A car app on the car's mic pauses the music: opt-in, "Pause while the car's mic listens", off
  by default.** Not every car takes the audio for a voice session, so music played on under an
  assistant listening. It plays on 3 s after the mic closes (an assistant's answer starts about
  1.5 s after). Apart from "Pause while an app records", which is for the phone's own apps on the
  phone's mic.

## A press on play that the player loses

After six hours without playing YouTube Music took the press, got its last song back and stayed paused. Only the driver's second press, 3.8 s later, made it play: one of 16 presses that
day. A player that took the press now is asked once more after 1.5 s, unless it plays, loads, says what is wrong or was paused meanwhile (`PlayPress`). Play is no toggle, so one that
was about to start isn't stopped by it.

Only the driver's own presses are made again (the car's keys, the card, the now-playing screen, the voice tool's "play": `MediaHub.playPausePressed`), never what AARE plays again by itself after
a call, a prompt or a recording. A press no longer counts once the car takes the sound, a microphone opens, another app is picked or the drive ends (`MediaHub.forgetPress`), and
right before the second try nothing else may play and no call be on. What AARE can't see is a pause made on the phone or a headset while the player says "paused" all along.

## Bluetooth knob protocol (PR #460)

Knobs for head units without one speak a small protocol of AARE's own, version 1, documented in
`docs/ble-knob.md` so that other firmware can follow it: service
`4e179f0f-476c-44d7-befb-715f5bb30b9d`, one notify characteristic
`c8afb5f6-c58b-4469-9810-add7b2990256`, 4-byte packets (`01 kk kk kk` key down, `03 kk kk kk`
key up, a 24-bit little-endian key code; `02 dd 00 00` a turn of `dd` signed detents). Not HID: a
HID knob would also type into the phone's own apps.
Key codes are Android's, plus the car's own keys past 65535, so a knob's keys go through the same
path and remapping as the car's (`car_keys_seen`, *Car buttons*); other codes are dropped, a turn
moves at most 10 detents, and unknown packet kinds are dropped, which leaves room for a version 2.
AARE takes events only from a bonded knob and only over an encrypted link, checked
with `BluetoothDevice.getEncryptionStatus()` from Android 16 QPR1 (API 36.1), public, and before
that `isEncrypted()` (a system API, called by reflection; if it can't be called the events are
dropped, and the log says so once): Android doesn't encrypt a link to a bonded LE device unless the device asks,
so a device that copies the knob's address would otherwise get its keys through. The template
firmware asks for encryption as the phone connects and sends nothing before. See `knob/`.

## Car audio: a phone that pauses AARE at an unlock

Samsung phones pause every app that isn't on screen for about a second while they animate an unlock,
an app launch, an unfold or the notification shade (`dumpsys activity mars history`, "OLAF"). AARE is
paused with them, a foreground service included, so the car's sound skips. Apps playing sound are
spared: while the car gets sound, AARE plays near-silence of its own (`UnlockFreezeGuard`).

- **For as long as the car gets sound**, not in pulses: a 1 s pulse every 2 minutes left AARE paused
  45 s after one.
- **A car quirk, `keepAwakeSound`**: Automatic is on for Samsung phones only, the only ones known to
  do this. It is the phone's quirk, not the car's, but the page has the choice it needs: On lets the
  owner of another phone try it, and Off is there if it ever gets in the way.
- **The connection log says when AARE stood still** (`PauseWatch`), on any phone and whatever the quirk
  says: a paused app logs nothing about it, and such a skip looked like a stalled Wi-Fi link. A very
  busy phone can cause one too, so the line names both.
- **AARE's own sound stays in the capture** (no `excludeUid`), near-silence included: a web page open
  on the car's screen plays as AARE. The near-silence is below the level that opens or holds a stream.
- Rejected: asking users to exempt AARE from battery optimisation. The pauses came with AARE's battery
  use set to Unrestricted too.

## Music that starts again too soon on a Ford

A Ford F-150 Lightning (SYNC 4, wireless) took some music streams at a sixth of their speed: 3.9 messages acked a second where 23.4
were due, to the end of the stream, 97 s in one case. Next to nothing is heard then, while the phone sees a stream that runs. In one
drive's log the four slow streams were the ones that began 0.2 to 2.4 s after the last one had ended; from 5.7 s on all were fine. Two things
follow, for its rule in vehicles.json (`musicRestSeconds`): the stream stays open through 30 s of silence, not 3, so an ordinary pause opens
no new one; and a new one waits until 6 s after the last. Prompts never wait: a voice that comes late is of no use, and no slow one was seen.

- **Only with the rule.** Every other car gets its streams as before. `SlowTake` notices a car that does the same without one (two windows
  of 3 s in a row with some messages acked, but less than half of those due; a stalled Wi-Fi link acks none for a while, then all at once)
  and writes a line to the connection log, which is what a new rule needs.
- Rejected: closing such a stream by itself and opening a new one after the rest. A slow Wi-Fi link can look the same, and its music would
  stop for 6 s at a time.
- The simulator does the same with `--slow-restart 3000`, and prints how much of the music a driver would hear.

## Video and sound wait for a link that stands still

The car's acks bound what is on its way, but not every car's do: a Ford SYNC 4 allows 4096 pictures without one, and some cars
are never waited for. When the cable or the Wi-Fi stood still for a moment, everything made meanwhile piled up in front of it and
went through late, before the next touch could be seen.

- **What is handed to the link and not written yet counts too:** four pictures, then eight more wait as before, then the backlog is dropped
  and a whole picture comes first. Sound has forty chunks, over a second and a half.
- **A link that keeps up never gets there:** a write takes a few ms, and over Wi-Fi the socket's own buffer (512 kB) comes first. A car with
  a window of four pictures or less, or 36 chunks of sound or less, had the tighter bound already.
- **It can't stop for good:** the count goes down with every write, whatever the car answers, and each write sends what waits. A write
  that never ends is a dead link, which the pings and the transport notice; the next session has its own channels.
- **Nothing slow on the thread that reads from the car:** the encoder is asked for a whole picture outside of the channel's lock, and the
  phone's position is set on a thread of its own. The car's pings waited for both. A session that fails notes when the car last pinged
  and how long the longest answer took.

## The bitrate after a jam

The first seconds after a start can jam the link while the head unit is still busy with its own. On one drive the bitrate went from 8 to
2 Mb/s in six seconds, and at 10 % more every 10 s the picture was coarse for 207 s. The first step up is still a small one, the next is
25 % and those after it 50 %: 50 s from the bottom to the top (`BitrateController`). A jam on the way up means that the link carries no
more: the steps stay small from there on, as before, until the full bitrate has gone through once. Stepping down is unchanged, and the
start's bitrate stays the ceiling.

## Music comes back by itself after a call

On a call Android takes the sound from the player first: YouTube Music paused itself, and the car said LOSS_TRANSIENT 0.6 to 1.1 s
later. AARE then sent it a pause of its own. A player that Android paused plays on when it gets the sound back; one that was told to
pause doesn't, so the music stayed silent after a call until the driver pressed play. Tried on a Pixel with the sound taken for 4 s:
without the pause YouTube Music plays again within 0.1 s, also when it is taken again 0.4 s later (a redial); with it, never.

- **A player that is paused already when the car takes the sound for a moment is left alone** (`MusicPauses.pausesOnCarLoss`), also
  when the car keeps only navigation voice.
- **One rule plays it again, never two.** Music AARE paused plays on with the car's gain, or after the call (`pausedByCar`,
  `pausedForCall`); music it left alone is neither, so only its own app does it.
- **Two pauses stay:** when the car takes the sound for good (the radio), and when the drive ends during the call, or the music would
  start on the phone's speaker.

## Helpers end with their last user

A helper process of Shizuku's was found on a phone two days after AARE had started it, with that day's code: the sound helper was only
unbound, never removed, and Shizuku ends such a one only while AARE is bound to it. Each update of AARE went on talking to the old one.

- **Every helper is removed when it is let go** (`ShizukuHelper`). The sound's stays five seconds longer (`HelperLease.lingerMs`), for the
  capture that fails over and the car that comes right back. The first one of a new AARE ends what an older one left (`endLeftOver`).
- **Each binding has a tag of its own.** That was why the helper used to be left running: Shizuku's client keeps one connection per tag
  until the process is gone, and a bind right after a removal joined the connection of the one on its way out and never heard from the new one.
  The keys of launched apps still name their helpers' processes and order their calls.
- **Who comes later owns it.** A session can end after the next one has begun, and then took the next one's sound stream with it
  (`StreamOwners`), turned the phone's volume back up (`PhoneMute.mutedBy`) or missed that its Wi-Fi was already gone (`HeadUnitNetwork.Loss`).
- Not verified here on a phone; the contributor ran it with a Pixel and Shizuku.

## App list as a list, with looks (opt in)

The app list can be a list instead of the grid (*Display > App list*), for cars driven with a
knob: one app at a time is the chosen one, in a known place or with a mark that can't be missed, as
in those cars' own menus. The grid stays the default and is drawn as before.

- A look is three choices, *Position*, *Background* and *Selected app*, plus a color for the
  background and one for the selected app (the accent color unless set). The ready-made looks are
  combinations of them, so there is nothing a ready-made look can do that a custom one can't.
- The looks borrow how car menus are *arranged*, not their icons, names or pictures: everything is
  drawn in code, with the theme's and the accents' colors. None is named after a car brand.
- One setting holds the look (`app_list_look`, "arc,glow,bar" or "arc,glow,bar,blue,red"), read part
  by part: an id this version doesn't know falls back to the plain one's, so a newer version's
  backup doesn't break the list.
- Three ways to move: the list under a mark that stays (`AppWheel`), the mark over a list that stays
  while the apps fit (`AppMenu`), and a ring that turns so that the chosen app is the one in front
  (`AppOrbit`, nine apps on it at most, the rest waiting behind).
- The lists go round for every knob. Elsewhere a knob that only turns walks on past an area's end, as
  it has no other way out; here the list then ends in a *Back* entry, one turn back from the first
  app, which goes to the dashboard. A knob known to tilt, touch and a D-pad don't get it.
- The lists aren't lazy: every app exists, so the knob goes round from the last to the first as on
  other screens (`rotaryWrap`), and there are only a few dozen apps. On the dials only the drawing
  follows the curve; the rows stay one under the other, or a tilt would go to the wrong one.
- Opened by touch, the knob's first detent only takes the focus, on the first app, as on AARE's
  other screens: focus can't be taken while the screen is in touch mode.

## The car session in parts

`CarSession` had grown to 2,600 lines: the picture, the input, the sound, what pauses the music, the
microphone, the sensors, what the car is told, Bluetooth. Each of them is now a class of its own in
`car/` (`SessionVideo`, `SessionInput`, `SessionSound`, `MusicPauses`, `SessionMicrophone`,
`SessionSensors`, `SessionStatus`, `SessionBluetooth`, `SessionMessages`), and `CarSession` sets the
connection up, hands each part what the car offers and takes them down in order.

- A move, not a rewrite: the code is the same and the car is sent the same messages in the same order.
- What the parts share (the context, the settings, the car's identity and its quirks, the connection) is in
  `SessionShared`. A part that needs another one gets it in its constructor, so who depends on whom can be read there,
  and there are no circles.
- It is the first step towards a session that doesn't depend on one way of talking to the car.

## The car screen's runtime in parts

`CarRuntime` had grown from 600 lines to 1,700: the app list, the hosted car apps, navigation, the assistant, the
notices, the screen's settings, the weather and calls, what every button does, and the drawing. Each is now a class of
its own in `host/` (`CarAppList`, `HostedApps`, `CarNavigation`, `CarAssistant`, `CarNotices`, `CarScreenSettings`,
`CarFeeds`, `CarPanes`, `CarControls`, `CarVideoDock`), and `CarScreenRoot` draws. `CarRuntime` makes them, starts and
stops them in order, and is what the rest of the app talks to.

- A move, not a rewrite, and nothing outside `CarRuntime` had to change.
- What the parts share is in `RuntimeShared`. As with the session's parts, one that needs another gets it in its
  constructor, and there are no circles.
- `CarUiState` stays one class for now. Who writes which of its fields can be read from the parts, which is the first
  step to giving each its own.

## The logo: an A that is a road

White on dark blue ("night") when the phone is dark, dark on white ("chalk") when it's light, with AARE's accent color for
the road's dashes. The shapes are one drawing; the colors are in `values/logo.xml` and `values-night/logo.xml`.

- A launcher may keep the version it first drew until it refreshes its icons (seen with Launcher3). Both versions are
  fine on either background, so nothing is done about it: switching the app's entry by theme would lose people's shortcuts.
- Themed icons (Android 13) use the same shape in one color. Before Android 8 there are no adaptive icons, so it is
  drawn on a rounded square, in flat colors because Android 6 has no gradients in vector pictures.
- The notification icon is the same road, white only.
- The store's icon is the night version.

## What a car connection looks like to AARE (`:link`)

The app is to speak more than one protocol, so it gets one description of a car connection that none of them owns: the
module `:link`, plain Kotlin with nothing of any protocol in it. Each protocol module translates to and from it, and the
app knows only `:link`. It is filled one area at a time, the car's controls first (`CarInput.kt`: touch, buttons, knob,
touchpad); the translation is next to the protocol (`aap/link/AapInput.kt`), where it can be tested without Android.
Then what the car measures and says about itself (`CarReadings.kt`, translated in `aap/link/AapCarData.kt`).
Then what the car shows by itself, the route, what plays and the phone's calls (`CarStatus.kt`, `aap/link/AapRoute.kt` and
`AapStatus.kt`): one small display each, null in a car that can't show it.
Then the sound (`CarSound.kt`, `aap/link/AapSound.kt`): the car's speakers and microphone, which the protocol's channels are
themselves, and who may play. The car's words for that stay Android's audio focus, as cars use them each in their own way and
the rules for it (`CarAudioFocus`, `MusicPauses`) are the app's.
Then the picture (`CarScreen.kt`, `aap/link/AapScreen.kt`): what a car offers to show, in pixels, and its screens, which the
video channels are themselves. Which fields a head unit's protocol version lets us believe (what it draws itself, its pixels'
shape) is settled in the translation; choosing among the offers and laying the picture out stay the app's.

Last the connection itself (`CarLink.kt`, `aap/link/AapLink.kt`). A `CarLink` says how far it has come, who the car is and
how it ended; going through what a car lists is the protocol module's, which hands each part to whoever takes it
(`CarParts`), in the car's order, before any of it opens. `CarSession` names no protocol any more: a `CarConnector` opens
the connection, and adding a protocol means writing one more of those and its module. A car's `vehicles.json` rules stay in
the app and are handed over as plain answers (`AapRules`).

- Values stay what the car sent, in neutral names: making up for a car's odd reports (`TouchGesture`, `TouchMapper`, the
  empty gauges and stand-in battery levels in `CarData`) is done once, in the app, for every protocol.
- Key codes are Android's. `CarKeyCodes` has those only cars have.
- Nothing changes for the cars that work: the same messages go out, in the same order.

## CarPlay as a second protocol (`:carplay`, experimental)

The module `:carplay` is the phone's side of CarPlay, for cars that have nothing else. The app uses it only for
cars the user chose it for. It is written from scratch, plain Kotlin without Android, and tested against a made-up car (`FakeCar.kt`); no real car has seen it.

- **The accessory link** (`accessory/`) is what a car and the phone say over Bluetooth until the car's Wi-Fi is known. Cars
  send their half in different orders, twice, or minutes late, so a message is taken whenever it comes and only what the
  phone asks has an order. The state machines get bytes and the time handed to them; one small class has the threads.
- **The car's signature isn't checked** there. It tells the car's maker that the car may be used with a phone, and tells the
  phone nothing about who it talks to. The pairing on the car's Wi-Fi does, and a key the car names over Bluetooth ties the
  two together.
- **Nothing personal is logged**: of a network its kind of security, of a property list the kinds of its values.
- **Input devices** (`input/`) are read by their own description, never by name or by the length of a report.

### Pairing and encryption

Newer cars encrypt everything after a pairing (`pairing/`, `crypto/`, `session/SecureFrames.kt`). No Android version has all
of what that needs: the cipher came with Android 9, the key agreement with 13, and the signatures are in none up to 16.

- **Bouncy Castle** does what Android can't: signatures, the key agreement, and the cipher before Android 9. libsodium is
  faster, but it is native code, which AARE has none of, and it would need a build for every kind of processor.
- **The cipher is Android's own where there is one**, because pictures and sound go through it for the whole drive:
  517 MB/s against 50 on a Mi 9T (16 KB at a time). Everything else runs once per connection and takes milliseconds.
- The password step's proofs are ours: Bouncy Castle makes them in another way than cars do. They are checked with the
  numbers of RFC 5054, the cipher with those of RFC 8439 and the signatures with those of RFC 8032.
- A pairing that the car no longer knows is told apart from one that failed (`Step.Failed.forget`): only then is it made anew.
- Bouncy Castle's tables for post-quantum encryption are large and not needed: the app leaves them out when it starts using
  this module.

### Screen and picture

- **The car always gets the screen or the sound when it asks** (`session/Ownership.kt`): it may be the reversing camera. It
  comes back when the last loan ended, and a car may end one under another name than it began with.
- The phone says who has what after every change, and once before the first picture: some cars refuse the picture otherwise.
- **The picture's configuration goes ahead of every whole picture**, not only the first: cars forget it while they show
  something else, and it costs a few bytes.
- Encrypted pictures are counted on both sides, so a frame can only be dropped before it is encrypted (`video/VideoMessages.kt`).
- A screen's and a control's id go back as the car wrote them: a number for some cars, a text for others.

### Sound

- **Plain PCM** (`sound/`) unless the car wants AAC, 48 kHz where it takes that.
- Music is always announced as music, whatever entry of the car's list it came from: one car took everything and played nothing.
- Packets are made here but not timed: what leaves in a burst stays in the car as a delay until the stream ends, so the sender
  has to keep to real time.
- Music gets at least 250 ms on its way, more than most cars say, because Wi-Fi stalls now and then.

### The session

- **`session/CarPlaySession.kt` knows the order of things, and no sockets**: it's told what arrives and what time it is, and says
  what to open. So a whole drive runs in a test, against a made-up car (`SessionCar`), without waiting for real seconds.
- **Cars from before pairing are spoken to without encryption**, as they know nothing else: the car's announcement or its version
  says so, and one that answers "not without pairing" is paired after all. Never one that was paired before or named its key over
  Bluetooth, or anyone on its Wi-Fi could take its place by calling itself old. Its pictures are still encrypted, with a key anyone can
  work out.
- **The instrument cluster gets a screen of its own** when the car and the phone both say they can (`altScreen`): what AARE draws there
  with any other protocol. Until the car says it shows it, it gets one whole picture a second, as one car never did and the map got slow
  from drawing twice. It's asked for 2 s after the main screen runs, so that a car that ends the session over it is found out: it isn't
  asked again until the next version of AARE. When only that screen breaks, the drive goes on without it.
- **Music goes as AAC where the car has a stream of its own for it** (number 102), as plain sound otherwise. One car took plain music in
  the main stream, never played it and left after 6 s. Android's own encoder makes it (`AacEncoder`, 256 kbit/s), on the thread that sends
  the sound; prompts and the microphone stay plain, which needs no encoder and adds no delay.
- **What the phone says it can do depends on the receiver** (`featuresFor`): a car turned the phone's screen down when the list had
  nothing it knew, another leaves when there is any list.
- A car that no longer knows the phone is paired again on the same connection. One that shows another key than it named over
  Bluetooth is turned down, and nothing of it is kept.
- After the screen came back from the car, a whole picture goes out at once and again a second later: staying black after the
  reversing camera is what goes wrong most.
- A touch more than a second after the car took the screen means the phone has it again: some cars give it back without a word.
- An unanswered question ends the session, except on the connection where the car does the asking: not every car answers there.
- What one kind of car wants differently is a `SessionHabits` value, and the defaults fit most. `session/KnownCars.kt` knows the kinds, by
  what a car says about itself, and holds only what was seen in a real car. What AARE learns about one car itself is kept by the app.
- **The accessory link goes on inside the session** (`session/AccessoryInside`), from the very start, as many cars close Bluetooth once
  the session runs, and some leave after 10 s without it. The same code runs in both places; inside, the phone never asks for the Wi-Fi
  again nor says that a session is possible. Mostly the car begins. Some wait for the phone, and one kind restarts its receiver when
  the phone says anything there, so who begins is part of the table. When that link breaks, the session goes on.

- **The song and the route are told only to a car that asks, and only the fields it names** (`accessory/CarReports`): another one made
  a car's phone service crash. Cars ask over Bluetooth or inside the session, so both places read the same `PhoneNews`. The car draws
  the turns itself. Lanes, covers, and the phone's calls and signal aren't told: the last two reach the car over Bluetooth anyway.

### Its connections

- `net/CarPlayConnection.kt` runs a session over real sockets. They all come from `CarNetwork`, which the app binds to the car's
  Wi-Fi: on the phone's default network they would go out to the internet.
- **The picture is dropped early rather than sent late** (`ScreenSender`): at most four frames wait, then all of them go and the
  encoder is asked for a whole picture.
- **Sound leaves at the speed it's played, and never catches up** (`SoundSender`): a packet every few milliseconds, silence when there
  is nothing to play. After the phone was held up it goes on from there, as a burst would stay in the car as a delay.

### As the app sees it

- `link/CarPlayLink.kt` is the only class the app needs: it fills in `:link`'s common interface, so a session doesn't know which
  protocol it runs over.
- **The app's threads never wait for the connection.** What the app wants is queued (`CarPlayConnection.tell`) and carried out on a
  thread of its own: the app calls with locks held that its listeners need too, so waiting could stop both for good.
- The car only says when it *takes* the sound, so the phone answers its own requests for the focus.
- The music's stream stays open and silent between songs, as opening it can take a car seconds. A prompt's is closed each time: the
  car keeps its own sound low as long as it's open.

### The car's microphone

- It belongs to the car's one main stream, so music makes way while it's open, and is set up again afterwards. Some cars refuse the
  microphone while music is open, others end every main stream with it, so this order is the one that suits all.
- The phone sends silence there meanwhile, from the port where it listens: without it, cars don't.
- **The car's sound is its yes** (`link/PlayMicrophone`): it confirms the stream, never that it listens. Without any sound the app's
  own rule holds, and the phone's microphone fills in.
- A car that refuses is left alone for the rest of the drive. One that ends the session within 5 s of the question isn't asked again
  until the next version of AARE.
- **Calls stay on Bluetooth**: Android lets no app at a call's sound.

### Meeting on the car's network

- Once the phone is on the car's Wi-Fi it announces itself there, and the car invites it with a small HTTP request
  (`meeting/InvitationServer`). `meeting/Meeting.kt` decides when to connect, and where.
- **An invitation is followed at once**: many cars only take a connection right after it. Without one the phone tries **once** by
  itself, after 4 s. Some cars refuse the first connection on purpose and invite again about 20 s later, so a failed one waits 30 s
  for the next invitation instead of trying again and again.
- An invitation during a session means the car wants a new one.
- Invitations and announcements that carry another receiver's number are left alone.
- **The announcements are AARE's own** (`meeting/dns/`), not Android's: Android's follow the whole app's network, and moving the app
  to the car's Wi-Fi would cut its map and weather off from the internet. They need `CHANGE_WIFI_MULTICAST_STATE`, or some phones
  drop the questions of the car.
- `link/CarPlayVisit.kt` keeps one drive alive over several connections, until the car has introduced itself: a first refusal isn't
  the end of the drive.

### In the app

- **The protocol is a choice, never a guess** (`car/CarProtocol.kt`): one for every car, one per car that replaces it. A car that
  offers both keeps what it has today. Without a choice, the same cars are recognised and connected to in the same way as before.
- The choice decides which Bluetooth devices count as cars. Some CarPlay cars only call and offer nothing to be called by, so the
  choice made for a car is enough to make it one.
- `service/CurrentSession.kt` starts a session with any `CarConnector`. Certificates and the order of the wireless setup belong to
  the one protocol that has them. Both share the wireless retries.
- The phone's Bluetooth services for CarPlay are opened with the first connection, not with the app: without that choice nobody
  sees them.
- **CarPlay cars know a phone by its Bluetooth address, which Android hides from apps.** AARE reads it through Shizuku or root, else
  it has to be typed in. What was read is kept apart from the setting of that name: that one is also sent to other cars, and those
  work without it.
- The phone's secret and its paired cars are in a preferences file of their own, which a settings backup doesn't know.

## Notifications from picked apps

Only conversations reached the car. Apps with something else to say (a smart home near the garage, a parking meter) can now be picked
one by one; none is by default.

- **Two buttons at most**, the app's own, or "Read aloud" where there is room. Left out: buttons that ask for text, that open
  something on the phone, and those Android wants the phone unlocked for. A tap in the car must not be a way around the phone's lock.
- **Their text shows while driving**, unlike a message's: it's short, it's the app the driver picked, and without it a button
  ("Open") says nothing. Two lines on a banner.
- What an app wrote for cars (`CarAppExtender`) replaces what it wrote for the phone.
- Silent on the phone, silent in the car: it goes to the notification centre without a banner. Do Not Disturb counts as for messages.
- Left out: players, downloads, running services and group headings. The same words posted again within a minute are no news.
- They're never answered automatically, and a picked app's conversations stay messages.

## Settings: one class per topic

`Settings` had grown to 163 properties in one class of 1,149 lines, from 199 in 1.0.0. It now only holds the topics
(`settings.video`, `settings.sound`, `settings.messages`…), each a class of its own in the `settings` package.

- **Nothing stored changes**: one file, the same keys, the same defaults, the same rules for values from older versions. All
  properties were compared with the old class, for a new and an old install: what they read, and what each write stores.
- A plain setting is one line, `var videos: Boolean by prefs.boolean("videos", false)` (`settings/Stored.kt`). Each read still asks
  the store: several `Settings` live at once, and one must see what another wrote.
- The topics are made on first use, as `Settings` is often made for a single value.
- What belongs to several topics stays in `Settings`: a new install's defaults, forgetting a car, the backup.
- The properties kept their names, so a search finds their whole history.

## CarPlay: H.265 only for the screens known to need it

Every CarPlay screen shows H.264, except a motorcycle's (CFMOTO), which stays black with it and never says why. It doesn't
say that it wants H.265 either.

- **By name, not by version** (`showsOnlyH265`): another screen with the very same receiver, 475.8.2, shows H.264. Whether it
  would show H.265 nobody knows, so nobody else gets it.
- It is sent as an iPhone sends it to that screen: a whole description of the track, its own flags, and the description again
  only after the screen asked for a new picture (`H265`, `VideoMessages.configurationH265`). H.264 is sent as before.
- The parameter sets always say "whole pictures, not every other line". That's true of everything AARE draws, but not every
  phone's encoder says it.
- A phone that can't make H.265 sends H.264, and the connection log says that the screen may stay black.
- What the screen covers itself (its instruments, the top 224 of 1,280 rows) comes from the car's own description and counts as
  covered, like a bar of the car's: AARE draws nothing there. Only when the picture is as large as the whole
  panel: a smaller one that starts further down simply stands there.

## Voice tools: music, calls, calendar and notifications

An assistant running on the car screen could already navigate, reply to messages and press play. It now also gets
`car_play`, `car_call`, `car_stop_navigation`, `car_agenda`, `car_notifications` and `car_notification_button`. The
interface is in [assistant-tools.md](assistant-tools.md), since assistants are written against it.

- **A call is asked on the car screen, always.** Speech is misheard, and a wrong call is the one mistake here that can't
  be taken back. The question leads with the number when the assistant gave one: the name next to it is only its claim.
  Codes with `*` or `#` are refused, since some change the phone's settings without a word.
- **Contacts stay with AARE.** It looks the number up and answers with names and kinds of number, never the number. The
  assistant needs no permission for it.
- **A notification's button needs a spoken yes**, like a reply, and not a tap: the banner already has the button, so
  asking for a tap would leave speaking without a use.
- **A search is done the way the player offers**: its own voice search if it has one, as it knows best what "something
  by" means, else the first playable result of its library. AARE waits for the player to really start, so the assistant
  doesn't say it plays when it doesn't.
- Only the chosen assistant may call any of this, and only while a car is connected, as before.

## The phone's home screen: one card, one button

The home screen was a status card, a checklist and twelve settings pages: complete, and a lot to take in for someone who
only wants to plug the phone in. It now has one big card that says where things stand, with one button for what's next,
four pages people look for, and *All settings*.

- **One thing at a time** (`homeState`). A new phone is asked for permissions, notifications and sound one after the
  other. With a known car the same words would read like starting over, so then it says what is missing.
- **The picture is the car's own screen** (`CarPicture`), drawn by the code that draws the car's, from the same settings
  (`applyLook`): what is changed in the settings shows there. It runs no app, and the map is a drawing. Several cars
  take turns until one is picked; nothing moves with Android's animations off. Before the first car it's the logo.
- **It fits the phone without scrolling** (`HomeColumn`). The picture gives way first, then the tiles put their words next
  to their icons. Only very large text or a phone on its side still scrolls.
- **Sound played elsewhere needs no permission.** With Bluetooth, the phone's speaker or its jack picked for the sound,
  the screen capture is no longer asked for.
- **The search finds settings, not only pages.** `SettingsIndex` lists them by hand, since a page's settings are only
  known by drawing it; a test reads the pages' code and fails when one is missing. A result opens its page, scrolls to
  the setting and marks it for a moment. A setting that only shows while another is on leads to that one
  (`SettingsIndex.shownBy`), and the page says so when there is neither.
- The page for what the car shows is called *Display*, like the phone's own page for its screen. *Theme* and *Style* are
  settings on it, and it has more than looks: text size, dashboard, driving rules, touch calibration. Short names keep the
  home screen's tiles on one line.
- ***Fix a problem*** starts from what happens in the car ("the screen stays black") and leads to the settings that
  help. They stay where they are: a setting in two places would have two states on screen.
- Calls moved from the connection page to *Messages and calls*, updates to *About AARE*, and the connection's technical
  details (transport, video, certificate) from the home screen to *Advanced*.

## Older music players are opened the way they expect

A music player is either a media3 library or an old-style browser service, and AARE opens the two differently: an old one
gets the root hints it knows and `playFromMediaId`. Which one it is came from `SessionToken.getType`, and media3 answers
"library" for both kinds, so the old way never ran: VLC answered with its empty "suggested" root and showed *Nothing here*.
The player's own manifest decides now (`MediaConnection.declaresLibrary`).

## The projection service in parts

`ProjectionService` had grown to 1,450 lines: every way to connect, what follows a session's end, certificates, notifications
and wake locks. Each is now a class of its own in `service/`. The service makes them, hands them what Android brings (intents, its
own start and end) and goes when none of them needs it.

- **One class per way to connect**: `UsbConnection`, `WirelessConnection`, `HeadUnitServer`. All of them start the one
  `CurrentSession`.
- **Another wireless protocol is one more `WirelessProtocol`**, next to `AapOverWireless` and `CarPlayOverWireless`: it gets ready for a
  car and makes one attempt. Which cars, the retries and the reconnects are the same for all.
- **`AfterSession` is the order in which things follow a session's end**: the head unit server (`HeadUnitServer`), the certificates
  (`CertificateRefusals`), the phone's notification, the wireless reconnects (`ReconnectSeries`), the wake lock, USB
  (`UsbConnection`). The order matters: a reconnect series takes its own wake lock before the session's is released.
- As with the session's parts, one that needs another gets it in its constructor, and there are no circles. What goes the other way
  (a session's start and end, a car that dials the phone) is a function the service passes in.
- A move, not a rewrite: the same order, threads, actions, notification ids and wake locks, and nothing for other apps or cars changes.

## The connection to a car app in parts

`CarAppConnection` was 990 lines: an app's life and everything said over its connection, with one `cleanup()` resetting all of it.
It keeps the life (bound, started, shown, died, released) and what the runtime and the car screen call. The rest is in parts next to
it: `CarAppCalls` (the calls into the app), `CarAppHostBinders` (what the app calls in us), `CarAppTemplates`, `CarAppMapSurface`,
`CarAppConfiguration`, `CarAppAlerts`, `CarAppGuidance`, `CarAppMicrophone` and `CarAppHardware`.

- **A part ends with the session, and knows itself what that means** (`sessionEnded`). `cleanup()` calls them in the order it reset
  the fields: the reply gate first, so nothing of the old session answers into the next; the alert after the app's own binders, as
  the runtime hears of it; the car's data and the microphone last.
- **What belongs to the screen outlives the session**: the surface, its visible and stable areas, the slot. So do the last template
  and the trip, until the next session or the app replaces them.
- **Two parts are used from binder threads**, `CarAppHardware` and `CarAppMicrophone`. Each has its own "session over" flag, set
  before it lets go, so an app subscribing or opening the microphone at that very moment leaves nothing behind.
- The parts get the connection only to name it to `HostEnvironment`, whose calls say which app they are about.
- A move, not a rewrite: the same binder calls in the same order on the same threads.

## The car's settings in sections, and what waits until the car is parked

The car's *Settings* was one list of 20 rows, all of it open on the move: theme, layout, cards, and a switch that lifts every limit of
driving with one tap. It has three sections now, *Driving*, *Look* and *Dashboard*.

- **While driving, only *Driving* opens**: message notifications, reading aloud, the phone's sound, and turning Passenger mode off. The
  other two show a lock. The layout picker on the dashboard is not part of this and stays as it was, a choice between saved layouts.
- **Passenger mode is turned on only while parked**, or in AARE on the phone; off at any time (`passengerSwitchable`). Turned on from the
  car on the move, one tap opened typing, video and the long lists to the driver.
- **"While driving" is what it is everywhere** (`CarUiState.drivingRestricted`): the car's status or the speed, and never in Passenger mode.
- **Car data shows up to four large values while driving** (`CarDataGlance`): the first of speed, fuel, battery, outside, tyres, revs,
  coolant and odometer that the car or the adapter sends. The full list comes back when parked.
- Choices wrap onto a second line at the full touch size. They used to scroll sideways, which hid the last ones.

## A setting shows its first sentence, the rest is behind *More*

Many settings had three to six lines under their title, so a page was mostly grey text and the
switch to look for was hard to find. `SettingText` shows the first sentence and unfolds the rest.
The app finds the end of the sentence by itself (`BreakIterator`, in the app's language), instead of
two strings per setting: the texts that are translated already keep working, and a translator still
sees one text. So the first sentence has to say what the setting does, or when to try it.

Short texts show whole. So do the ones that warn (`warns`), since a warning must not be behind a tap,
and a translation may have it later in the text. What many texts ended with ("Takes effect at the
next connection", "Needs root or Shizuku") is a small label now.

## The Sound page starts with what people look for

What a method does and why it isn't used came before the one switch for the car's sound. The page
now goes: the status, the switch and where the sound plays, the music, navigation voice, the car's
microphone, and last *How AARE captures the sound*, folded, with the method in use under its title.
The full volume, silence and notification switches are in there too, since they only matter with
certain methods. A search or *Fix a problem* that leads to one of them unfolds it.

The music switches (resume, and what pauses it) moved here from *My cars*. They stay when the sound
doesn't go through AARE, because they act on the music app, not on the sound.

## A page for each car

What AARE keeps for one car was spread over *My cars* (trust, the quirks of the car connected last),
*Connect as*, *Sound* and *Display*. Now each car of the list opens its own page, with wireless,
*Connect as*, trust, where the sound plays, its layout and calibration, and the quirks. So the quirks
of any car can be changed, not only those of the last one.

Nothing is stored differently. The list knows cars by name and the settings are kept by head unit. A
car that doesn't announce its Bluetooth address has two: one over USB, one wireless. A choice on the
page goes to both, and only the one that was changed, so what else they have apart stays. Before, a
block on wireless made after a USB drive was kept for the USB one and did nothing.

Two cars with the same name are one in the list, so they share a page too.

## The Display and Dashboard pages

*Display* was one page of three screens' length, and what a choice does was only to be seen in the car. Now the small
picture of the home screen stays above it and changes with each choice, drawn by the car screen's own code. What decides
the look comes first; the bar, the app list and the split screen are folded under *Customize*.

The dashboard has a page of its own. Each layout has a small picture of where its cards are: the map and the music in
their own colors, since those two say most about a layout. Tapped, the car shows it; the pencil edits it. Before, a tap
opened the editor and a small radio button picked the layout: the bigger target did the rarer thing.

A deleted layout comes back with *Undo* instead of a question before each delete. Its pictures are kept until the page
is opened the next time, so that it comes back whole. Deleting a car's screen with all its layouts still asks.

## Expert settings, and a page for the knob and the car's buttons

Somebody who opens the settings for the first time met video formats, a head unit server and a file of car rules next to
what everybody needs. These parts now show only with *Expert settings* on, a switch on *Advanced*.

- **On for everybody who had AARE before**, off only on a new install: nobody should miss a setting after an update.
- **A part in use stays**, and so does the one the search led to: a setting that does something is never hidden, and one
  an answer on GitHub names can always be found.
- **Certificates and the connection log aren't expert settings**: many cars need the first, and every report the second.

The Bluetooth knob was on *Display* and the car's buttons on *My cars*, though the knob's own buttons are given their
actions with the car's. They have one page, *Knob and car buttons*. Its choices are for every car, as before; the text
said "this car".

## Touches as the car sends them

AARE counted a touch in the touch panel the car declares, and scaled it to the picture. That was a guess from the first
version, and each car it was wrong for got an exception: no panel declared (#89), a panel larger than the picture (#74), a
panel the size of the frame (#571). A car that is told which picture it gets knows best where that picture is on its
screen, and the cars with enough numbers in their reports all send pixels of the visible picture: #74, #89, #172, #571.

- **Used as sent, per car**: *Use touches as sent* on the car's page, or `touchOnVisibleArea` in vehicles.json. It's on by
  itself only for the head unit of #172, the one that can be told by its name. The unit of #571 can't.
- **Not the default for every car yet**: a car that works today must keep working, and most reports don't say in which
  size the touches came. So the connection log now has the first touch (as sent, where it lands, where it would land as
  sent), the farthest one of the session, and the car's own order of resolutions. When these agree, it can become the
  default, and the calibration a last resort.
- Only the first touch and the farthest values are logged, not every touch: those would tell what somebody typed.

## Fix a problem, for one car

The page named the setting for a problem and sent people there; they then had to find the right car, the right switch
among seventeen, and the way back. Now a car's own fixes are turned on right under the problem, with *Try*, and taken
back with *Undo* or *Undo all*. They're the fixes of the car's page, not a second set, so both pages always agree. The
car is the last one that was connected; with several, it can be picked.

- **Nothing is tried by AARE itself**, and nothing is on that wasn't tapped: a fix changes what a car gets, and only the
  person in the car sees whether it helped.
- A fix counts from the next connection, and the page says so.
- **Reporting** starts here too: one button records the next connection in detail, and the log is saved and the issues
  opened from the same place.

The setup of the first start can be gone through again under *About*: what is allowed, and a button for what isn't.
The home screen shows it only while something is missing.

## The car bar's buttons: one meaning each

- **The clock, the battery and the bell are one button**, as large as the others, that opens the notifications. The bell
  alone was 40 dp, half of what a finger needs while driving, and a larger one next to the clock would have cost the bar
  an app.
- **Home and Apps are two buttons where there's room**: Home is always the dashboard, Apps always the app list. On
  shorter screens (600 dp and less on the side rail) an app or the phone's status would have to leave the bar for it, so there it's
  one button as before, which shows what it does next.
- **The Dock** had a button called Home that showed the Apps icon and opened the app list. It's called Apps now, and the
  Dock has the same status button as the rail, so the notifications are one tap away there too.
- **Classic**: Home goes to the app grid and nowhere else. It used to open the last app when the grid was showing already.

## The video waits for the car's screen, in every car

AARE sent START as soon as a car was ready for video, and asked for its screen after that. Several cars (Mazda #457 and
#476, VW #162, probably Mercedes and GWM #652) then take every frame, acknowledge it, and keep their own picture up. So
START now goes out once the car hands over its screen, as it already did after every visit to the car's own screen.

- **What it can't fix:** a car that never hands over its screen. In the reports that is the larger group, and most of those cars
  don't know which phone they talk to.
- **What it costs a working car:** nothing in any report. Every session that showed a picture had the focus first, nearly
  always within a second, and every car that never answered had a black screen with the old order too. A car that wants
  video before it answers gets it after the last ask, 12 s in, and its late focus gets a fresh START.
- **Not less than 12 s:** cars answered after 5 s and 13 s and then worked. Starting earlier gives them the wrong order again.
- **One START:** a focus before the Config waits for it. Before, that car got two (#274).
- **The switch stays** (*Start video on focus*), and *Fix a problem* now offers the other way: *Start the video at once*.
- **Not the instrument cluster:** nobody asks it again when it stays silent, so it still starts with its Config.
