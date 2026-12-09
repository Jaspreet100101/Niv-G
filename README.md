# Niv-Setu · Nivesh Setu

A phone-based game controller. Native Android Kotlin + Linux C++17. Version 0.2.0, Android UI update. No root on Android, no cloud services, no purchased hardware. Android 9+ (API 28).

## Modes

| Mode | Host | Companion |
|---|---|---|
| Bluetooth HID | Linux / Windows / macOS / Android, subject to support | None if recognized by the host/game |
| Wi-Fi / hotspot | Linux | `niv-setu` |
| USB tethering | Linux | Same `niv-setu` |

Bluetooth HID is generic HID, not an Xbox/XInput device. Windows games requiring XInput may need a mapping layer; macOS and Android game recognition varies. Bluetooth HID Device support varies by phone firmware. Native USB HID is not implemented; USB tethering is IP over a USB data cable. Windows/macOS companion backends are not included. No Bluetooth, Android SDK, real `/dev/uinput`, Steam or game testing was possible in the build environment. Do not treat this as a finished production release.

## 1. Build and install Android app

Open the **android/** directory in Android Studio (not the repository root). Install Android SDK Platform 34, Build Tools 34, and use JDK 17. Gradle 8.7, Android Gradle Plugin 8.5.2, Kotlin 2.0.21. This source distribution does not include a Gradle wrapper JAR or APK. Use Android Studio's local Gradle distribution setting (Gradle 8.7), or install Gradle 8.7 separately and run:

```sh
cd android
gradle wrapper --gradle-version 8.7
./gradlew assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`. Install via Android Studio Run, or transfer and install the APK on your phone. For ADB installation (optional): `adb install -r app/build/outputs/apk/debug/app-debug.apk` from `android/`. Enable USB debugging only if you use ADB to install. Gameplay does not require it. The initial dependency/SDK download requires internet access; playing does not.

## 2. Bluetooth — test first, no Linux server needed

1. Open Niv-Setu and tap CONNECT → Bluetooth HID · universal. Grant Nearby devices permissions and enable Bluetooth if requested.
2. Wait for the registration callback to show ready. Choose CONNECT → Bluetooth · discoverable, approve the prompt, then pair from the receiving device's Bluetooth settings. The advertised Bluetooth name may be the phone name; the HID service is Niv-Setu.
3. Return to the controller and leave the app foreground. If the registration was lost during the system prompt, select Bluetooth HID again. For an already paired device choose CONNECT → Bluetooth · connect paired host.
4. Test host detection before playing: Linux `evtest`, Windows `joy.cpl`, a controller-aware Android game or emulator, or a macOS controller-aware game. Use Steam Input mapping if necessary.
5. If HID registration is rejected or the phone cannot expose this profile, use the UDP modes on Linux. Some phone firmware has no usable HID Device profile.

## 3. Linux companion (Arch)

From the repo root:

```sh
sudo pacman -S --needed base-devel cmake openssl evtest
cmake -S desktop -B desktop/build -DCMAKE_BUILD_TYPE=Release
cmake --build desktop/build -j
sudo modprobe uinput
```

Grant only your user access to `/dev/uinput`. For a quick temporary test (Linux ACL support required; resets after device recreation):

```sh
sudo pacman -S --needed acl
sudo setfacl -m "u:$(id -un):rw" /dev/uinput
```

For permanent access on a typical systemd desktop, create a udev rule with seat-based `uaccess` (do not use world-writable mode). The active local desktop session should receive the ACL; if not, use the temporary ACL or consult your distribution setup.

```sh
printf '%s\n' 'KERNEL=="uinput", SUBSYSTEM=="misc", TAG+="uaccess"' | sudo tee /etc/udev/rules.d/70-niv-setu-uinput.rules
sudo udevadm control --reload-rules
sudo udevadm trigger --subsystem-match=misc --sysname-match=uinput
```

Access to uinput is sensitive: it allows creating virtual input devices. Never grant it to untrusted users or services. Run the receiver as your normal user.

Generate a secret once. These commands work in Bash; if using Fish, enter `bash` first (or use Fish's `set -x`). Keep the key private.

```sh
mkdir -p ~/.config/niv-setu
chmod 700 ~/.config/niv-setu
(umask 077; test -f ~/.config/niv-setu/key || openssl rand -hex 32 > ~/.config/niv-setu/key)
cat ~/.config/niv-setu/key
export NIV_KEY="$(cat ~/.config/niv-setu/key)"
./desktop/build/niv-setu
```

Leave receiver running. Use `ip -4 -br addr` in another terminal to see laptop IPv4 addresses. Optional: `./desktop/build/niv-setu --bind 192.168.x.x` to restrict listening to the actual local interface address. The default binds IPv4 UDP port 42820 on all interfaces; use trusted local networks only, don't expose the port to the internet. If you have a firewall, allow UDP 42820 only on the trusted interface/network. Press Ctrl+C to stop.

### Wi-Fi/hotspot

Connect laptop and phone to the same LAN or connect the laptop to the phone's hotspot. Prefer 5 GHz if available. Use the actual laptop IP from `ip -4 -br addr`. In Niv-Setu → CONNECT → Wi-Fi / hotspot, enter laptop IP and the 64-character key. The status should show an RTT once valid echoes arrive.

### USB

Connect a USB **data** cable. Enable USB tethering in Android settings, even if mobile internet is off (some OEMs/carriers restrict this). On Linux, `ip -4 -br addr` should show a new USB network interface with an IPv4 address. Choose USB tethering mode in Niv-Setu and enter that address and the same key. Both UDP modes use exactly the same protocol. They rely on routing to the supplied interface IP; no explicit Android network binding or auto-discovery in this version. If Wi-Fi and tethering subnets conflict, disconnect the other network temporarily. Tethering may change the laptop's internet route; controller packets themselves are local.

## 4. Test

In a second terminal:

```sh
evtest
```

Select `Niv-Setu Gamepad`. Test every control, two sticks simultaneously, D-pad diagonals and disconnect timeout. Steam → Settings → Controller may need a custom mapping; generic HID/uinput devices are not guaranteed to match all game mappings.

The app works in local test mode before connecting. On the controller screen, CONNECT contains connection actions only; SETTINGS contains input and appearance options.

### Version 0.2.0 UI

- Universal (default): large side-by-side LT/LB and RB/RT, all standard controls. Intended for four-finger play.
- Two thumbs: radial shoulder buttons around thumb areas.
- Racing: enlarged steering stick, accelerator and brake pedals.
- Fighting: larger D-pad and six action buttons (two duplicate bumper inputs).
- Shooter: large aim/fire buttons and right-stick look region.
- Classic: compact original-style layout.

Select a preset in SETTINGS. Every preset has its own saved positions and sizes. Edit layout opens an on-screen editor: tap/drag a control, use − SIZE / + SIZE, cycle global opacity, MOVE BAR if the toolbar obscures a control, then SAVE or CANCEL. The editor suppresses game input. Reset current layout restores positions and sizes for the selected preset; opacity is global. Custom overlapping controls are allowed, but can make a control unreachable; avoid overlap. The built-in layouts have no overlapping visible hit regions at the reference aspect ratio.

Digital triggers default to full activation on touch, zero on release. Analog mode uses horizontal sliding, radial sliding on the thumb preset, and vertical sliding on racing pedals. Toggle mode latches until tapped again. Optional volume mapping uses + for RT and − for LT while the controller has focus; actual key support and placement vary by phone. Floating sticks, face-button gliding and haptics are selectable. Settings persist locally. Opening menus, changing settings, losing focus or cancelling touch clears held input.

No gyro, true direct USB accessory mode, simultaneous-button chord editor, control hiding/duplication or game-driven rumble yet. USB remains USB tethering. Haptic quality and touchscreen latency depend on your phone.

### Upgrade from v0.1.0

For an unchanged v0.1.0 installation replace the Android source tree with the new one, or copy only the four files in the UI patch. Preserve your local modifications if you made any. Rebuild/install the app using the same signing key. Existing connection preferences and keys remain in app-private storage on an in-place upgrade. The desktop executable and all transport/protocol source files are unchanged. No desktop rebuild is required.

Layout model test (no Android SDK required):

```sh
kotlinc android/app/src/main/java/dev/nivsetu/PadLayout.kt tests/LayoutCheck.kt -include-runtime -d /tmp/niv-layout.jar
java -jar /tmp/niv-layout.jar
```

This checks all six presets for required controls, duplicate IDs, sampled overlap of visible hit regions (including Connect and Settings), and the enlarged default shoulder dimensions. It does not test Android rendering or physical ergonomics. The full Android APK could not be built or tested here.

## 5. Validation performed

- C++17 receiver compiled with GCC 14.2 / OpenSSL 3.5.7.
- Pure Kotlin protocol and transport classes compiled with Kotlin 1.9.0 JVM compiler (not the Android app).
- Loopback tests: exact Kotlin/Python packet agreement, valid authentication, tampered packet rejection, stale sequence rejection, active session lock, timeout and reconnect.
- The dry-run exercises packet handling, not actual kernel input events. Full Android APK compilation, HID pairing and real game tests are still required.

Reproduce dry-run tests (no kernel device required):

```sh
python3 tests/test_receiver.py desktop/build/niv-setu
```

Optional cross-language test if `kotlinc` and Java are installed:

```sh
kotlinc android/app/src/main/java/dev/nivsetu/{Protocol,Transport}.kt tests/ProtocolCheck.kt -include-runtime -d /tmp/niv-check.jar
python3 tests/test_receiver.py desktop/build/niv-setu "$(java -jar /tmp/niv-check.jar)"
```

## Design notes

UI publishes controller states; a single worker performs transport IO. Digital changes are queued for prompt sending, analog changes coalesce, active states repeat at a nominal 4 ms interval for UDP (plus processing/echo overhead), 8 ms for HID. Neutral states heartbeat at a reduced rate. The Linux receiver resets inputs after 250 ms without valid packets. UDP does not guarantee short button transitions survive packet loss; reliability acknowledgments/retransmission for individual transitions are not implemented. RTT displayed is application-observed round-trip time, not total touch-to-screen latency. No measured physical-device latency yet.

The pre-shared random key authenticates messages using truncated HMAC-SHA256; no encryption. Sequence/session tracking prevents duplicates and stale packets within a running receiver, not replay of captured traffic across receiver restarts. The key is stored in app-private preferences, not hardware-backed keystore. A future public release should use challenge-based sessions and secure key storage. Use only a trusted local network in this prototype. Single controller session per receiver.

Official references: https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice ; https://docs.kernel.org/input/gamepad.html ; https://docs.kernel.org/input/uinput.html
