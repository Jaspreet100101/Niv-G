package dev.nivsetu

import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToInt

data class PadState(val buttons: Int = 0, val hat: Int = 8, val lx: Int = 0, val ly: Int = 0,
                    val rx: Int = 0, val ry: Int = 0, val lt: Int = 0, val rt: Int = 0) {
    companion object { val NEUTRAL = PadState() }
    fun report(): ByteArray = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN).apply {
        putShort(buttons.toShort()); put(hat.toByte()); putShort(lx.toShort()); putShort(ly.toShort())
        putShort(rx.toShort()); putShort(ry.toShort()); put(lt.toByte()); put(rt.toByte())
    }.array()
    fun edgesDiffer(other: PadState) = buttons != other.buttons || hat != other.hat ||
            (lt == 0) != (other.lt == 0) || (rt == 0) != (other.rt == 0)
}
object Protocol {
    const val PORT = 42820
    const val SIZE = 48
    fun parseKey(s: String): ByteArray {
        require(s.length == 64 && s.all { it in "0123456789abcdefABCDEF" }) { "Use the receiver's 64-character hex key" }
        return ByteArray(32) { s.substring(it*2,it*2+2).toInt(16).toByte() }
    }
    fun mac(key: ByteArray): Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key,"HmacSHA256")) }
    fun encode(state: PadState, session: Long, seq: Int, mac: Mac): ByteArray {
        val b = ByteBuffer.allocate(SIZE).order(ByteOrder.LITTLE_ENDIAN)
        b.put(byteArrayOf(78,73,86,49)); b.putLong(session); b.putInt(seq); b.put(ButtonMap.wire(state)); b.put(byteArrayOf(0,0,0))
        mac.update(b.array(),0,32); b.put(mac.doFinal(),0,16); return b.array()
    }
    fun axis(v: Float) = (v.coerceIn(-1f,1f)*32767).roundToInt()
}
// Report ID 1. 16 buttons, 8-way hat (8 = null), signed 16-bit X/Y/Rx/Ry, unsigned 8-bit Z/Rz.
//object HidDescriptor {
//    val bytes = intArrayOf(
//        0x05,0x01,0x09,0x05,0xA1,0x01,0x85,0x01,
//        0x05,0x09,0x19,0x01,0x29,0x10,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x10,0x81,0x02,
//        0x05,0x01,0x09,0x39,0x15,0x00,0x25,0x07,0x35,0x00,0x46,0x3B,0x01,0x65,0x14,0x75,0x04,0x95,0x01,0x81,0x42,
//        0x65,0x00,0x35,0x00,0x45,0x00,0x75,0x04,0x95,0x01,0x81,0x03,
//        0x09,0x30,0x09,0x31,0x09,0x33,0x09,0x34,0x16,0x01,0x80,0x26,0xFF,0x7F,0x75,0x10,0x95,0x04,0x81,0x02,
//        0x09,0x32,0x09,0x35,0x15,0x00,0x26,0xFF,0x00,0x75,0x08,0x95,0x02,0x81,0x02,0xC0
//    ).map { it.toByte() }.toByteArray()
//}
//object HidDescriptor {
//
//    val bytes = intArrayOf(
//
//        // Generic Desktop - Gamepad
//        0x05, 0x01,
//        0x09, 0x05,
//        0xA1, 0x01,
//
//        // Report ID
//        0x85, 0x01,
//
//        // Button usage page
//        0x05, 0x09,
//
//        // Explicit button mapping.
//        // Order MUST match PadState.buttons.
//
//        0x09, 0x01, // A
//        0x09, 0x02, // B
//        0x09, 0x05, // X - West
//        0x09, 0x04, // Y - North
//
//        0x09, 0x07, // LB
//        0x09, 0x08, // RB
//
//        0x09, 0x0B, // Back
//        0x09, 0x0C, // Start
//
//        0x09, 0x0E, // L3
//        0x09, 0x0F, // R3
//
//        0x09, 0x0D, // Home
//
//        0x09, 0x09, // LT digital
//        0x09, 0x0A, // RT digital
//
//        // 13 active button bits
//        0x15, 0x00,
//        0x25, 0x01,
//        0x75, 0x01,
//        0x95, 0x0D,
//        0x81, 0x02,
//
//        // 3 padding bits
//        0x75, 0x03,
//        0x95, 0x01,
//        0x81, 0x03,
//
//        // D-pad / hat switch
//        0x05, 0x01,
//        0x09, 0x39,
//        0x15, 0x00,
//        0x25, 0x07,
//        0x35, 0x00,
//        0x46, 0x3B, 0x01,
//        0x65, 0x14,
//        0x75, 0x04,
//        0x95, 0x01,
//        0x81, 0x42,
//
//        // Hat padding
//        0x65, 0x00,
//        0x35, 0x00,
//        0x45, 0x00,
//        0x75, 0x04,
//        0x95, 0x01,
//        0x81, 0x03,
//
//        // Left and right analog sticks
//        0x09, 0x30, // LX
//        0x09, 0x31, // LY
//        0x09, 0x33, // RX
//        0x09, 0x34, // RY
//
//        // Signed 16-bit axis range
//        0x16, 0x01, 0x80,
//        0x26, 0xFF, 0x7F,
//        0x75, 0x10,
//        0x95, 0x04,
//        0x81, 0x02,
//
//        // Analog triggers
//        0x09, 0x32, // LT
//        0x09, 0x35, // RT
//
//        // Unsigned 8-bit trigger range
//        0x15, 0x00,
//        0x26, 0xFF, 0x00,
//        0x75, 0x08,
//        0x95, 0x02,
//        0x81, 0x02,
//
//        // End collection
//        0xC0
//
//    ).map { it.toByte() }.toByteArray()
//
//}
//object BluetoothReport {
//
//    // Internal Niv-Setu button bit -> Bluetooth HID bit
//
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
//
//    fun encode(state: PadState): ByteArray {
//
//        var mapped = 0
//
//        for (i in hidBits.indices) {
//
//            if ((state.buttons and (1 shl i)) != 0) {
//
//                mapped = mapped or (1 shl hidBits[i])
//            }
//        }
//
//        return state.copy(
//            buttons = mapped
//        ).report()
//    }
//}


object HidDescriptor {

    val bytes = intArrayOf(

        // Generic Desktop - Gamepad
        0x05, 0x01,
        0x09, 0x05,
        0xA1, 0x01,

        // Report ID 1
        0x85, 0x01,

        // 16 sequential HID buttons
        0x05, 0x09,
        0x19, 0x01,
        0x29, 0x10,
        0x15, 0x00,
        0x25, 0x01,
        0x75, 0x01,
        0x95, 0x10,
        0x81, 0x02,

        // D-pad / hat switch
        0x05, 0x01,
        0x09, 0x39,
        0x15, 0x00,
        0x25, 0x07,
        0x35, 0x00,
        0x46, 0x3B, 0x01,
        0x65, 0x14,
        0x75, 0x04,
        0x95, 0x01,
        0x81, 0x42,

        // Hat padding
        0x65, 0x00,
        0x35, 0x00,
        0x45, 0x00,
        0x75, 0x04,
        0x95, 0x01,
        0x81, 0x03,

        // Left and right analog sticks
        0x09, 0x30,
        0x09, 0x31,
        0x09, 0x33,
        0x09, 0x34,

        // Signed 16-bit values
        0x16, 0x01, 0x80,
        0x26, 0xFF, 0x7F,
        0x75, 0x10,
        0x95, 0x04,
        0x81, 0x02,

        // Analog triggers
        0x09, 0x32,
        0x09, 0x35,

        // Unsigned 8-bit values
        0x15, 0x00,
        0x26, 0xFF, 0x00,
        0x75, 0x08,
        0x95, 0x02,
        0x81, 0x02,

        // End collection
        0xC0

    ).map { it.toByte() }.toByteArray()
}









//package dev.nivsetu
//
//import java.nio.ByteBuffer
//import java.nio.ByteOrder
//import javax.crypto.Mac
//import javax.crypto.spec.SecretKeySpec
//import kotlin.math.roundToInt
//
//data class PadState(val buttons: Int = 0, val hat: Int = 8, val lx: Int = 0, val ly: Int = 0,
//                    val rx: Int = 0, val ry: Int = 0, val lt: Int = 0, val rt: Int = 0) {
//    companion object { val NEUTRAL = PadState() }
//    fun report(): ByteArray = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN).apply {
//        putShort(buttons.toShort()); put(hat.toByte()); putShort(lx.toShort()); putShort(ly.toShort())
//        putShort(rx.toShort()); putShort(ry.toShort()); put(lt.toByte()); put(rt.toByte())
//    }.array()
//    fun edgesDiffer(other: PadState) = buttons != other.buttons || hat != other.hat ||
//        (lt == 0) != (other.lt == 0) || (rt == 0) != (other.rt == 0)
//}
//object Protocol {
//    const val PORT = 42820
//    const val SIZE = 48
//
//    fun swapXY(): PadState {
//        val x = (buttons shr 2) and 1
//        val y = (buttons shr 3) and 1
//        return copy(buttons = (buttons and 0b1100.inv()) or (x shl 3) or (y shl 2))
//    }
//    fun parseKey(s: String): ByteArray {
//        require(s.length == 64 && s.all { it in "0123456789abcdefABCDEF" }) { "Use the receiver's 64-character hex key" }
//        return ByteArray(32) { s.substring(it*2,it*2+2).toInt(16).toByte() }
//    }
//    fun mac(key: ByteArray): Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key,"HmacSHA256")) }
//    fun encode(state: PadState, session: Long, seq: Int, mac: Mac): ByteArray {
//        val b = ByteBuffer.allocate(SIZE).order(ByteOrder.LITTLE_ENDIAN)
//        // before
//        b.put(state.report())
//// after
//        b.put(state.swapXY().report())
//        b.put(byteArrayOf(78,73,86,49)); b.putLong(session); b.putInt(seq); b.put(state.report()); b.put(byteArrayOf(0,0,0))
//        mac.update(b.array(),0,32); b.put(mac.doFinal(),0,16); return b.array()
//    }
//    fun axis(v: Float) = (v.coerceIn(-1f,1f)*32767).roundToInt()
//}
//// Report ID 1. 16 buttons, 8-way hat (8 = null), signed 16-bit X/Y/Rx/Ry, unsigned 8-bit Z/Rz.
////object HidDescriptor {
////    val bytes = intArrayOf(
////        0x05,0x01,0x09,0x05,0xA1,0x01,0x85,0x01,
////        0x05,0x09,0x19,0x01,0x29,0x10,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x10,0x81,0x02,
////        0x05,0x01,0x09,0x39,0x15,0x00,0x25,0x07,0x35,0x00,0x46,0x3B,0x01,0x65,0x14,0x75,0x04,0x95,0x01,0x81,0x42,
////        0x65,0x00,0x35,0x00,0x45,0x00,0x75,0x04,0x95,0x01,0x81,0x03,
////        0x09,0x30,0x09,0x31,0x09,0x33,0x09,0x34,0x16,0x01,0x80,0x26,0xFF,0x7F,0x75,0x10,0x95,0x04,0x81,0x02,
////        0x09,0x32,0x09,0x35,0x15,0x00,0x26,0xFF,0x00,0x75,0x08,0x95,0x02,0x81,0x02,0xC0
////    ).map { it.toByte() }.toByteArray()
////}
////object HidDescriptor {
////
////    val bytes = intArrayOf(
////
////        // Generic Desktop - Gamepad
////        0x05, 0x01,
////        0x09, 0x05,
////        0xA1, 0x01,
////
////        // Report ID
////        0x85, 0x01,
////
////        // Button usage page
////        0x05, 0x09,
////
////        // Explicit button mapping.
////        // Order MUST match PadState.buttons.
////
////        0x09, 0x01, // A
////        0x09, 0x02, // B
////        0x09, 0x05, // X - West
////        0x09, 0x04, // Y - North
////
////        0x09, 0x07, // LB
////        0x09, 0x08, // RB
////
////        0x09, 0x0B, // Back
////        0x09, 0x0C, // Start
////
////        0x09, 0x0E, // L3
////        0x09, 0x0F, // R3
////
////        0x09, 0x0D, // Home
////
////        0x09, 0x09, // LT digital
////        0x09, 0x0A, // RT digital
////
////        // 13 active button bits
////        0x15, 0x00,
////        0x25, 0x01,
////        0x75, 0x01,
////        0x95, 0x0D,
////        0x81, 0x02,
////
////        // 3 padding bits
////        0x75, 0x03,
////        0x95, 0x01,
////        0x81, 0x03,
////
////        // D-pad / hat switch
////        0x05, 0x01,
////        0x09, 0x39,
////        0x15, 0x00,
////        0x25, 0x07,
////        0x35, 0x00,
////        0x46, 0x3B, 0x01,
////        0x65, 0x14,
////        0x75, 0x04,
////        0x95, 0x01,
////        0x81, 0x42,
////
////        // Hat padding
////        0x65, 0x00,
////        0x35, 0x00,
////        0x45, 0x00,
////        0x75, 0x04,
////        0x95, 0x01,
////        0x81, 0x03,
////
////        // Left and right analog sticks
////        0x09, 0x30, // LX
////        0x09, 0x31, // LY
////        0x09, 0x33, // RX
////        0x09, 0x34, // RY
////
////        // Signed 16-bit axis range
////        0x16, 0x01, 0x80,
////        0x26, 0xFF, 0x7F,
////        0x75, 0x10,
////        0x95, 0x04,
////        0x81, 0x02,
////
////        // Analog triggers
////        0x09, 0x32, // LT
////        0x09, 0x35, // RT
////
////        // Unsigned 8-bit trigger range
////        0x15, 0x00,
////        0x26, 0xFF, 0x00,
////        0x75, 0x08,
////        0x95, 0x02,
////        0x81, 0x02,
////
////        // End collection
////        0xC0
////
////    ).map { it.toByte() }.toByteArray()
////
////}
////object BluetoothReport {
////
////    // Internal Niv-Setu button bit -> Bluetooth HID bit
////
////    private val hidBits = intArrayOf(
////        0,   // A
////        1,   // B
////        4,   // X
////        3,   // Y
////        6,   // LB
////        7,   // RB
////        10,  // Back
////        11,  // Start
////        13,  // L3
////        14,  // R3
////        12,  // Home
////        8,   // LT
////        9    // RT
////    )
////
////    fun encode(state: PadState): ByteArray {
////
////        var mapped = 0
////
////        for (i in hidBits.indices) {
////
////            if ((state.buttons and (1 shl i)) != 0) {
////
////                mapped = mapped or (1 shl hidBits[i])
////            }
////        }
////
////        return state.copy(
////            buttons = mapped
////        ).report()
////    }
////}
//
//
//object HidDescriptor {
//
//    val bytes = intArrayOf(
//
//        // Generic Desktop - Gamepad
//        0x05, 0x01,
//        0x09, 0x05,
//        0xA1, 0x01,
//
//        // Report ID 1
//        0x85, 0x01,
//
//        // 16 sequential HID buttons
//        0x05, 0x09,
//        0x19, 0x01,
//        0x29, 0x10,
//        0x15, 0x00,
//        0x25, 0x01,
//        0x75, 0x01,
//        0x95, 0x10,
//        0x81, 0x02,
//
//        // D-pad / hat switch
//        0x05, 0x01,
//        0x09, 0x39,
//        0x15, 0x00,
//        0x25, 0x07,
//        0x35, 0x00,
//        0x46, 0x3B, 0x01,
//        0x65, 0x14,
//        0x75, 0x04,
//        0x95, 0x01,
//        0x81, 0x42,
//
//        // Hat padding
//        0x65, 0x00,
//        0x35, 0x00,
//        0x45, 0x00,
//        0x75, 0x04,
//        0x95, 0x01,
//        0x81, 0x03,
//
//        // Left and right analog sticks
//        0x09, 0x30,
//        0x09, 0x31,
//        0x09, 0x33,
//        0x09, 0x34,
//
//        // Signed 16-bit values
//        0x16, 0x01, 0x80,
//        0x26, 0xFF, 0x7F,
//        0x75, 0x10,
//        0x95, 0x04,
//        0x81, 0x02,
//
//        // Analog triggers
//        0x09, 0x32,
//        0x09, 0x35,
//
//        // Unsigned 8-bit values
//        0x15, 0x00,
//        0x26, 0xFF, 0x00,
//        0x75, 0x08,
//        0x95, 0x02,
//        0x81, 0x02,
//
//        // End collection
//        0xC0
//
//    ).map { it.toByte() }.toByteArray()
//}