# Per-car settings: vehicles.json

Some head units misreport their screen, or need the phone to speak the protocol slightly
differently. `vehicles.json` fixes one car without a new build of AARE.

There are two files in the same format:

- **The built-in one** (`app/src/main/assets/vehicles.json`), shipped with AARE for head units
  known to need something. Add a rule there with the car report or issue that shows it is needed.
- **Yours**, in AARE's external files folder (*Advanced > Vehicle overrides*: the path is shown
  there, with *Write a template* and *Import*). It is read at every connection.

For one head unit, your matching rule wins, field by field, over the built-in ones: a field you
leave out keeps the built-in value, or AARE's default.

Most built-in rules are **built-in car fixes**, marked `"optIn": true`: they apply only with
*Advanced > Vehicle overrides > Built-in car fixes* on (off by default), or for a car whose rule in
your file says `"builtInFixes": true`. Without them every car behaves as it did before they were
shipped. See [Built-in rules](#built-in-rules).

Some quirks also have a switch per car, on the car's own page (*My cars*, then the car) under
*Car quirks*: pixel aspect correction, the video resolution limit, single-channel navigation voice, the
Wi-Fi start silences, music during navigation prompts (GAIN_TRANSIENT answering a prompt's
request), pausing it on guidance-only, forcing electric, the "Exit to car" entry and the microphone
SETUP message. Automatic there keeps what the rules below resolve for the car (as if the page
didn't exist); On/Off force it for that car regardless of any rule. The choices are kept with the
head unit's identity (by the Bluetooth address it announces), so *Forget* on the car or on its
certificate clears them too.

Under *Connecting* on the same page, *Wireless with this car* says when AARE connects to it: by
itself, by itself even though a rule says `wireless: false` (offered for such a car), only when you
tap *Connect*, or never.

## Format

```json
{
  "rules": [
    {
      "match": { "make": "Volkswagen", "model": "", "name": "MIB Regio" },
      "apply": { "micSetup": false }
    }
  ]
}
```

**`match`**: what the head unit reports at service discovery. Every key you set must match; a
rule without any never matches. A key is a string, or a list of alternatives (any one matching is
enough); an empty string or list means "any".

| Key | Matches |
|---|---|
| `make`, `model` | The car's make and model: case-insensitive substrings. |
| `name` | The connection log's `head unit:` string (`make model head-unit-make head-unit-model`): a case-insensitive substring. |
| `exact` | `true`: `make`, `model` and `name` must be the whole value (still case-insensitive). |
| `year` | The model year the head unit reports. |
| `headUnitMake`, `headUnitModel` | Who made the head unit, and its model (`Harman`, `MGU21`…). |
| `headUnitBuild` | The head unit's software build. |
| `protocol` | The projection protocol version the head unit asks for, `"major.minor"` (`"1.3"`), exactly. |
| `minProtocol`, `maxProtocol` | The same version, at least / at most (`"maxProtocol": "1.1"` is everything before 1.2). |

`year`, the `headUnit…` keys and the protocol keys are always the whole value, case-insensitive,
like built-in car lists. A rule with a protocol key never matches a head unit whose
version isn't known. The connection log's `vehicles.json match keys:` line shows the values a
head unit reported.

In your file the first matching rule is used. In the built-in file every matching rule is: each
covers one quirk, and one head unit can have several (the earlier rule wins a key both set).

For example, a rule for every Ford head unit by Harman older than protocol 1.4:

```json
{ "match": { "make": "Ford", "headUnitMake": "Harman", "maxProtocol": "1.3" }, "apply": { "maxHeight": 720 } }
```

**`apply`**, every key optional:

| Key | Type | Effect |
|---|---|---|
| `dpi` | number | The density of the projected screen. |
| `widthMargin`, `heightMargin` | number | Pixels of the video the car doesn't show, split between both sides. |
| `maxHeight` | number | The largest video height to pick (480, 720, 1080…). |
| `prefer60fps` | true/false | Prefer 60 fps video configurations. |
| `skipServices` | list | Services AARE would open that stay closed for this car. |
| `openServices` | list | Services the car lists that AARE doesn't use, opened anyway; AARE sends nothing on them and ignores what the car sends. |
| `micSetup` | true/false | Send SETUP on the microphone channel when it opens (default: true). |
| `voiceSessionForPhoneApps` | true/false | Tell the car that a voice session runs while the phone's own apps use its microphone, as AARE does for car apps (default: false). Try it on a car whose microphone goes silent soon after a phone app starts recording. The car may show its assistant screen or lower its sound meanwhile. |
| `videoResolutions` | list | The only video resolutions to pick (`"800x480"`…), when the head unit offers one of them. |
| `pixelAspect` | number | Width over height of one of the car screen's pixels (1.15: wider than tall). The UI is laid out wider (or taller, below 1) and squeezed into the video, so it looks right on the car. Default: 1 (the built-in file sets it for some head units before protocol 1.2). |
| `reportedPixelAspect` | true/false | Use the pixel aspect the head unit reports (protocol 1.2 on) when `pixelAspect` isn't set (default: false). |
| `singleChannelCapture` | true/false | Navigation voice goes with the music on the media channel; the guidance channel stays unused. |
| `forceElectric` | true/false | Tell apps the car is electric when it reports no fuel type or an unknown one. |
| `wifiMediaStartSilence`, `wifiGuidanceStartSilence` | number | Silent audio messages sent ahead of a music / navigation voice stream, over Wi-Fi (default: 4 and 4; 0 for music from protocol 5.0 on). Over USB none are sent. For music the silence takes the place of the oldest sound waiting, so it doesn't put the music further behind the video. |
| `musicRestSeconds` | number | Seconds this car needs between the end of a music stream and the start of the next (default: 0). Sound that comes sooner is heard only once they are over, and the stream stays open through a pause of up to 30 s, so that most pauses need no new one. For a car that plays almost nothing of a stream started too soon ("the car takes the sound far too slowly" in the connection log). |
| `keepMusicFocusSeconds` | number | Seconds without music after which AARE gives the car its sound back (default: 30). Until then the car stays on AARE's sound, silent, and the next song starts without asking for it. `0` gives it back with the end of the music's stream, after 3 s. Try `0` if you pause the music to hear the radio and it takes too long to come back, or if music stays silent after a short pause. |
| `askFocusForPrompts` | true/false | Ask the car for a navigation prompt's sound even while the music has it (default: false, the prompt then just plays over the music, which the phone lowers). Try it on a car where prompts are hard to hear over the music, or don't come through while it plays. Many cars stop the music for the whole prompt when asked. |
| `mediaOnGainTransient` | true/false | Music keeps playing when the car grants GAIN_TRANSIENT to a navigation prompt (default: false, only navigation voice does then). Granted to the music's own request, or sent by the car on its own, GAIN_TRANSIENT always lets music play. |
| `pauseOnGuidanceOnly` | true/false | The car saying on its own that only navigation voice may play pauses the phone's music, which plays again on the car's next gain, on its own or answering a request (default: true). |
| `askAgainWhenRefused` | true/false | A plain LOSS answering the music's own request, while it's still wanted, is a refusal for now: AARE asks again 2 s later, at most 3 times per request (default: false, the LOSS ends the asking). For head units that refuse once right after the phone's microphone closed (voice typing). |
| `wireless` | true/false | Connect to this head unit wirelessly (default: true). Known before the session from the car's last one: AARE keeps, on the phone, who each head unit said it was by the Bluetooth address it announces (the 32 seen most recently; *Forget* on the car or on its trusted certificate clears it). A Bluetooth device a wireless session ever worked with (a wireless adapter, say) is never left out. |
| `changingWifi` | true/false | The head unit names its Wi-Fi anew on every connection and starts its setup over when the phone hasn't joined within ~16 s (aftermarket screens, `carplay_wifi_XXXX`). AARE then waits until the network shows up in a Wi-Fi scan before asking Android for it (Android 10+), and keeps retrying for about three minutes while the head unit stays connected over Bluetooth (default: false). Known before the session the same way as `wireless`; a screen that announces no Bluetooth address is kept by the address its wireless session came in on. |
| `wirelessPings` | true/false | Ping the head unit over Bluetooth every second while connected wirelessly (default: true, but false for a head unit that announces version 1.0 of the wireless setup). Its own pings are answered either way. Try `false` on a car that connects wirelessly and hangs up after about ten seconds each time. With the wireless adapter handshake nothing is pinged. Also on the car's page as *Pings over Bluetooth*. |
| `exitToCar` | true/false | The app list's "Exit to car" entry (default: true). |
| `exitLabel` | text | What that entry is called: `"name"` (the car's display name, else its make), `"make"`, or `"default"` (the generic label). Default: the generic label, or `"name"` with the built-in car fixes on for the car. |
| `builtInFixes` | true/false | In your file: apply the built-in car fixes to this car (`true`), or not even with the setting on (`false`). Default: the *Built-in car fixes* setting. |
| `dropOverflow` | true/false | Stream video (head units 6.0 and later) and audio (5.0 and later) in drop overflow mode: the head unit drops what it can't take instead of pacing the phone with acks (default: false). Try it on a car whose picture or sound stalls because it stops acking. |
| `pairAgainWhenRunning` | true/false | Send the Bluetooth pairing request again once the session runs, for a car that drops the phone's hands-free link when projection starts (default: false). |
| `askProjectionSeconds` | seconds | While the car answers that it shows its own screen at connection (before the projection was ever shown), ask it again every 5 s to show the projection, for this many seconds (default: 0, ask once). Try it on a car that stays black after connecting with its reverse camera up, until you go to its own screen and back. Also on the Car quirks page (60, 90 or 120 s). If the driver picks the car's own screen right at connection, AARE also keeps asking, for up to that long. Don't use it with `startVideoOnFocus`: that one holds the video until the car hands over its screen, and this one only asks once the video has started, so on one car they wait for each other. |
| `askAfterCallDelayMs` | ms | After a call on the phone, how long the car gets to hand the music's sound back by itself before AARE asks for it (default: 0, ask at once). For a car that answers an ask right after the call with LOSS and then never hands it back. The car handing the sound back or taking it meanwhile cancels the ask. |
| `videoHeadersOnce` | true/false | Send the video's SPS/PPS only in the codec config, not again before every key frame (default: false). Try it on a car that plays the sound and acks every frame but shows no picture. |
| `limitFrameRate` | true/false | Send no more video frames a second than the head unit's configuration says, 30 or 60 (default: true, Android 10+). With `false` the car gets a frame each time the phone's screen refreshes, up to 120 a second, and the phone draws them all. |
| `scaleTouches` | true/false | Count touches in the touch panel the head unit declares, and scale them to the visible area. Default: false, they are used as the head unit sends them, as pixels of the visible area inside the margins; only a rule that sets `widthMargin` or `heightMargin` scales them unless it says `false` here. Try it where taps land beside the finger, by more the farther they are from the top left corner: the log line `first touch from the car` shows where a touch lands either way. Also on the car's page as *Fit touches to the picture*. (`touchOnVisibleArea`, its opposite, is still read.) |
| `nightSource` | text | Where the car screen's night mode comes from: `"car"`, `"light_sensor"` (the phone's) or `"sunset"` (the sun at the last known position; by the clock, 19:00 to 7:00, without one). For a head unit that always reports day, or night. Default: the *Night mode from* setting. Also on the car's page, which wins. |
| `reconnectAfterGoodbye` | true/false | Over USB, connect again by itself once the head unit said goodbye, as long as the cable stays in. Default: true for a car AARE knew before version 2.0, false for one it meets for the first time. Plugging the cable in again, or *Connect* on AARE's home screen, always connects. Also on the car's page as *Connect again after the car ends it*. |
| `startVideoOnFocus` | true/false | Send the video's START only once the car gives the projection focus, not as soon as it sends its video Config (default: true). If the car never answers the focus request, even asked again, the video starts anyway after the last retry, 12 s in, and starts afresh if the car's focus comes later. Try `false` on a car whose picture comes only after those 12 s, or never. |
| `focusOnMediaKey` | true/false | The car's media key (65537) also asks the car for its screen, besides opening the media app (default: false). For a car whose menu entry for the phone sends only this key while it keeps its own screen up. |
| `keepAwakeSound` | true/false | Play a sound too quiet to hear on the phone while the car gets sound, so the phone doesn't pause AARE for about a second at an unlock or an app launch, which skips the car's sound (default: true on Samsung phones, false on others). It depends on the phone rather than the car. Try it on another make of phone whose connection log keeps saying `AARE stood still` when you unlock it or open an app. |
| `playingBetweenSongs` | true/false | Tell the head unit that the music plays while the player loads the next song, or waits for the network (default: false, it is told "paused" until the sound is back). Try it on a car whose display flickers to "paused", or that switches away from the phone, at each song change. |
| `sensorChannelFirst` | true/false | Open the sensor channel first and the other channels once the car has answered it, or after 1 s (default: false, all at once). |

Services are named as the connection log writes them after `services:`: `video`, `mic`,
`input`, `sensors`, `bluetooth`, `navstatus`, `playback`, `phonestatus`, `mediabrowser`,
`vendor`, `notifications`, `wifi`, `radio`, `audio:AUDIO_STREAM_MEDIA`… A name without a colon
also covers its whole family: `"audio"` is every audio channel. The log line `not opening: …`
lists what AARE leaves closed, and `vehicles.json: opening/not opening …` what a rule changed.

Closing a service AARE needs (`video`, `input`) breaks the projection: these keys are for a head
unit that hangs up or shows nothing because of one channel.

## Built-in rules

Always applied (they refine what every car gets):

- `micSetup: false` for the VW Play (MIB Regio, #162).
- `scaleTouches: true` for the aftermarket units that report themselves as Google "GalReceiver", head unit "AHU" (#609).
- Exceptions to the audio defaults: more start silence for some Uconnect, BMW and Hyundai units,
  music on GAIN_TRANSIENT for ZJ head units, no pause on GUIDANCE_ONLY for Ford SYNC, and a rest of 6 s between two
  music streams for a Ford's own head unit.

The **built-in car fixes** (`"optIn": true`), copied from known car lists, apply only with the
*Built-in car fixes* setting on, or `"builtInFixes": true` in your rule for the car:

- pixel aspect for older Mitsubishi, Pioneer and Kenwood head units (before protocol 1.2);
- 800x480 video for Subaru's Harman units;
- mixed navigation voice for some early Kia, Hyundai, Ford SYNC and Volkswagen units;
- EV fuel type for some Hyundai, Kia and Genesis models;
- no wireless for some DENSO TEN, Pioneer, Desay SV and Alpine head units;
- `changingWifi` for aftermarket screens that report themselves as Google "Linux Sink";
- "Exit to car" named after the car (its display name, else its make; the make for Audi, Jaguar
  and Land Rover, the generic label for GM brands and BYD), and none for Xiaomi.

`optIn` means something only in the built-in file: your own rules always apply. To undo one fix
for your car with the setting on, set the key back in your own file (`"wireless": true`,
`"pixelAspect": 1`…), or leave them all out with `"builtInFixes": false`.
