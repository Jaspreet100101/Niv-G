#!/usr/bin/env bash
set -euo pipefail
[[ $EUID -ne 0 ]] || { echo 'Run as your normal user, not sudo.' >&2; exit 1; }
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
config="${XDG_CONFIG_HOME:-$HOME/.config}/niv-setu"
lib="$HOME/.local/lib/niv-setu"
ids="${1:-18d1:4ee7,2717:ff48}"
[[ $ids =~ ^[[:xdigit:]]{4}:[[:xdigit:]]{4}(,[[:xdigit:]]{4}:[[:xdigit:]]{4})*$ ]] || { echo 'Expected comma-separated VID:PID values' >&2; exit 2; }
ids="${ids,,}"
sudo pacman -S --needed base-devel cmake openssl libusb pkgconf usbutils acl iproute2
# Build away from the project (which may live on removable NTFS storage).
build="$(mktemp -d)"; trap 'rm -rf -- "$build"' EXIT
cmake -S "$root/desktop" -B "$build" -DCMAKE_BUILD_TYPE=Release
cmake --build "$build" -j
mkdir -p "$config" "$lib" "$HOME/.local/bin" "$HOME/.config/systemd/user"
chmod 700 "$config"
if [[ ! -e "$config/key" ]]; then (umask 077; openssl rand -hex 32 > "$config/key"); fi
key="$(<"$config/key")"; [[ $key =~ ^[[:xdigit:]]{64}$ ]] || { echo 'Existing key is invalid; not overwritten.' >&2; exit 1; }
chmod 600 "$config/key"
printf '%s\n' "$ids" > "$config/usb-ids"
# Scope the USB rule to the phone IDs explicitly allowed by this installer.
# uaccess gives the active local desktop user permission, not every account.
IFS=, read -ra list <<< "$ids,18d1:2d00,18d1:2d01"
{
  printf '%s\n' 'SUBSYSTEM=="misc", KERNEL=="uinput", TAG+="uaccess"'
  for id in "${list[@]}"; do
    printf 'SUBSYSTEM=="usb", ENV{DEVTYPE}=="usb_device", ATTR{idVendor}=="%s", ATTR{idProduct}=="%s", TAG+="uaccess"\n' "${id%:*}" "${id#*:}"
  done
} | sudo tee /etc/udev/rules.d/70-niv-setu.rules >/dev/null
printf 'uinput\n' | sudo tee /etc/modules-load.d/niv-setu.conf >/dev/null
sudo modprobe uinput
sudo udevadm control --reload-rules
sudo udevadm trigger --subsystem-match=misc --sysname-match=uinput
for id in "${list[@]}"; do
  sudo udevadm trigger --subsystem-match=usb --attr-match="idVendor=${id%:*}" --attr-match="idProduct=${id#*:}"
done
sudo udevadm settle
# Give the current user temporary uinput access if seat-based ACL has not applied.
if [[ ! -w /dev/uinput ]]; then sudo setfacl -m "u:$(id -un):rw" /dev/uinput; fi
# Stop the old managed instance before installing the replacement.
systemctl --user stop niv-setu@auto.service niv-setu@udp.service 2>/dev/null || true
install -m 755 "$build/niv-setu" "$lib/niv-setu-receiver"
install -m 755 "$root/desktop/automation/run-receiver" "$lib/run-receiver"
install -m 755 "$root/desktop/automation/niv-setu" "$HOME/.local/bin/niv-setu"
install -m 644 "$root/desktop/automation/niv-setu@.service" "$HOME/.config/systemd/user/niv-setu@.service"
systemctl --user daemon-reload
printf '\nInstalled. Run: %s/.local/bin/niv-setu\n' "$HOME"
if ! command -v niv-setu >/dev/null; then printf 'Add ~/.local/bin to PATH (Fish: fish_add_path ~/.local/bin)\n'; fi
printf 'If USB permission is denied, reconnect the cable in your active desktop session.\n'
