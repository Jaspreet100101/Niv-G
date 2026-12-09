# Niv-Setu desktop automation (Arch Linux)

This patch is based on the supplied working `niv-setu.zip`. **No Android files are included or changed.** Existing 17-byte NIVU USB framing, 48-byte authenticated NIV1 UDP format, and the manual `--usb VID:PID` and UDP receiver modes remain available.

## Install once

1. Stop any manually running `./desktop/build/niv-setu` processes with Ctrl+C. Extract this patch into the root of the existing project (the directory containing `android` and `desktop`). Back up local desktop changes first.
2. Run `bash install-desktop.sh` as your normal user. It requests sudo only for packages, udev rules and kernel module setup. It builds in a temporary directory and installs the binary in `~/.local/lib/niv-setu`, the launcher in `~/.local/bin`, and a systemd user service. Your existing key is preserved. If no key exists, a new one is generated; enter it in Android once. The installer does not start the receiver or enable autostart at login.
3. On Fish, if needed run `fish_add_path ~/.local/bin`. In Bash, add `export PATH="$HOME/.local/bin:$PATH"` to your shell startup file.

## Daily commands

```
niv-setu         # starts automatic USB detection plus UDP listener
niv-setu stop    # stops receiver
niv-setu status  # status and laptop IPv4 addresses
niv-setu logs    # live logs (Ctrl+C stops log viewing, not the service)
niv-setu key     # display existing private key if needed
niv-setu udp     # network-only, avoids automatic AOA switching
```

The default receiver uses one virtual gamepad shared by USB and UDP. First valid input stream owns the pad until its timeout/release, so no extra virtual controller is created for an idle transport. Bluetooth HID is independent and needs no Linux receiver. Select Bluetooth in the existing app as before; if you want no idle virtual controller, run `niv-setu stop` when using Bluetooth only.

## Direct USB

Run `niv-setu`, then plug in the data cable (or plug in before starting). The receiver scans for the configured USB IDs (`18d1:4ee7`, `2717:ff48`, from your logs) and AOA IDs `18d1:2d00`/`18d1:2d01`. It avoids arbitrary USB devices and refuses to choose among multiple matching devices. It probes configured devices for AOA, switches the phone using the existing Niv-Setu accessory strings, and retries after disconnect. The Android app remains unchanged: select **Direct USB** and grant permission when prompted; after unplug/replug, select Direct USB again if required. No USB debugging, tethering or sudo at daily startup. AOA is not universal USB HID. Detection/permission depends on actual phone firmware and USB mode. If a different VID:PID appears in `lsusb`, rerun `bash install-desktop.sh '18d1:4ee7,2717:ff48,xxxx:yyyy'` with the actual new ID. Do not include arbitrary USB IDs. An already enumerated generic AOA device may be another accessory: disconnect unrelated AOA devices before using automatic mode.

## Wi-Fi and USB tethering

The UDP listener remains active on port 42820. Use your existing app connection settings. The automatic receiver skips AOA switching while UDP owns the virtual gamepad or when a detected USB device already has a Linux network interface. However, Android can change its USB identity and AOA mode may replace tethering; automatic mode cannot predict a user's future selection on an unchanged app. For USB tethering, start `niv-setu udp` **before** connecting the cable or enabling tethering. Select the USB-interface IP in the existing Android app. Switching from AOA may require selecting tethering in Android settings or reconnecting. Wi-Fi works normally with either launcher mode. No mobile data is required for local packets.

## Permissions and troubleshooting

The installer configures seat-based `uaccess` for `/dev/uinput`, configured USB devices and AOA data IDs, and loads uinput at boot. These are sensitive permissions; only active local user access is intended. If you are using a non-local/SSH session, uaccess may not grant permission. The installer also attempts a temporary uinput ACL for the installing user if needed. For USB permission denial, reconnect the phone in the active graphical session and check `niv-setu logs`. If your firewall blocks UDP, allow port 42820 on the trusted local interface only. Avoid running as root. A service running after logout requires separate systemd linger/permission considerations; not enabled here.

Optional Hyprland bindings: `hl.bind("CTRL + SUPER + G", hl.dsp.exec_cmd("~/.local/bin/niv-setu"), { description = "Niv-Setu: Start" })` and `hl.bind("ALT + SUPER + G", hl.dsp.exec_cmd("~/.local/bin/niv-setu stop"), { description = "Niv-Setu: Stop" })`. Ensure chosen keys are unused. Optional autostart: `systemctl --user enable niv-setu@auto.service` (the default installer does not enable it); disable with `systemctl --user disable niv-setu@auto.service`.

## Validation and limitations

Shell syntax checked; C++ syntax and UDP loopback tests passed using a temporary mocked libusb API because the environment lacks libusb development headers. The shared input arbitration unit test passed with a fake pad. Real libusb compilation, udev ACL, systemd user service startup, USB hardware and `/dev/uinput` tests must be performed on your Arch machine. Existing watchdog is 250 ms and was deliberately not changed. If timeout messages recur while actively gaming, investigate the existing app/transport timing separately; the launcher is not a fix for those symptoms. No APK rebuild is required.
