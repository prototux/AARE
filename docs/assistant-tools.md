# Car tools for voice assistants

A voice assistant that runs on AARE can read what the car shows and act on it. It asks AARE for the list of tools, hands
that list to its language model, and runs what the model picks.

Only one app may do this: the one chosen as the car's voice assistant in AARE's settings, or with none chosen the phone's
default digital assistant. Everything else gets a `SecurityException`. An assistant that only answers with text can use
[links](assistant-links.md) instead.

## Calling

Through `ContentResolver.call` on `content://net.prototux.aare.car`:

| Call | Returns |
|---|---|
| `call(uri, "tools", null, null)` | `json`: an array of tools, empty while no car is connected |
| `call(uri, "run", <tool>, {"args": <JSON object>})` | `result`: a JSON object |

Ask for the list at the start of each conversation rather than keeping it: it can grow with AARE's version. Call from a
background thread. `car_play` can take up to 25 seconds, since the player may have to start first.

Each tool has a `name`, a `description` and `parameters` (JSON schema), and two flags:

- `confirm`: read `summary` back and get the user's yes before running it. AARE does not ask again.
- `silent`: the result needs no spoken answer.

Every result has `ok`. With `ok: false`, `error` says why in words meant for the model. `car_status`, `car_messages`,
`car_agenda` and `car_notifications` return their data, and `ok: false` only when they can't.

## Tools

| Tool | Arguments | Does |
|---|---|---|
| `car_status` | | What the screen shows, the route, the music, the phone and the car's own data |
| `car_navigate` | `destination` | Starts navigation |
| `car_stop_navigation` | | Ends the route |
| `car_media` | `action`: play, pause, next, previous | Controls what is playing |
| `car_play` | `query`, `app`? | Searches music or a podcast and plays it |
| `car_call` | `name`? or `number`?, `type`? | Asks on the car screen, then calls |
| `car_open` | `what` | Shows an app, home, the app list or the phone's screen |
| `car_messages` | `app`? | The latest messages |
| `car_reply` | `conversation`, `message`, `app`? | Replies. `confirm` |
| `car_mark_read` | `conversation`, `app`? | Marks a conversation as read |
| `car_agenda` | | The next appointments, with their places |
| `car_notifications` | `app`? | Notifications of the apps picked for the car, with their buttons |
| `car_notification_button` | `notification`, `button`, `app`? | Presses one of those buttons. `confirm` |
| `car_display` | `mode`: dark, light, auto | The screen's colors |

### `car_play`

`{"query": "Daft Punk", "app": "Spotify"}`. Without `app`, the player in use is asked, or else the one AARE would start.

- `{"ok": true, "app": "Spotify", "title": "One More Time", "artist": "Daft Punk"}` once it plays.
- `{"ok": false, "reason": "cant_search" | "nothing_found" | "no_player" | "not_connected" | "in_call", "error": "…"}`

### `car_call`

`{"name": "Alice", "type": "mobile"}` or `{"number": "+33123456789", "name": "Garage"}`. With a name alone AARE looks the
number up in the phone's contacts, so the assistant needs no access to them and never sees the number. With a number, the
question on the car screen leads with that number, since the name is only what the assistant says.

**AARE always asks on the car screen**, whatever the assistant did before, and nothing is dialled without that tap. So
`confirm` is not set: tell the user to tap *Call* rather than asking them once more.

- `{"ok": true, "waiting": true, "name": "Alice", "result": "…"}`: the question is on the car screen for 15 seconds. AARE
  does not report what the user chose.
- `{"ok": false, "reason": "several", "choices": ["Alice Martin", "Alice Durand"], "error": "…"}`: several contacts
  match. Call again with the full name.
- `{"ok": false, "reason": "several_numbers", "name": "Alice", "choices": ["Mobile", "Work"], "error": "…"}`: call again
  with `type`.
- Other reasons: `not_found`, `bad_number` (also codes with `*` or `#`), `in_call`, `no_permission`.

### `car_agenda`

`{"events": [{"title": "Dentist", "start": "2027-01-04T09:30", "all_day": false, "location": "12 Main Street"}]}`: at most
five, within a week, in the phone's time zone. For an all-day one `start` is the date alone. `location` is missing if the appointment has none, and can go straight into
`car_navigate`.

### `car_notifications` and `car_notification_button`

`{"notifications": [{"app": "Home Assistant", "notification": "Garage", "text": "You're almost home", "buttons": ["Open"]}]}`,
newest first. Only apps the user picked in *Messages → Notifications from other apps* are in it. Buttons that ask for text,
open something on the phone or need it unlocked are left out.
