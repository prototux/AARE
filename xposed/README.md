# AARE host shims (Xposed module)

Some car apps only talk to Google's Android Auto and turn every other host away, AARE included.
On a **rooted phone**, this optional module makes them accept AARE.

It is a separate APK: the AARE app never depends on it, and it only acts for AARE, so a real
Android Auto session is left alone.

- **You want to use it:** [Install it](#install-it).
- **An app still refuses AARE:** [Add an app](#add-an-app). It is often a one-line change, no Kotlin
  needed.
- **You want to know how the hooks work:** [docs/xposed.md](../docs/xposed.md).

## Install it

You need:

- a rooted phone with Android 10 or newer, and an Xposed manager that supports **API 102** (for
  example Vector, a fork of LSPosed);
- AARE installed on it;
- a computer with `adb`, a JDK (17 to 21) and the Android SDK. The module isn't in the releases, so
  you build it yourself.

From the root of the repository:

```sh
./build.sh :xposed:assembleDebug
adb install -r xposed/build/outputs/apk/debug/xposed-debug.apk
```

(Use the debug build: the release one is unsigned, and Android won't install it.)

If the build says *"SDK location not found"*, tell it where your Android SDK is, then run it again:
`export ANDROID_HOME=/path/to/Android/Sdk`.

Then, on the phone:

1. In the Xposed manager, enable **AARE host shims**.
2. In its scope (the list of apps it may change), tick your car apps. Tick the system entry too if
   you want the [system hooks](../docs/xposed.md#in-system_server).
3. Reboot.

## Add an app

"Adding an app" means putting its package name in the module's scope. The hooks are generic: they
look for the usual checks in whichever app they are loaded into. So try the app first, and only look
at code if that isn't enough.

The examples use `com.example.app`; replace it with your app's package name. To find that name:

```sh
adb shell pm list packages | grep -i example
```

### 1. Check that this is the right problem

The module can only help an app that has a car side and refuses AARE. See which of these the app has:

```sh
adb shell cmd package query-services --brief -a androidx.car.app.CarAppService -p com.example.app
adb shell cmd package query-services --brief -a android.media.browse.MediaBrowserService -p com.example.app
adb shell cmd package query-services --brief -a androidx.media3.session.MediaLibraryService -p com.example.app
```

| Answer | Kind of app |
| --- | --- |
| the first command finds a service | **template app** (navigation, parking, charging…) |
| the second or third finds one | **media app** (music, radio, podcasts…) |
| both | both; Spotify is one of these |
| `No services found` three times | the module can't help: the app has no car side that AARE can open |

Then open the app in AARE, with the module **off** for it. These are the signs of a refusal:

- AARE says the app *"only accepts Google's Android Auto"* or *"did not accept the connection"*;
- a media app connects, but its library is empty.

If the app already works, it doesn't need the module.

### 2. Try it, without changing any code

1. In the Xposed manager, open **AARE host shims** and tick the app in its scope.
2. Restart the app: `adb shell am force-stop com.example.app`
3. Open it in AARE again.

### 3. Read the log

In the Xposed manager's log, look for the lines tagged `AARE`. There is one per hook:

```text
com.example.app: HostValidator.isValidHost installed
```

`installed` means the hook found what it was looking for. `skipped` means it didn't, which is normal
for the checks this app doesn't have.

| You see | It means |
| --- | --- |
| the app works in AARE | done, go to [step 4](#4-send-it) |
| no line at all for the app | the module isn't loaded in it: check that it is enabled, the app is ticked, and the app was restarted |
| `HostValidator.isValidHost skipped`, on a template app | the app's build renamed that class, so it [needs code](#when-the-scope-isnt-enough) |
| `….onGetRoot skipped`, on a media app | the same, for the media check |
| `media hooks (AARE not found) skipped` | AARE isn't installed, or Android hides it from this app |
| `installed`, but the app still refuses | it has another check, so it [needs code](#when-the-scope-isnt-enough) |

AARE's own log often says why the app refused:

```sh
adb logcat -s AareCarApp AareMedia
```

### 4. Send it

Add the package name on its own line in
[`src/main/resources/META-INF/xposed/scope.list`](src/main/resources/META-INF/xposed/scope.list):

```diff
 com.soundcloud.android
 com.aspiro.tidal
+com.example.app
```

Add the app to the list in [docs/xposed.md](../docs/xposed.md#apps-in-the-scope) too, then open a
pull request saying:

- the app's name, package name and version;
- your phone, its Android version, and the Xposed manager with its version;
- what happened **without** the module, and what works **with** it (opens, browses, plays, guides…);
- the module's log lines for the app.

New to pull requests? On GitHub, open `scope.list` and click the pencil: it makes the fork and the
pull request for you.

**It didn't work?** That's useful too: [open an issue](https://github.com/prototux/AARE/issues/new/choose)
with the same information. Please don't add an app to the list if you haven't seen it work.

## When the scope isn't enough

This part needs some Kotlin. The usual cause is an app whose build renamed (obfuscated) the classes
the hooks look up by name.

**Find the check.** Copy the app to your computer and open it in a decompiler such as
[jadx](https://github.com/skylot/jadx):

```sh
adb shell pm path com.example.app      # prints one or more package:/…/….apk lines
adb pull /data/app/…/base.apk          # the path ending in base.apk, without "package:"
jadx-gui base.apk
```

Search for these, and for the text of the error you got in the log:

| Search for | You found |
| --- | --- |
| `androidx.car.app.validation.HostValidator` | the template app check, under its normal name |
| `getHostValidator` in `androidx.car.app.CarAppBinder` | the same check when renamed: the return type is the validator class |
| `allowed_media_browser_callers` | a media app's list of accepted callers |
| `com.google.android.projection.gearhead` | any other place that compares the caller with Android Auto |

[Issue #593](https://github.com/prototux/AARE/issues/593) is a good worked example: it tracks down the
renamed checks in Spotify and YouTube Music.

**Write the hook.** Each file has one job:

| File, in [`src/main/java/net/prototux/aare/xposed/`](src/main/java/net/prototux/aare/xposed) | Contents |
| --- | --- |
| `ModuleMain.kt` | the entry point: sends each process to its hooks |
| `AppProcessHooks.kt` | template apps, and Google Maps |
| `MediaHooks.kt` | media apps |
| `SystemHooks.kt` | Android itself (system_server) |

`hookHostValidator` in `AppProcessHooks.kt` is the shortest one to copy from. The rules:

- **Only act for AARE.** Check AARE's package or uid, and call `chain.proceed()` for everyone else.
- **Never crash the app.** If a class or method isn't there, return `false`.
- **Report it** with `xposed.report(…)`, so the hook shows in the log.
- **Prefer a generic hook**, one that finds the check by its shape or in Android's own classes. A
  renamed class like `p.nu80` can get another name in the app's next update.

Don't commit or attach code or APKs taken from the app: describe what you found instead.
