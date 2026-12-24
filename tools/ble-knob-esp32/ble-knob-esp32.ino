// A knob for AARE: an ESP32 that advertises over Bluetooth LE and sends the phone turns and key
// presses, like a car's rotary controller. A template: what each button, each wheel, each
// resistor-ladder button and each serial-port key does is set in the CONFIGURATION below.
//
// Protocol version 1, see docs/ble-knob.md:
//   Service         4e179f0f-476c-44d7-befb-715f5bb30b9d
//   Characteristic  c8afb5f6-c58b-4469-9810-add7b2990256  (notify), 4-byte packets:
//     01 kk kk kk   key down: its code (3 bytes, little endian)
//     03 kk kk kk   key up
//     02 dd 00 00   turn: dd = signed detents (int8), negative = left / previous
//
// Board: ESP32-C3 SuperMini, FQBN esp32:esp32:esp32c3:CDCOnBoot=cdc (Serial over the USB port).
// Library: NimBLE-Arduino 2.x.

#include <NimBLEDevice.h>

// ---------------------------------------------------------------------------------------------
// Keys. What each one does can be changed in AARE: Advanced → Car buttons (they show up there
// once pressed).
// ---------------------------------------------------------------------------------------------
enum : uint32_t {
  K_UP = 19, K_DOWN = 20, K_LEFT = 21, K_RIGHT = 22,  // tilting the wheel: move the focus
  K_OK = 23,                                          // pressing the wheel: select
  K_BACK = 4, K_HOME = 3, K_MENU = 82,
  K_SEARCH = 84,                                      // voice assistant
  K_CALL = 5, K_ENDCALL = 6,                          // answer / hang up
  K_PLAY_PAUSE = 85, K_NEXT = 87, K_PREV = 88,
  K_VOL_UP = 24, K_VOL_DOWN = 25, K_MUTE = 164,
  K_MEDIA = 65537,                                    // opens the music
  K_NAV = 65538,                                      // opens the map
  K_RADIO = 65539,                                    // hands the screen back to the car
  K_TEL = 65540,                                      // opens the phone
  // Buttons with no key of their own (OPTION, SETUP, a star…): BUTTON_1 to BUTTON_16, each given
  // an action in AARE.
  K_BUTTON_1 = 188, K_BUTTON_2, K_BUTTON_3, K_BUTTON_4, K_BUTTON_5, K_BUTTON_6, K_BUTTON_7, K_BUTTON_8,
  K_BUTTON_9, K_BUTTON_10, K_BUTTON_11, K_BUTTON_12, K_BUTTON_13, K_BUTTON_14, K_BUTTON_15, K_BUTTON_16,
  // Not keys: turn the focus, like the wheel.
  TURN_LEFT = 0x1000001, TURN_RIGHT = 0x1000002,
};

// =============================================================================================
// CONFIGURATION
// =============================================================================================

static const char* NAME = "AARE Knob";   // the name AARE lists it under
static const int LED = 8;                // status LED (the SuperMini's blue one, on GPIO 8)
static const bool LED_ON_LOW = true;     // the SuperMini lights it with LOW

// Buttons: each one between its pin and GND, no resistor (the ESP32's internal pull-up is used).
// On the C3 SuperMini, GPIO 0-7, 10, 20 and 21 are free. 8 is the LED, 9 the BOOT button (usable
// as a button too), and 2, 8 and 9 must not be held down at boot.
struct Button { int pin; uint32_t key; };
static Button BUTTONS[] = {
  // { 3, K_OK },
  // { 4, K_BACK },
  // { 5, K_HOME },
  // { 6, K_NAV },
  // { 7, K_BUTTON_1 },  // OPTION, say
};

// Wheels (rotary encoders): their A and B pins, and what each step left and right does:
// TURN_LEFT / TURN_RIGHT to move the focus, or two keys (K_VOL_DOWN / K_VOL_UP for a volume
// wheel). PULSES: pulses per step; most encoders give 4. If each click moves two, use 2; if it
// takes two clicks for one step, use 1.
struct Encoder { int pinA, pinB; uint32_t left, right; int pulses; };
static Encoder ENCODERS[] = {
  // { 0, 1, TURN_LEFT, TURN_RIGHT, 4 },
  // { 20, 21, K_VOL_DOWN, K_VOL_UP, 4 },
};

// Resistor-ladder buttons: several buttons on one wire, each with its own resistor to GND, like
// resistive car controllers. The wire goes to an analog pin (on the C3, GPIO 0-4) and also,
// through a resistor, to 3V3 (the "top" one, around the buttons' values; 2.2k-10k usually works).
// Released, the pin reads close to 3.3 V; each button pulls it down to its own value. To find the
// values: list the pin in LADDER_PINS, open the serial monitor, press 'c' and press each button;
// write down each one's mV below.
// The C3 measures up to about 2500 mV: if a button reads higher, use a larger top resistor.
// Never 5 V or 12 V on a pin.
static const int LADDER_PINS[] = {
  // 2,
};
struct LadderButton { int pin; int mv; uint32_t key; };
static LadderButton LADDER[] = {
  // { 2, 250, K_OK },
  // { 2, 700, K_BACK },
  // { 2, 1200, K_NAV },
  // { 2, 1700, K_MEDIA },
};
static const int LADDER_TOLERANCE_MV = 120;  // how far a reading may be from the value written down
static const int LADDER_IDLE_MV = 2400;      // above it, no button is pressed

// Serial-port keys, to try it without wiring anything. In upper case, the same key is held for a
// second (a long press).
struct SerialKey { char c; uint32_t key; };
static SerialKey SERIAL_KEYS[] = {
  { 'q', TURN_LEFT }, { 'e', TURN_RIGHT },
  { 'w', K_UP }, { 'a', K_LEFT }, { 's', K_DOWN }, { 'd', K_RIGHT },
  { 'o', K_OK }, { ' ', K_OK }, { 'b', K_BACK }, { 'h', K_HOME },
  { 'm', K_MEDIA }, { 'n', K_NAV }, { 't', K_TEL }, { 'v', K_SEARCH }, { 'p', K_PLAY_PAUSE },
  { '1', K_BUTTON_1 }, { '2', K_BUTTON_2 }, { '3', K_BUTTON_3 }, { '4', K_BUTTON_4 },
};

// For a car's controller read over CAN (or anything else): call press(key, true) when pressed,
// press(key, false) when released and turn(steps) when turned, from loop().

// =============================================================================================

static const char* SERVICE_UUID = "4e179f0f-476c-44d7-befb-715f5bb30b9d";
static const char* EVENTS_UUID = "c8afb5f6-c58b-4469-9810-add7b2990256";

#define COUNT(a) (sizeof(a) / sizeof((a)[0]))

static NimBLECharacteristic* events = nullptr;
static volatile bool connected = false;
static volatile bool secured = false;  // the link is encrypted with a bonded phone's key

static void led(bool on) { digitalWrite(LED, on == LED_ON_LOW ? LOW : HIGH); }

class ServerCallbacks : public NimBLEServerCallbacks {
  void onConnect(NimBLEServer* server, NimBLEConnInfo& info) override {
    connected = true;
    // A short interval (7.5-15 ms): turns show at once.
    server->updateConnParams(info.getConnHandle(), 6, 12, 0, 200);
    Serial.printf("connected: %s, encrypting\n", info.getAddress().toString().c_str());
    // Ask for encryption at once: a paired phone uses its key, a new one is asked to pair.
    NimBLEDevice::startSecurity(info.getConnHandle());
  }
  void onAuthenticationComplete(NimBLEConnInfo& info) override {
    if (!info.isEncrypted()) {
      // Not disconnecting: the phone can pair over this same connection (Pair in AARE).
      Serial.println("not encrypted (not paired yet?): sending nothing");
      return;
    }
    secured = true;
    led(true);
    Serial.printf("encrypted%s: sending\n", info.isBonded() ? ", paired" : "");
  }
  void onDisconnect(NimBLEServer*, NimBLEConnInfo&, int reason) override {
    connected = false;
    secured = false;
    led(false);
    Serial.printf("disconnected (reason %d), advertising again\n", reason);
    NimBLEDevice::startAdvertising();
  }
};

static void send(uint8_t kind, uint32_t value) {
  if (!secured) {
    Serial.println(connected ? "  (not encrypted yet, not sent)" : "  (not connected, not sent)");
    return;
  }
  uint8_t packet[4] = {kind, (uint8_t)value, (uint8_t)(value >> 8), (uint8_t)(value >> 16)};
  events->setValue(packet, sizeof(packet));
  events->notify();
}

static const char* keyName(uint32_t k) {
  switch (k) {
    case K_UP: return "up"; case K_DOWN: return "down"; case K_LEFT: return "left"; case K_RIGHT: return "right";
    case K_OK: return "select"; case K_BACK: return "back"; case K_HOME: return "home"; case K_MENU: return "menu";
    case K_SEARCH: return "assistant"; case K_CALL: return "call"; case K_ENDCALL: return "end call";
    case K_PLAY_PAUSE: return "play/pause"; case K_NEXT: return "next"; case K_PREV: return "previous";
    case K_VOL_UP: return "volume +"; case K_VOL_DOWN: return "volume -"; case K_MUTE: return "mute";
    case K_MEDIA: return "music"; case K_NAV: return "map"; case K_RADIO: return "radio (back to the car)"; case K_TEL: return "phone";
    case TURN_LEFT: return "turn left"; case TURN_RIGHT: return "turn right";
  }
  if (k >= K_BUTTON_1 && k <= K_BUTTON_16) {
    static char name[12];
    snprintf(name, sizeof(name), "BUTTON_%lu", (unsigned long)(k - K_BUTTON_1 + 1));
    return name;
  }
  return "?";
}

/** Turns the focus [steps] steps: negative, to the left. */
void turn(int steps) {
  if (steps == 0) return;
  Serial.printf("turn %+d\n", steps);
  send(0x02, (uint8_t)(int8_t)constrain(steps, -127, 127));
}

/** Presses ([down]) or releases a key; TURN_LEFT / TURN_RIGHT turn one step when pressed. */
void press(uint32_t key, bool down) {
  if (key == TURN_LEFT || key == TURN_RIGHT) {
    if (down) turn(key == TURN_LEFT ? -1 : 1);
    return;
  }
  Serial.printf("%s %s\n", keyName(key), down ? "down" : "up");
  send(down ? 0x01 : 0x03, key);
}

// ---- buttons, debounced
static const uint32_t DEBOUNCE_MS = 20;
static bool buttonDown[COUNT(BUTTONS) + 1];
static uint32_t buttonChanged[COUNT(BUTTONS) + 1];

static void readButtons() {
  uint32_t now = millis();
  for (size_t i = 0; i < COUNT(BUTTONS); i++) {
    bool down = digitalRead(BUTTONS[i].pin) == LOW;
    if (down != buttonDown[i] && now - buttonChanged[i] >= DEBOUNCE_MS) {
      buttonDown[i] = down;
      buttonChanged[i] = now;
      press(BUTTONS[i].key, down);
    }
  }
}

// ---- resistor ladders: a button counts once its reading holds for LADDER_SETTLE_MS
static const uint32_t LADDER_SETTLE_MS = 30;
static int ladderPressed[COUNT(LADDER_PINS) + 1];    // the button held on each pin (index in LADDER), or -1
static int ladderCandidate[COUNT(LADDER_PINS) + 1];
static uint32_t ladderSince[COUNT(LADDER_PINS) + 1];
static int ladderShown[COUNT(LADDER_PINS) + 1];      // the last reading shown while calibrating
static bool calibrating = false;

static void readLadders() {
  uint32_t now = millis();
  for (size_t p = 0; p < COUNT(LADDER_PINS); p++) {
    int pin = LADDER_PINS[p];
    int mv = analogReadMilliVolts(pin);
    if (calibrating && abs(mv - ladderShown[p]) > 40) {
      ladderShown[p] = mv;
      Serial.printf("pin %d: %d mV%s\n", pin, mv, mv >= LADDER_IDLE_MV ? " (released)" : "");
    }
    // The button written down closest to the reading, if within the tolerance.
    int found = -1, best = LADDER_TOLERANCE_MV + 1;
    if (mv < LADDER_IDLE_MV) {
      for (size_t i = 0; i < COUNT(LADDER); i++) {
        int d = abs(mv - LADDER[i].mv);
        if (LADDER[i].pin == pin && d < best) { best = d; found = i; }
      }
    }
    if (found != ladderCandidate[p]) {
      ladderCandidate[p] = found;
      ladderSince[p] = now;
    } else if (found != ladderPressed[p] && now - ladderSince[p] >= LADDER_SETTLE_MS) {
      if (ladderPressed[p] >= 0) press(LADDER[ladderPressed[p]].key, false);
      ladderPressed[p] = found;
      if (found >= 0) press(LADDER[found].key, true);
    }
  }
}

// ---- wheels: each change of A or B is counted in an interrupt
static volatile int encoderCount[COUNT(ENCODERS) + 1];
static volatile uint8_t encoderState[COUNT(ENCODERS) + 1];

static void IRAM_ATTR onEncoder(void* arg) {
  // Quadrature table: from the previous state (2 bits) and the new one (2 bits), +1, -1 or 0.
  static const int8_t STEP[16] = {0, -1, 1, 0, 1, 0, 0, -1, -1, 0, 0, 1, 0, 1, -1, 0};
  size_t i = (size_t)arg;
  uint8_t now = (digitalRead(ENCODERS[i].pinA) << 1) | digitalRead(ENCODERS[i].pinB);
  encoderCount[i] += STEP[(encoderState[i] << 2) | now];
  encoderState[i] = now;
}

static void readEncoders() {
  for (size_t i = 0; i < COUNT(ENCODERS); i++) {
    int pulses = max(1, ENCODERS[i].pulses);
    noInterrupts();
    int steps = encoderCount[i] / pulses;
    encoderCount[i] -= steps * pulses;
    interrupts();
    for (; steps > 0; steps--) { press(ENCODERS[i].right, true); press(ENCODERS[i].right, false); }
    for (; steps < 0; steps++) { press(ENCODERS[i].left, true); press(ENCODERS[i].left, false); }
  }
}

// ---- serial port (arrow keys come as ESC [ A/B/C/D)
static void help() {
  Serial.println();
  Serial.printf("AARE knob \"%s\" (%s): %s\n", NAME, NimBLEDevice::getAddress().toString().c_str(),
                secured ? "connected" : connected ? "connected, not encrypted yet" : "waiting for the phone");
  // The wheel first, on its own line: it's what gets used most.
  char left = 0, right = 0;
  for (size_t i = 0; i < COUNT(SERIAL_KEYS); i++) {
    if (SERIAL_KEYS[i].key == TURN_LEFT && !left) left = SERIAL_KEYS[i].c;
    if (SERIAL_KEYS[i].key == TURN_RIGHT && !right) right = SERIAL_KEYS[i].c;
  }
  if (left || right) Serial.printf("Wheel (stands in for the encoder): '%c' turns left, '%c' right\n", left ? left : '-', right ? right : '-');
  Serial.println("Keys (upper case: long press; the arrow keys move the focus too):");
  int column = 0;
  for (size_t i = 0; i < COUNT(SERIAL_KEYS); i++) {
    if (SERIAL_KEYS[i].key == TURN_LEFT || SERIAL_KEYS[i].key == TURN_RIGHT) continue;
    const char* name = keyName(SERIAL_KEYS[i].key);
    Serial.printf("  '%c' %s", SERIAL_KEYS[i].c, name);
    if (column == 0) {
      int width = 0;  // in letters, not bytes
      for (const char* c = name; *c; c++) width += (*c & 0xC0) != 0x80;
      for (; width < 22; width++) Serial.print(' ');
    } else {
      Serial.println();
    }
    column = 1 - column;
  }
  if (column) Serial.println();
  if (COUNT(LADDER_PINS) > 0) Serial.println("  'c' calibrate the ladders: shows their pins' mV");
  Serial.println("  '?' this help");
}

static void serialKey(uint32_t key, bool longPress) {
  press(key, true);
  if (longPress) delay(1000);
  press(key, false);
}

static void readSerial() {
  static int escape = 0;
  while (Serial.available()) {
    char c = Serial.read();
    if (escape == 1) { escape = (c == '[') ? 2 : 0; continue; }
    if (escape == 2) {
      escape = 0;
      if (c == 'A') serialKey(K_UP, false);
      else if (c == 'B') serialKey(K_DOWN, false);
      else if (c == 'C') serialKey(K_RIGHT, false);
      else if (c == 'D') serialKey(K_LEFT, false);
      continue;
    }
    if (c == 27) { escape = 1; continue; }
    if (c == '?') { help(); continue; }
    if (c == 'c' && COUNT(LADDER_PINS) > 0) {
      calibrating = !calibrating;
      for (size_t p = 0; p < COUNT(LADDER_PINS); p++) ladderShown[p] = -1000;
      Serial.println(calibrating ? "calibrating: press each button ('c' to stop)" : "done calibrating");
      continue;
    }
    bool upper = c >= 'A' && c <= 'Z';
    char lower = upper ? c - 'A' + 'a' : c;
    for (size_t i = 0; i < COUNT(SERIAL_KEYS); i++) {
      if (SERIAL_KEYS[i].c == lower) { serialKey(SERIAL_KEYS[i].key, upper); break; }
    }
  }
}

void setup() {
  pinMode(LED, OUTPUT);
  led(false);
  Serial.begin(115200);

  for (size_t i = 0; i < COUNT(BUTTONS); i++) pinMode(BUTTONS[i].pin, INPUT_PULLUP);
  for (size_t p = 0; p < COUNT(LADDER_PINS); p++) {
    pinMode(LADDER_PINS[p], INPUT);  // no internal pull-up: the top resistor is external
    ladderPressed[p] = ladderCandidate[p] = -1;
  }
  for (size_t i = 0; i < COUNT(ENCODERS); i++) {
    pinMode(ENCODERS[i].pinA, INPUT_PULLUP);
    pinMode(ENCODERS[i].pinB, INPUT_PULLUP);
    encoderState[i] = (digitalRead(ENCODERS[i].pinA) << 1) | digitalRead(ENCODERS[i].pinB);
    attachInterruptArg(ENCODERS[i].pinA, onEncoder, (void*)i, CHANGE);
    attachInterruptArg(ENCODERS[i].pinB, onEncoder, (void*)i, CHANGE);
  }

  NimBLEDevice::init(NAME);
  // Pairing with no code ("Just Works": a knob has no screen to show one), bonded, so the phone
  // keeps the key and every later connection is encrypted with it; LE Secure Connections.
  NimBLEDevice::setSecurityAuth(true, false, true);
  NimBLEDevice::setSecurityIOCap(BLE_HS_IO_NO_INPUT_OUTPUT);
  NimBLEServer* server = NimBLEDevice::createServer();
  server->setCallbacks(new ServerCallbacks());
  NimBLEService* service = server->createService(SERVICE_UUID);
  events = service->createCharacteristic(EVENTS_UUID,
      NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::READ_ENC | NIMBLE_PROPERTY::NOTIFY);  // encrypted only

  NimBLEAdvertising* adv = NimBLEDevice::getAdvertising();
  adv->setName(NAME);
  adv->addServiceUUID(SERVICE_UUID);
  adv->enableScanResponse(true);
  NimBLEDevice::startAdvertising();

  delay(1500);  // for the serial monitor to open
  help();
}

void loop() {
  readButtons();
  readLadders();
  readEncoders();
  readSerial();
  delay(2);
}
