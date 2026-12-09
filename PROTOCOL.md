# NIV1 wire protocol

UDP IPv4 port 42820. Exactly 48 bytes, little endian. First 32 bytes authenticated by first 16 bytes of HMAC-SHA256 with a shared random 32-byte key. Receiver echoes accepted packet unchanged for RTT measurement.

| Offset | Type | Value |
|---|---|---|
| 0 | 4 bytes | ASCII NIV1 |
| 4 | u64 | Random session |
| 12 | u32 | Sequence, starts at 1, wraps |
| 16 | u16 | Button bit mask |
| 18 | u8 | Hat: 0 N, 1 NE, 2 E, 3 SE, 4 S, 5 SW, 6 W, 7 NW, 8 neutral |
| 19 | i16 | LX |
| 21 | i16 | LY (down positive) |
| 23 | i16 | RX |
| 25 | i16 | RY |
| 27 | u8 | LT |
| 28 | u8 | RT |
| 29 | 3 bytes | Zero reserved |
| 32 | 16 bytes | HMAC tag |

Axes range -32767..32767. Triggers 0..255. Bits 0..12: A, B, X, Y, LB, RB, Back, Start, L3, R3, Home, LT digital, RT digital. Remaining bits reserved. Bluetooth HID uses report ID 1 and the same 13-byte controller state at offsets 16–28. Hat high nibble is padding. Host-specific mappings may differ.
