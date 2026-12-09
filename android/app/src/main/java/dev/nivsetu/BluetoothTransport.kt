package dev.nivsetu

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.annotation.SuppressLint
import java.util.concurrent.Executor

@SuppressLint("MissingPermission")
class BluetoothTransport(
    private val context: Context,
    private val adapter: BluetoothAdapter,
    private val status: (String) -> Unit,
    private val ready: () -> Unit
) : Transport {

    @Volatile
    private var proxy: BluetoothHidDevice? = null

    @Volatile
    private var host: BluetoothDevice? = null

    @Volatile
    private var registered = false

    @Volatile
    private var closed = false

    @Volatile
    private var current = PadState.NEUTRAL


    private val pump = StatePump(

        send = { s ->

            current = s

            val p = proxy
            val h = host

            if (registered && p != null && h != null) {

                // Bluetooth-specific button remapping
                val report = ButtonMap.bluetooth(s)

                if (!p.sendReport(h, 1, report)) {
                    status("Bluetooth · report failed")
                }
            }
        },

        error = {
            status("Bluetooth: $it")
        },

        periodMs = 8,
        idleEvery = 20
    )


    private val callback =
        object : BluetoothHidDevice.Callback() {

            override fun onAppStatusChanged(
                pluggedDevice: BluetoothDevice?,
                isRegistered: Boolean
            ) {

                if (closed) return

                registered = isRegistered

                if (isRegistered) {

                    status("Bluetooth · ready to pair")
                    ready()

                } else {

                    host = null

                    status(
                        "Bluetooth · registration lost; reopen mode"
                    )
                }
            }


            override fun onConnectionStateChanged(
                device: BluetoothDevice,
                state: Int
            ) {

                if (closed) return

                when (state) {

                    BluetoothProfile.STATE_CONNECTED -> {

                        host = device

                        current = PadState.NEUTRAL

                        pump.update(PadState.NEUTRAL)

                        status(
                            "Bluetooth · connected to " +
                                    (device.name ?: device.address)
                        )
                    }

                    BluetoothProfile.STATE_DISCONNECTED -> {

                        if (host == device) {

                            host = null

                            current = PadState.NEUTRAL

                            pump.update(PadState.NEUTRAL)

                            status(
                                "Bluetooth · disconnected"
                            )
                        }
                    }

                    BluetoothProfile.STATE_CONNECTING -> {

                        status("Bluetooth · connecting")
                    }
                }
            }


            override fun onGetReport(
                device: BluetoothDevice,
                type: Byte,
                id: Byte,
                bufferSize: Int
            ) {

                if (type.toInt() == 1 &&
                    id.toInt() == 1
                ) {

                    // GET_REPORT must use the same mapping
                    // as ordinary transmitted reports.

                    proxy?.replyReport(
                        device,
                        type,
                        id,
                        ButtonMap.bluetooth(current)
                    )

                } else {

                    proxy?.reportError(
                        device,
                        BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID
                    )
                }
            }
        }


    private val listener =
        object : BluetoothProfile.ServiceListener {

            override fun onServiceConnected(
                profile: Int,
                service: BluetoothProfile
            ) {

                val hid = service as BluetoothHidDevice

                if (closed) {

                    adapter.closeProfileProxy(profile, hid)

                    return
                }

                proxy = hid

                try {

                    val sdp =
                        BluetoothHidDeviceAppSdpSettings(
                            "Niv-Setu",
                            "Nivesh Setu game controller",
                            "Niv-Setu",
                            BluetoothHidDevice.SUBCLASS2_GAMEPAD,
                            HidDescriptor.bytes
                        )

                    val success = hid.registerApp(
                        sdp,
                        null,
                        null,
                        Executor { r ->
                            context.mainExecutor.execute(r)
                        },
                        callback
                    )

                    if (!success) {

                        status(
                            "Bluetooth · HID registration rejected"
                        )
                    }

                } catch (e: Exception) {

                    status("Bluetooth: ${e.message}")
                }
            }


            override fun onServiceDisconnected(
                profile: Int
            ) {

                proxy = null
                host = null
                registered = false

                current = PadState.NEUTRAL

                if (!closed) {

                    status("Bluetooth · profile unavailable")
                }
            }
        }


    init {

        val available = adapter.getProfileProxy(
            context,
            listener,
            BluetoothProfile.HID_DEVICE
        )

        if (!available) {

            status(
                "Bluetooth HID not available on this phone"
            )
        }
    }


    fun connect(device: BluetoothDevice): Boolean {

        return registered &&
                proxy?.connect(device) == true
    }


    override fun update(s: PadState) {

        if (!closed) {
            pump.update(s)
        }
    }


    override fun close() {

        if (closed) return

        closed = true

        pump.close {

            val p = proxy
            val h = host

            try {

                if (h != null) {

                    p?.disconnect(h)
                }

                p?.unregisterApp()

            } catch (_: Exception) {

            } finally {

                if (p != null) {

                    adapter.closeProfileProxy(
                        BluetoothProfile.HID_DEVICE,
                        p
                    )
                }

                proxy = null
                host = null
                registered = false

                current = PadState.NEUTRAL
            }
        }
    }
}






//package dev.nivsetu
//
//import android.bluetooth.BluetoothAdapter
//import android.bluetooth.BluetoothDevice
//import android.bluetooth.BluetoothHidDevice
//import android.bluetooth.BluetoothHidDeviceAppSdpSettings
//import android.bluetooth.BluetoothProfile
//import android.content.Context
//import android.annotation.SuppressLint
//import java.util.concurrent.Executor
//
//@SuppressLint("MissingPermission")
//class BluetoothTransport(private val context: Context, private val adapter: BluetoothAdapter,
//                         private val status: (String) -> Unit, private val ready: () -> Unit) : Transport {
//    @Volatile private var proxy: BluetoothHidDevice? = null
//    @Volatile private var host: BluetoothDevice? = null
//    @Volatile private var registered = false
//    @Volatile private var closed = false
//    @Volatile private var current = PadState.NEUTRAL
//    private val pump = StatePump({ s ->
//        current = s
//        val p = proxy; val h = host
//        if (registered && p != null && h != null && !p.sendReport(h,1,s.report())) status("Bluetooth · report failed")
//    }, { status("Bluetooth: $it") }, periodMs=8, idleEvery=20)
//    private val callback = object : BluetoothHidDevice.Callback() {
//        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
//            if (closed) return
//            registered = isRegistered
//            if (isRegistered) { status("Bluetooth · ready to pair"); ready() }
//            else { host=null; status("Bluetooth · registration lost; reopen mode") }
//        }
//        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
//            if (closed) return
//            when(state) {
//                BluetoothProfile.STATE_CONNECTED -> { host=device; pump.update(PadState.NEUTRAL); status("Bluetooth · connected to ${device.name ?: device.address}") }
//                BluetoothProfile.STATE_DISCONNECTED -> if (host==device) { host=null; pump.update(PadState.NEUTRAL); status("Bluetooth · disconnected; reconnect or pair") }
//                BluetoothProfile.STATE_CONNECTING -> status("Bluetooth · connecting")
//            }
//        }
//        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
//            if (type.toInt()==1 && id.toInt()==1) proxy?.replyReport(device,type,id,current.report())
//            else proxy?.reportError(device,BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
//        }
//    }
//    private val listener = object : BluetoothProfile.ServiceListener {
//        override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
//            val hid=service as BluetoothHidDevice
//            if (closed) { adapter.closeProfileProxy(profile,hid); return }
//            proxy=hid
//            try {
//                val sdp=BluetoothHidDeviceAppSdpSettings("Niv-Setu","Nivesh Setu game controller","Niv-Setu",BluetoothHidDevice.SUBCLASS2_GAMEPAD,HidDescriptor.bytes)
//                if (!hid.registerApp(sdp,null,null,Executor { r -> context.mainExecutor.execute(r) },callback)) status("Bluetooth · HID registration rejected")
//            } catch(e:Exception) { status("Bluetooth: ${e.message}") }
//        }
//        override fun onServiceDisconnected(profile: Int) { proxy=null; host=null; registered=false; if(!closed)status("Bluetooth · profile unavailable") }
//    }
//    init { if(!adapter.getProfileProxy(context,listener,BluetoothProfile.HID_DEVICE)) status("Bluetooth HID not available on this phone") }
//    fun connect(device: BluetoothDevice): Boolean = registered && proxy?.connect(device)==true
//    override fun update(s: PadState) = pump.update(s)
//    override fun close() {
//        if(closed)return
//        closed=true
//        pump.close {
//            val p=proxy; val h=host
//            try { if(h!=null)p?.disconnect(h); p?.unregisterApp() } catch(_:Exception){}
//            finally { if(p!=null)adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE,p); proxy=null; host=null; registered=false }
//        }
//    }
//}







//package dev.nivsetu
//
//import android.bluetooth.BluetoothAdapter
//import android.bluetooth.BluetoothDevice
//import android.bluetooth.BluetoothHidDevice
//import android.bluetooth.BluetoothHidDeviceAppSdpSettings
//import android.bluetooth.BluetoothProfile
//import android.content.Context
//import android.annotation.SuppressLint
//import java.util.concurrent.Executor
//
//@SuppressLint("MissingPermission")
//class BluetoothTransport(
//    private val context: Context,
//    private val adapter: BluetoothAdapter,
//    private val status: (String) -> Unit,
//    private val ready: () -> Unit
//) : Transport {
//
//    @Volatile
//    private var proxy: BluetoothHidDevice? = null
//
//    @Volatile
//    private var host: BluetoothDevice? = null
//
//    @Volatile
//    private var registered = false
//
//    @Volatile
//    private var closed = false
//
//    @Volatile
//    private var current = PadState.NEUTRAL
//
//
//    private val pump = StatePump(
//
//        send = { s ->
//
//            current = s
//
//            val p = proxy
//            val h = host
//
//            if (registered && p != null && h != null) {
//
//                // Bluetooth-specific button remapping
//                val report = BluetoothReport.encode(s)
//
//                if (!p.sendReport(h, 1, report)) {
//                    status("Bluetooth · report failed")
//                }
//            }
//        },
//
//        error = {
//            status("Bluetooth: $it")
//        },
//
//        periodMs = 8,
//        idleEvery = 20
//    )
//
//
//    private val callback =
//        object : BluetoothHidDevice.Callback() {
//
//            override fun onAppStatusChanged(
//                pluggedDevice: BluetoothDevice?,
//                isRegistered: Boolean
//            ) {
//
//                if (closed) return
//
//                registered = isRegistered
//
//                if (isRegistered) {
//
//                    status("Bluetooth · ready to pair")
//                    ready()
//
//                } else {
//
//                    host = null
//
//                    status(
//                        "Bluetooth · registration lost; reopen mode"
//                    )
//                }
//            }
//
//
//            override fun onConnectionStateChanged(
//                device: BluetoothDevice,
//                state: Int
//            ) {
//
//                if (closed) return
//
//                when (state) {
//
//                    BluetoothProfile.STATE_CONNECTED -> {
//
//                        host = device
//
//                        current = PadState.NEUTRAL
//
//                        pump.update(PadState.NEUTRAL)
//
//                        status(
//                            "Bluetooth · connected to " +
//                                    (device.name ?: device.address)
//                        )
//                    }
//
//                    BluetoothProfile.STATE_DISCONNECTED -> {
//
//                        if (host == device) {
//
//                            host = null
//
//                            current = PadState.NEUTRAL
//
//                            pump.update(PadState.NEUTRAL)
//
//                            status(
//                                "Bluetooth · disconnected"
//                            )
//                        }
//                    }
//
//                    BluetoothProfile.STATE_CONNECTING -> {
//
//                        status("Bluetooth · connecting")
//                    }
//                }
//            }
//
//
//            override fun onGetReport(
//                device: BluetoothDevice,
//                type: Byte,
//                id: Byte,
//                bufferSize: Int
//            ) {
//
//                if (type.toInt() == 1 &&
//                    id.toInt() == 1
//                ) {
//
//                    // GET_REPORT must use the same mapping
//                    // as ordinary transmitted reports.
//
//                    proxy?.replyReport(
//                        device,
//                        type,
//                        id,
//                        BluetoothReport.encode(current)
//                    )
//
//                } else {
//
//                    proxy?.reportError(
//                        device,
//                        BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID
//                    )
//                }
//            }
//        }
//
//
//    private val listener =
//        object : BluetoothProfile.ServiceListener {
//
//            override fun onServiceConnected(
//                profile: Int,
//                service: BluetoothProfile
//            ) {
//
//                val hid = service as BluetoothHidDevice
//
//                if (closed) {
//
//                    adapter.closeProfileProxy(profile, hid)
//
//                    return
//                }
//
//                proxy = hid
//
//                try {
//
//                    val sdp =
//                        BluetoothHidDeviceAppSdpSettings(
//                            "Niv-Setu",
//                            "Nivesh Setu game controller",
//                            "Niv-Setu",
//                            BluetoothHidDevice.SUBCLASS2_GAMEPAD,
//                            HidDescriptor.bytes
//                        )
//
//                    val success = hid.registerApp(
//                        sdp,
//                        null,
//                        null,
//                        Executor { r ->
//                            context.mainExecutor.execute(r)
//                        },
//                        callback
//                    )
//
//                    if (!success) {
//
//                        status(
//                            "Bluetooth · HID registration rejected"
//                        )
//                    }
//
//                } catch (e: Exception) {
//
//                    status("Bluetooth: ${e.message}")
//                }
//            }
//
//
//            override fun onServiceDisconnected(
//                profile: Int
//            ) {
//
//                proxy = null
//                host = null
//                registered = false
//
//                current = PadState.NEUTRAL
//
//                if (!closed) {
//
//                    status("Bluetooth · profile unavailable")
//                }
//            }
//        }
//
//
//    init {
//
//        val available = adapter.getProfileProxy(
//            context,
//            listener,
//            BluetoothProfile.HID_DEVICE
//        )
//
//        if (!available) {
//
//            status(
//                "Bluetooth HID not available on this phone"
//            )
//        }
//    }
//
//
//    fun connect(device: BluetoothDevice): Boolean {
//
//        return registered &&
//                proxy?.connect(device) == true
//    }
//
//
//    override fun update(s: PadState) {
//
//        if (!closed) {
//            pump.update(s)
//        }
//    }
//
//
//    override fun close() {
//
//        if (closed) return
//
//        closed = true
//
//        pump.close {
//
//            val p = proxy
//            val h = host
//
//            try {
//
//                if (h != null) {
//
//                    p?.disconnect(h)
//                }
//
//                p?.unregisterApp()
//
//            } catch (_: Exception) {
//
//            } finally {
//
//                if (p != null) {
//
//                    adapter.closeProfileProxy(
//                        BluetoothProfile.HID_DEVICE,
//                        p
//                    )
//                }
//
//                proxy = null
//                host = null
//                registered = false
//
//                current = PadState.NEUTRAL
//            }
//        }
//    }
//}
//
//
//
//
//
//
////package dev.nivsetu
////
////import android.bluetooth.BluetoothAdapter
////import android.bluetooth.BluetoothDevice
////import android.bluetooth.BluetoothHidDevice
////import android.bluetooth.BluetoothHidDeviceAppSdpSettings
////import android.bluetooth.BluetoothProfile
////import android.content.Context
////import android.annotation.SuppressLint
////import java.util.concurrent.Executor
////
////@SuppressLint("MissingPermission")
////class BluetoothTransport(private val context: Context, private val adapter: BluetoothAdapter,
////                         private val status: (String) -> Unit, private val ready: () -> Unit) : Transport {
////    @Volatile private var proxy: BluetoothHidDevice? = null
////    @Volatile private var host: BluetoothDevice? = null
////    @Volatile private var registered = false
////    @Volatile private var closed = false
////    @Volatile private var current = PadState.NEUTRAL
////    private val pump = StatePump({ s ->
////        current = s
////        val p = proxy; val h = host
////        if (registered && p != null && h != null && !p.sendReport(h,1,s.report())) status("Bluetooth · report failed")
////    }, { status("Bluetooth: $it") }, periodMs=8, idleEvery=20)
////    private val callback = object : BluetoothHidDevice.Callback() {
////        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
////            if (closed) return
////            registered = isRegistered
////            if (isRegistered) { status("Bluetooth · ready to pair"); ready() }
////            else { host=null; status("Bluetooth · registration lost; reopen mode") }
////        }
////        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
////            if (closed) return
////            when(state) {
////                BluetoothProfile.STATE_CONNECTED -> { host=device; pump.update(PadState.NEUTRAL); status("Bluetooth · connected to ${device.name ?: device.address}") }
////                BluetoothProfile.STATE_DISCONNECTED -> if (host==device) { host=null; pump.update(PadState.NEUTRAL); status("Bluetooth · disconnected; reconnect or pair") }
////                BluetoothProfile.STATE_CONNECTING -> status("Bluetooth · connecting")
////            }
////        }
////        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
////            if (type.toInt()==1 && id.toInt()==1) proxy?.replyReport(device,type,id,current.report())
////            else proxy?.reportError(device,BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
////        }
////    }
////    private val listener = object : BluetoothProfile.ServiceListener {
////        override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
////            val hid=service as BluetoothHidDevice
////            if (closed) { adapter.closeProfileProxy(profile,hid); return }
////            proxy=hid
////            try {
////                val sdp=BluetoothHidDeviceAppSdpSettings("Niv-Setu","Nivesh Setu game controller","Niv-Setu",BluetoothHidDevice.SUBCLASS2_GAMEPAD,HidDescriptor.bytes)
////                if (!hid.registerApp(sdp,null,null,Executor { r -> context.mainExecutor.execute(r) },callback)) status("Bluetooth · HID registration rejected")
////            } catch(e:Exception) { status("Bluetooth: ${e.message}") }
////        }
////        override fun onServiceDisconnected(profile: Int) { proxy=null; host=null; registered=false; if(!closed)status("Bluetooth · profile unavailable") }
////    }
////    init { if(!adapter.getProfileProxy(context,listener,BluetoothProfile.HID_DEVICE)) status("Bluetooth HID not available on this phone") }
////    fun connect(device: BluetoothDevice): Boolean = registered && proxy?.connect(device)==true
////    override fun update(s: PadState) = pump.update(s)
////    override fun close() {
////        if(closed)return
////        closed=true
////        pump.close {
////            val p=proxy; val h=host
////            try { if(h!=null)p?.disconnect(h); p?.unregisterApp() } catch(_:Exception){}
////            finally { if(p!=null)adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE,p); proxy=null; host=null; registered=false }
////        }
////    }
////}
