package dev.nivsetu

import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class UsbAccessoryTransport(
    manager: UsbManager,
    accessory: UsbAccessory,
    private val status: (String) -> Unit
) : Transport {

    private val descriptor =
        manager.openAccessory(accessory)
            ?: throw IOException("Unable to open USB accessory")

    private val stream =
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor)

    private val failed = AtomicBoolean(false)
    private val announced = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)

    private val magic = byteArrayOf(
        0x4E, // N
        0x49, // I
        0x56, // V
        0x55  // U
    )

    private val pump = StatePump(
        send = ::send,
        error = { status("USB: $it") },
        periodMs = 4,
        idleEvery = 12
    )

    private fun send(state: PadState) {

        if (failed.get()) return

        try {

            // 4-byte magic + 13-byte controller report
            val packet = magic + ButtonMap.wire(state)

            stream.write(packet)

            if (announced.compareAndSet(false, true)) {
                status("Direct USB · sending")
            }

        } catch (e: IOException) {

            failed.set(true)

            runCatching {
                stream.close()
            }

            status("USB · disconnected: ${e.message}")
        }
    }

    override fun update(s: PadState) {
        if (!closed.get()) {
            pump.update(s)
        }
    }

    override fun close() {

        if (!closed.compareAndSet(false, true)) return

        pump.close {
            runCatching {
                stream.close()
            }
        }
    }
}









//package dev.nivsetu
//
//import android.hardware.usb.UsbAccessory
//import android.hardware.usb.UsbManager
//import android.os.ParcelFileDescriptor
//import java.io.IOException
//import java.util.concurrent.atomic.AtomicBoolean
//
//class UsbAccessoryTransport(
//    manager: UsbManager,
//    accessory: UsbAccessory,
//    private val status: (String) -> Unit
//) : Transport {
//
//    private val descriptor =
//        manager.openAccessory(accessory)
//            ?: throw IOException("Unable to open USB accessory")
//
//    private val stream =
//        ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
//
//    private val failed = AtomicBoolean(false)
//    private val announced = AtomicBoolean(false)
//    private val closed = AtomicBoolean(false)
//
//    private val magic = byteArrayOf(
//        0x4E, // N
//        0x49, // I
//        0x56, // V
//        0x55  // U
//    )
//
//    private val pump = StatePump(
//        send = ::send,
//        error = { status("USB: $it") },
//        periodMs = 4,
//        idleEvery = 12
//    )
//
//    private fun send(state: PadState) {
//
//        if (failed.get()) return
//
//        try {
//
//            // 4-byte magic + 13-byte controller report
//            val packet = magic + state.report()
//
//            stream.write(packet)
//
//            if (announced.compareAndSet(false, true)) {
//                status("Direct USB · sending")
//            }
//
//        } catch (e: IOException) {
//
//            failed.set(true)
//
//            runCatching {
//                stream.close()
//            }
//
//            status("USB · disconnected: ${e.message}")
//        }
//    }
//
//    override fun update(s: PadState) {
//        if (!closed.get()) {
//            pump.update(s)
//        }
//    }
//
//    override fun close() {
//
//        if (!closed.compareAndSet(false, true)) return
//
//        pump.close {
//            runCatching {
//                stream.close()
//            }
//        }
//    }
//}