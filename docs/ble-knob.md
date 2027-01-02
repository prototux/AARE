# Bluetooth knob

Many aftermarket screens only have a touchscreen. To drive AARE with a knob there, you can pair
a small Bluetooth LE device that speaks the protocol below, for example an ESP32. Its turns and
keys go where a car's rotary controller's would: a turn moves the focus to the next or previous
item, and the D-pad and select keys work as they do on a car with a knob.

AARE connects to the knob picked under *Knob and car buttons → Bluetooth knob*, by its address, while it
projects. The knob can be switched on before or after the car connects, and picked while
projecting. If it goes away, AARE connects again when it is back, and releases any key that was
still down.

Picking the knob pairs the phone with it; Android asks once. AARE only takes events from a
paired knob, and only once the link is encrypted, which needs the key from pairing: a device that
copies the knob's address can connect, but what it sends is dropped. Android doesn't encrypt a
link to a paired device by itself, only when the device asks, so AARE checks. A knob unpaired in
Android's Bluetooth settings, or whose own pairing data was erased, is paired again with *Pair*
under its name (or by accepting Android's pairing request, which the knob asks for).

Pairing uses "Just Works", as a knob has no screen to show a code: it protects the link from
anyone listening later, but not from someone actively in the middle at the moment you pair. Pair
the knob somewhere quiet (at home rather than in a car park), and pair again if Android ever asks
for it out of the blue.

The knob talks to AARE, not to Android, so it doesn't type into apps on the phone.

## Protocol, version 1

The knob is a GATT server (peripheral). It advertises the service so that *Find knob* lists it.
It accepts pairing with bonding ("Just Works" is enough: a knob has no screen to show a code) and
its characteristic needs an encrypted link, so it sends nothing before the phone has encrypted.

| | UUID |
|---|---|
| Service | `4e179f0f-476c-44d7-befb-715f5bb30b9d` |
| Events characteristic (notify) | `c8afb5f6-c58b-4469-9810-add7b2990256` |

AARE turns the characteristic's notifications on. Each notification is one 4-byte packet:

| Packet | Meaning |
|---|---|
| `01 kk kk kk` | A key goes down. `kk kk kk` is its code, little endian. |
| `03 kk kk kk` | That key goes up. |
| `02 dd 00 00` | A turn of `dd` detents, signed (int8): negative to the left, the previous item. AARE moves at most 10 per packet. |

AARE drops other packets, and keys it doesn't take. These are the keys it takes:

| Code | Key | Default action |
|---|---|---|
| 19–22 | D-pad up, down, left, right | move the focus |
| 23, 66 | D-pad center, Enter | select |
| 4 | Back | back |
| 3 | Home | the dashboard; held, back to the car |
| 82 | Menu | – |
| 84 | Search | the voice assistant |
| 5, 6 | Call, End call | answer or open the phone, hang up |
| 85, 87, 88 | Play/pause, next, previous | the music |
| 209 | Music | – |
| 24, 25, 164 | Volume up, down, mute | – |
| 65537 | Media (the car's) | opens the music app |
| 65538 | Navigation (the car's) | opens the map |
| 65539 | Radio (the car's) | hands the screen back to the car |
| 65540 | Tel (the car's) | opens the phone |
| 188–203 | BUTTON_1 to BUTTON_16 | – |

They act like the same keys from the car. Once pressed, each one is listed under *Knob and car
buttons → Car buttons*, where it can be given another action: the generic BUTTON_1 to BUTTON_16 are for
buttons with no key of their own (a car controller's OPTION or SETUP). A key held past the
long-press timeout is a long press, so send the down when it is pressed and the up when it is
released.

## Example firmware

`tools/ble-knob-esp32/` is an Arduino sketch for an ESP32-C3 (NimBLE-Arduino 2.x). It is a
template, configured at the top of the file:
- buttons: a pin and a key each, wired between the pin and GND;
- rotary encoders: two pins, and what a step left and right does (move the focus, or two keys,
  like volume down and up);
- resistor ladders, as in resistive car controllers: several buttons on one analog pin, each
  told apart by its voltage. Pressing `c` on the serial monitor shows the pin's millivolts, to
  write down each button's;
- keys typed on the USB serial port, to try it without wiring anything (`?` lists them).

It pairs with no code and keeps the phone's key in its flash, so uploading a new version of the
sketch keeps the pairing; erasing the whole flash doesn't.

A car's controller read over CAN (or anything else) would call the same `press()` and `turn()`.

```sh
arduino-cli compile --fqbn esp32:esp32:esp32c3:CDCOnBoot=cdc tools/ble-knob-esp32
arduino-cli upload -p /dev/ttyACM0 --fqbn esp32:esp32:esp32c3:CDCOnBoot=cdc tools/ble-knob-esp32
arduino-cli monitor -p /dev/ttyACM0 -c baudrate=115200
```
