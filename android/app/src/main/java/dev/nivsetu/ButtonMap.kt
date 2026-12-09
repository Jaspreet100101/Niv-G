package dev.nivsetu

// ONE place for every button-order decision. All four connection modes go through here:
//   Bluetooth HID      -> ButtonMap.bluetooth(state)
//   Wi-Fi UDP          -> ButtonMap.wire(state)   (via Protocol.encode)
//   USB tethering UDP  -> ButtonMap.wire(state)   (same UdpTransport)
//   Direct USB cable   -> ButtonMap.wire(state)   (UsbAccessoryTransport)
//
// Internal bits (PadView/PadLayout): A0 B1 X2 Y3 LB4 RB5 BACK6 START7 L3 8 R3 9 HOME10 LT11 RT12
object ButtonMap {

    // Internal bit -> Bluetooth HID bit (Xbox-style: A1 B2 X4 Y5 LB7 RB8 LT9 RT10 View11 Menu12 Home13 L3 14 R3 15)
    private val hidBits = intArrayOf(
        0,   // A
        1,   // B
        3,   // X
        4,   // Y
        6,   // LB
        7,   // RB
        10,  // Back
        11,  // Start
        13,  // L3
        14,  // R3
        12,  // Home
        8,   // LT
        9    // RT
    )

    // Set true if the laptop receiver reads X and Y the other way round.
    // Flip this ONE flag instead of touching any transport.
    private const val WIRE_SWAP_XY = true

    fun bluetooth(state: PadState): ByteArray {
        var mapped = 0
        for (i in hidBits.indices) {
            if ((state.buttons and (1 shl i)) != 0) mapped = mapped or (1 shl hidBits[i])
        }
        return state.copy(buttons = mapped).report()
    }

    fun wire(state: PadState): ByteArray {
        if (!WIRE_SWAP_XY) return state.report()
        val x = (state.buttons shr 2) and 1
        val y = (state.buttons shr 3) and 1
        val b = (state.buttons and 0b1100.inv()) or (x shl 3) or (y shl 2)
        return state.copy(buttons = b).report()
    }
}