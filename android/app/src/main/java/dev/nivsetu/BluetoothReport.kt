package dev.nivsetu

object BluetoothReport {

//    private val hidBits = intArrayOf(
//        0,   // A
//        1,   // B
//        4,   // X
//        3,   // Y
//        6,   // LB
//        7,   // RB
//        10,  // Back
//        11,  // Start
//        13,  // L3
//        14,  // R3
//        12,  // Home
//        8,   // LT
//        9    // RT
//    )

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

    fun encode(state: PadState): ByteArray {

        var mapped = 0

        for (i in hidBits.indices) {
            if ((state.buttons and (1 shl i)) != 0) {
                mapped = mapped or (1 shl hidBits[i])
            }
        }

        return state.copy(buttons = mapped).report()
    }
}