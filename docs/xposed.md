# The Xposed host-shims module

`xposed/` is an optional, standalone [libxposed](https://github.com/libxposed) module for rooted
phones. It is a separate APK, installed and enabled in an Xposed manager (LSPosed/Vector). The AARE
app does not depend on it and never loads it.

This page explains how the hooks work. To install the module, or to add an app that refuses AARE,
start with [xposed/README.md](../xposed/README.md).

It exists so a user who already runs LSPosed can let AARE stand in for Google's Android Auto host
with hooks, instead of the Magisk privileged-app module or a per-session consent tap. It adds no new
capability: everything it does has another route in AARE already.

## The hooks

Each is a compatibility shim for AARE itself, gated on AARE's own package or uid. A real Google
Android Auto session falls through every hook unchanged (the hook calls the original unless the host
is AARE).

### In each scoped client app

Three kinds of app refuse a non-Google host, each through its own check.

- **Waze and other Car App Library apps — `HostValidator.isValidHost(HostInfo)` → true for AARE.**
  These apps check the host's package name *and* signing certificate against an allowlist; AARE's
  certificate isn't Google's, so the check fails (`SecurityException: Unrecognized host with uid …`).
  The hook accepts AARE specifically. (The app manifest's `TEMPLATE_RENDERER` permission is the
  non-root path that covers older library versions.) Where the class is renamed (Spotify), the hook
  finds it through `CarAppBinder.getHostValidator()`, which keeps its name.
- **Google Maps — `ContextImpl.checkCallingPermission(CAPTURE_VIDEO_OUTPUT)` → granted for AARE's
  uid.** Maps uses the private `ICarProjection` protocol and, inside its own process, checks that the
  binding host holds `CAPTURE_VIDEO_OUTPUT` — a `signature` permission an ordinary app can't hold —
  on every projection transaction. The hook returns *granted* only when the IPC caller is AARE's uid
  and only for that permission, so Maps accepts AARE as its projection host. Every other caller and
  permission is unaffected. This hook only clears the permission wall; AARE must also implement the
  `ICarProjection` host side (see [maps-projection.md](maps-projection.md)).
- **Media apps that only serve Android Auto — `MediaBrowserService.onGetRoot` + uid→package.** An
  app like Spotify or VRadio exposes a `MediaBrowserService` and, in `onGetRoot`, returns a browsable
  root only to Android Auto: by package name (VRadio checks the caller equals
  `com.google.android.projection.gearhead`), or by package name **and** signing certificate (the AOSP
  media sample's `PackageValidator`, via `allowed_media_browser_callers.xml`). The hooks make AARE's
  uid look like Android Auto to that app: `onGetRoot` is called with the package rewritten to Android
  Auto's for AARE's uid (a name-only check then passes), and `getPackagesForUid`/`getNameForUid` map
  AARE's uid to Android Auto's package (so a validator that cross-checks uid→package, then its
  signature, resolves Android Auto's real certificate). A media3 app checked in its session
  callback's `onConnect` is covered by the same mapping plus a hook on
  `MediaSession.ControllerInfo.getPackageName`. A name-only app (VRadio) needs only the `onGetRoot`
  rewrite.
- **Signature-checking media apps — caller-allowlist injection (no Android Auto needed).** Rather
  than rely on Android Auto being installed for its certificate, the module admits AARE by **AARE's
  own real certificate**: it hooks `Resources.getXml` for exactly the
  `allowed_media_browser_callers(_v2)` resource the AOSP `PackageValidator` reads, and returns a
  parser over the app's own entries plus one for AARE carrying AARE's real certificate hash. No
  certificate is forged. Defensive: only that resource is touched, and any failure returns the
  original parser unchanged, so a bug is a no-op rather than a broken media browser. With this,
  Spotify needs no Android Auto installed.

### Apps in the scope

A client app is only hooked if the module is enabled for it in the Xposed manager. The shipped
[`scope.list`](../xposed/src/main/resources/META-INF/xposed/scope.list) covers `system` (for the
hooks below) and these apps:

| Kind | Apps |
| --- | --- |
| Google Maps | Google Maps |
| Template apps | Waze, 2GIS, Yandex Maps, EasyPark |
| Media apps | Spotify, VRadio, YouTube Music, SoundCloud, Tidal |

Being listed means the app is known to check for Android Auto, not that every version of it works:
see [Status and risks](#status-and-risks). For another app, follow
[Add an app](../xposed/README.md#add-an-app).

### In system_server

- **`AppOpsService.checkOperation` for `PROJECT_MEDIA` → allowed for AARE.** AARE's
  `createScreenCaptureIntent()` then returns a token without the consent dialog.
- **`PermissionManagerService…checkUidPermission` → granted for AARE's privileged permissions.**
  The set mirrors `tools/magisk/privapp-permissions-aare.xml`
  (`CAPTURE_AUDIO_OUTPUT`, `MODIFY_AUDIO_ROUTING`).
- **`OomAdjuster.setIntermediateAdjLSP` → an `oom_adj` below 0 for AARE (kill protection).** While its
  foreground service runs, AARE gets -700 (a persistent service) instead of 200 (perceptible). Android's
  low memory killer never picks an app below 0. The car apps AARE hosts take over its priority, so they
  are protected too. The price: if one of them leaks memory, Android can't stop it. Written for Android
  15; where the method is missing, the hook is skipped.

**Limit:** these relax only framework-level checks. `CAPTURE_AUDIO_OUTPUT` is also enforced natively
in `audioserver`, which a Java-layer hook does not reach, so system audio capture still needs the
native privileged grant — the Magisk module, or the `su`/Shizuku audio backends. The permission hook
is best-effort: system_server internals are renamed between Android versions, so it tries the known
class/method shapes and skips the hook if none match, rather than risking a boot loop.

## Status and risks

What users have reported on real phones, with the module as of 1.6.0:

- **Waze** works. One user with microG instead of Google's services said the module didn't work for
  them ([#335](https://github.com/prototux/AARE/pull/335)).
- **Spotify and YouTube Music** still refused AARE on one phone: their builds rename the classes the
  hooks look for. The causes and possible fixes are in
  [#593](https://github.com/prototux/AARE/issues/593).
- **Google Maps** isn't offered on the car screen yet: that part is missing in AARE, not in the module
  ([#300](https://github.com/prototux/AARE/issues/300)).

The other apps and the system hooks have no report yet.

The hooks depend on names inside `androidx.car.app`, the apps and Android itself, so an update of any
of them can break one. A hook that can't find its target is skipped, and says so in the Xposed
manager's log. The module is kept out of the releases: build it yourself.
