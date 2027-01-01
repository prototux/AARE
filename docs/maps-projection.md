# Google Maps' own Android Auto screen: the private `ICarProjection` protocol

Google Maps doesn't draw its car screen with the public Car App Library. It has a service of its own for Android Auto, which speaks an
undocumented Binder interface, `com.google.android.gms.car.ICarProjection`, and draws into a `Surface` the host gives it. AARE is such a
host: Maps in the car is the screen Maps itself makes for cars, not its phone app and not a mirrored picture.

**It needs Shizuku or root, not the Xposed module.** Tried out with Maps 26.50 on a Pixel 9 Pro XL that isn't rooted, with the phone
locked, on the simulated screen of an F-150 Lightning. What is written here is what that version of Maps reads and answers, found call by
call. Another version may differ: then AARE's connection log names the call that failed.

**It needs the Android Auto app on the phone**, updated at least once. Maps loads a part of this screen (`CarUiEntry`) from that app's code,
and ends at once without it. The stub new phones come with (`…-stub`) doesn't have it, a disabled Android Auto does. Without it AARE doesn't
offer this screen.

## How it goes

1. AARE binds `com.google.android.apps.gmm.car.GmmCarProjectionService`. It is exported, but names no action, so the apps that have such a
   service are a list in the code ([ProjectedApps.kt](../app/src/main/java/net/prototux/aare/host/projected/ProjectedApps.kt)). AARE binds
   it with its own capabilities, as a car app: Maps has the phone's location while the phone is locked.
2. *Setup* (call 1) gives Maps AARE's `ICarProjectionCallback` and `ICar`. Maps then asks about the car, its display and its input.
3. *Start* (26) gives the `DrawingSpec`, with the surface, the size and what of it is covered, and a `Configuration`.
4. *Resume* (4) and *focus* (20). Without the first Maps makes its window and never draws. Then Maps calls back that it has started.
5. When it is closed: *focus* off, *pause* (5), *stop* (9), and the listeners Maps added are told that the car is gone. A service that was
   stopped isn't set up a second time, AARE binds it anew.

Maps makes its own window on the surface. AARE draws nothing of it, and no display is made for it, so nothing is on the phone's screen.

## The permission, and the way round by the helper

Maps checks the caller of each call: it has to be signed by Google or to hold `CAPTURE_VIDEO_OUTPUT`, which Android gives to no ordinary
app. The shell has it, and so does root, but neither can bind a service, because Android binds services for apps only. So the two share the
work: AARE binds the service, and hands what it got to the helper it runs with Shizuku or root for launched apps
([One privileged state for Shizuku and root](decisions.md#one-privileged-state-for-shizuku-and-root)). The helper passes each call on
([ProjectionRelay.kt](../app/src/main/java/net/prototux/aare/host/projected/ProjectionRelay.kt)), for AARE only and only to a service of
this kind. What Maps calls on AARE's side comes to AARE directly.

The Xposed module's hook for Maps, which lets AARE's own calls through, isn't needed for this any more.

## What each call taught

| Call | What it does, and what to mind |
| --- | --- |
| 3 | A `google.navigation:` or `geo:` intent, for a search or a route from AARE. |
| 6 | Another configuration. For another size Maps builds its screen anew, half a second long; day and night change at once. |
| 7, 8 | Touches, with all fingers, and keys. |
| 12 | The keyboard is closed. Without it Maps believes it is still open, and never asks for one again. |
| 17 | Another surface of the same size, taken at once. **With another size Maps crashes**: 6 has to come first. |
| 20 | Focus: that Maps has the driver's attention, or no longer. |
| 22 | What of the screen is covered, from its edges. Maps moves its controls and the map's centre out of there at once, without a rebuild, which is what lets its map run on under AARE's cards. |

- `CarUiInfo` has to say there is a touchscreen, else Maps shows a map with no controls.
- The setting `car_module_feature_set` has to hold `COOLWALK`, the design Android Auto has had since 2023.
- What AARE gives nothing of (sensors, sound, calls, media) is answered with an empty interface. A refusal ends Maps.
- A keyboard is asked for with an `IProxyInputConnection`, and AARE's car keyboard types into that. It obeys AARE's rule for typing while
  driving, as any other keyboard in the car does.

`CarInfo`, `CarUiInfo`, `DrawingSpec` and the others are "SafeParcelable" objects of Google Play services, with no class in the SDK, so
their parcels are written by hand: a header, a size filled in afterwards, then numbered fields.

## The code

All in `app/src/main/java/net/prototux/aare/host/projected/`, except the last.

| File | What it is |
| --- | --- |
| `ProjectedApps.kt` | the apps with such a screen, and which are on the phone |
| `ProjectedLauncher.kt` | binds the service and drives it, in the place the helper has for a launched app |
| `ProjectedCar.kt` | what Maps can call: the callback, the car, its display |
| `ProjectionRelay.kt` | passes the calls on, in the helper |
| `ProjectedProtocol.kt`, `SafeParcel.kt` | the numbers of the calls, and the objects in them |
| `launch/LaunchedApp.kt`, `launch/LaunchSession.kt` | what it shares with launched apps: the picture, cards, sizes, restarts |

## What is missing

- **The next turn outside of Maps.** While Maps guides on this screen it posts no notification on the phone, which is where AARE reads the
  next turn of Maps and Waze from. So it isn't shown over other apps, nor in the car's instrument cluster. Maps has a service that tells
  it (`CarNavigationProviderService`), but that one serves the Android Auto app by its name and nobody else, the shell included.
- **The car's own data.** Maps gets nothing of the battery, so it plans no charging stops from its level, and it uses the phone's location.
- **A real car.** Only the simulated one has been tried so far.

## Waze is a different path

Waze has a public Car App Library service (`WazeCarAppService`) and needs none of this. It refuses AARE by its list of allowed hosts
(`HostValidator`), which only the Xposed module's hook opens ([xposed.md](xposed.md)). Without root Waze runs as a launched phone app.
