# Theme files

A theme says how AARE's car screen looks. Yours can be saved as a file and sent to somebody else: *Display > Theme*, the
menu on your theme, *Save as a file to share*. To use one you were sent: *Open a theme file…* on the same page.

The easiest way to make one is in AARE itself: pick the theme that comes closest, *Customize* it, and save it. This page is
for those who want to go on in a text editor.

A theme only holds values: no code, no links, no fonts. It can't change how AARE behaves, which apps are shown, or how large
the buttons are.

## An example

```json
{
  "aareTheme": 1,
  "name": "Fjord",
  "author": "Your name",
  "licence": "CC0-1.0",
  "version": 1,
  "base": "aare",
  "skin": {
    "font": "round",
    "icons": "rounded",
    "corners": 20,
    "night": { "background": "#0A1418", "card": "#15262D", "text": "#E8F1F3", "accent": "#8AD0E6" },
    "day": { "background": "#E9F1F3", "card": "#FFFFFF", "text": "#0E2229", "accent": "#0B5B75" }
  },
  "layout": {
    "bar": "pill",
    "place": "bottom",
    "layouts": [
      { "name": "Commute", "cards": { "map": [0, 0, 60, 100], "music": [60, 0, 40, 55], "clock": [60, 55, 40, 45] } },
      { "name": "Music", "cards": { "map": [0, 0, 50, 100], "music": [50, 0, 50, 100] } }
    ]
  },
  "options": {
    "coverWash": "tone",
    "progress": "blocks",
    "day": { "progress": "wave" }
  }
}
```

Save it as `Fjord.aaretheme`. Only `aareTheme` and `name` have to be there. Whatever you leave out is as in the `base`.

| Name | What it is |
|---|---|
| `aareTheme` | `1`, the version of this format |
| `name` | up to 40 letters |
| `author`, `licence`, `version` | who made it, what others may do with it, and a number that goes up with each change |
| `base` | the built-in theme it starts from: `aare`, `autodroid_2026`, `android_auto`, `android_auto_2019`, `autodroid_2015`, `carplay`, `retro`, `retro_90s`, `retro_2000s`, `glass`, `high_contrast`, `material_you`, `night`, `frosted_glass` or `dark_glass` |

Every choice in `skin`, `layout` and `options` can also be in a `day` of that part: it is then only for the day.

## `skin`: colors, font, icons, background

| Name | Values | What it does |
|---|---|---|
| `font` | `system`, `round`, `neutral`, `condensed`, `mono` | the font of all text |
| `italic` | `true` or `false` | slanted letters |
| `numbers` | `text`, `segments` | clock, speed, distances and times, like text or on a seven-segment display |
| `capitals` | `true` or `false` | titles in capitals |
| `icons` | `round`, `rounded`, `square` | the shape of app icons |
| `iconDrawing` | `picture`, `tinted`, `symbol` | the apps' own icons, those in the accent color, or plain symbols |
| `iconFrame`, `iconGloss` | `true` or `false` | a frame around icons, a shine on them |
| `corners` | 0 to 40 | how round cards are |
| `pattern` | `none`, `contours`, `weave`, `brushed`, `curves` | what is on the background |
| `accent` | `#RRGGBB`, `phone`, or one of AARE's accents | one accent for day and night |
| `oneColor` | `true` or `false` | everything in the accent color |
| `night`, `day` | see below | the colors |

Colors are `#RRGGBB`. `background`, `card`, `text` and `accent` are enough for most themes; the others follow from them.

| Color | What it is for |
|---|---|
| `background`, `card`, `text`, `accent` | the screen, the cards on it, the text, and what can be pressed |
| `run` | what is on or running: the open app, the progress of a song |
| `warn` | the red part of a gauge |
| `display` | numbers on a display |
| `dial`, `dialInk` | a gauge's face, and what is written on it |
| `icon` | symbols of apps |
| `line` | lines around cards |
| `layoutIcon` | the picture on the layout button: one color, or `{ "line": …, "map": …, "card": … }`, where `map` and `card` may be see-through (`#AARRGGBB`) |
| `picture` | a background picture: `data:image/png;base64,…` (PNG, JPEG or WebP) |

## `layout`: the bar, the map, the home screen

| Name | Values | What it does |
|---|---|---|
| `home` | `cards`, `pages`, `apps` | the home screen: the dashboard, pages of apps, or a list of apps |
| `bar` | `strip`, `pill`, `shelf` | along the whole edge, floating, or a shelf the icons stand on |
| `place` | `driver`, `bottom` | the bar at the driver's side or along the bottom. With `"home": "pages"` it stays at the side. Who chose a side in AARE keeps it |
| `barField` | `none`, `pill`, `display` | a wide field in the bar for the song, the next turn or a call |
| `barVoice` | `bar`, `none`, `filled`, `outlined`, `gloss`, `light` | the voice button; `bar`: as the bar's form has it |
| `barLine` | 0 to 4 | a line between bar and screen |
| `openApp` | `tint`, `tick`, `line`, `light`, `frame`, `filled` | how the open app is marked in the bar |
| `map` | `card`, `edges` | the map on a card, or behind everything from edge to edge |
| `appList` | `full`, `drawer`, `pages` | the list of apps: on the whole screen, over a part of the map, or in pages |
| `appColumns` | 0 to 8 | apps in a row; 0: as many as fit |
| `appArrows`, `appFirstRow`, `appTiles` | `true` or `false` | arrows to scroll with, a line under the first row, a tile behind each app |
| `layouts` | see below | arrangements of the dashboard's cards |

Each of the `layouts` has a `name` and its `cards`, and may have a `screen`: `any` (as without it), `wide`, `small` or `tall`.
A card's place is `[left, top, width, height]` in percent. The cards have to fill the screen without lying over each other,
and straight cuts from edge to edge have to be enough to divide it into them. No card is smaller than 10 percent. The cards:

| Card | Shows |
|---|---|
| `map` | the map of the navigation app |
| `music` | the song, its progress and the buttons |
| `trip` | the next turn and the arrival |
| `calendar`, `month` | the next events, this month |
| `notification` | the latest notification |
| `phone` | battery, signal and calls |
| `weather` | the weather |
| `clock` | the time |
| `speed`, `vehicle` | the car's speed; fuel, range, tyres and what else the car sends |
| `car` | the car by way of an OBD2 adapter |
| `home` | the smart home |
| `queue`, `visualizer`, `video` | the songs to come, the music's levels, a video while parked |

With two layouts or more, a button in the bar switches between them.

## `options`: cards, music, gauges, messages, movement

| Name | Values | What it does |
|---|---|---|
| `surface` | `solid`, `glass`, `gloss` | what cards are made of |
| `cardLine` | 0 to 4 | a line around cards |
| `cardMarks`, `cardTitle` | `true` or `false` | marks in the corners, the card's name on it |
| `cardPattern` | `none`, `contours`, `weave`, `brushed`, `curves` | a pattern on cards |
| `cover` | `small`, `middle`, `full`, `beside`, `row`, `none` | where the cover of a song is |
| `coverWash` | `none`, `faded`, `tone`, `blur` | what it does behind the music card |
| `coverOneColor`, `coverReflection` | `true` or `false` | the cover in the theme's color, its reflection under it |
| `progress` | `line`, `wave`, `blocks`, `tube`, `ring` | how far the song is |
| `playButton` | `round`, `wide`, `square` | the shape of the play button |
| `playFill`, `skipFill` | `none`, `filled`, `outlined`, `gloss`, `light` | how it and the buttons next to it are drawn |
| `playFirst`, `playArrows`, `playWheel` | `true` or `false` | play before the others, double arrows, all of them on a round pad |
| `gauge` | `plain`, `needle`, `blocks` | speed, fuel and range as numbers or as gauges |
| `turnColor` | `app`, `theme` | the next turn in the navigation app's color or the theme's |
| `turnLarge` | `true` or `false` | a larger card for it |
| `arrival` | `row`, `columns` | arrival, time and distance left in one line or side by side |
| `messages` | `banner`, `card`, `strip` | how a new message shows |
| `motion` | `none`, `fade`, `slide` | what happens between two screens |
| `motionMs` | 0 to 400 | how long it takes, in thousandths of a second |

Themes don't change Google Maps or Waze, or the colors of any map: those are drawn by the apps.

## When a theme can't be used

AARE says what is wrong and where, for example `skin.night.text on skin.night.background: contrast 1.61 to 1, it needs 4.5 to 1`.
Your theme stays as it was. The usual reasons:

- **Contrast.** Text has to be readable by day and by night: at least 4.5 to 1, and 3 to 1 for symbols and large text.
- **A value AARE doesn't know**, or one outside its range. A *name* AARE doesn't know is only mentioned, not refused.
- **Cards that overlap** or leave a hole.
- **Size.** A file can have up to 2 MB, and a picture 8192 by 8192 pixels.
- **A newer AARE.** The theme was made for a later version of this format.

If AARE stops within a minute after you start using a theme, it goes back to the one before.
