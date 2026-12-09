package dev.nivsetu

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Button
import android.widget.Switch
import java.util.concurrent.Executors
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager

class MainActivity : Activity() {




    private val usbPermissionAction =
        "dev.nivsetu.USB_PERMISSION"

    private val usbManager: UsbManager
        get() = getSystemService(Context.USB_SERVICE) as UsbManager

    private var usbGeneration: Int? = null

    private fun findUsbAccessory(): UsbAccessory? {

        return usbManager.accessoryList?.firstOrNull {
            it.manufacturer == "Niv-Setu" &&
                    it.model == "Gamepad"
        }
    }

    private lateinit var pad: PadView
    private var transport: Transport?=null
    private var bluetooth: BluetoothTransport?=null
    private val worker=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private var generation=0
    private var destroyed=false
    private var status="LOCAL TEST · choose connection"
    private val adapter get()=(getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val prefs get()=getSharedPreferences("settings",MODE_PRIVATE)


    private val usbReceiver = object : BroadcastReceiver() {

        override fun onReceive(
            context: Context,
            intent: Intent
        ) {

            when (intent.action) {

                usbPermissionAction -> {

                    val requestGeneration =
                        intent.getIntExtra("generation", -1)

                    if (destroyed ||
                        requestGeneration != generation ||
                        usbGeneration != generation
                    ) {
                        return
                    }

                    val accessory = findUsbAccessory()

                    if (accessory != null &&
                        usbManager.hasPermission(accessory)
                    ) {
                        openUsb(accessory)
                    } else {
                        setStatus("USB · permission denied")
                    }
                }

                UsbManager.ACTION_USB_ACCESSORY_DETACHED -> {

                    if (usbGeneration == generation) {

                        stopTransport()

                        setStatus("USB · cable disconnected")
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun registerUsbReceiver() {

        val filter = IntentFilter().apply {

            addAction(usbPermissionAction)

            addAction(
                UsbManager.ACTION_USB_ACCESSORY_DETACHED
            )
        }

        if (Build.VERSION.SDK_INT >= 33) {

            registerReceiver(
                usbReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )

        } else {

            registerReceiver(usbReceiver, filter)
        }
    }

    private fun startUsb() {

        val accessory = findUsbAccessory()

        if (accessory == null) {

            setStatus("USB · accessory not detected")

            AlertDialog.Builder(this)
                .setTitle("Direct USB")
                .setMessage(
                    "Connect your phone using a USB data cable.\n\n" +
                            "Start the Niv-Setu desktop receiver in USB mode, " +
                            "then select Direct USB again.\n\n" +
                            "USB tethering and USB debugging are not required."
                )
                .setPositiveButton("OK", null)
                .show()

            return
        }

        if (usbGeneration == generation && transport != null) {
            setStatus("Direct USB · already selected")
            return
        }

        stopTransport()

        usbGeneration = generation

        if (usbManager.hasPermission(accessory)) {

            openUsb(accessory)

        } else {

            val permissionIntent = PendingIntent.getBroadcast(
                this,
                generation,
                Intent(usbPermissionAction)
                    .setPackage(packageName)
                    .putExtra("generation", generation),
                PendingIntent.FLAG_IMMUTABLE or
                        PendingIntent.FLAG_UPDATE_CURRENT
            )

            setStatus("USB · requesting permission")

            usbManager.requestPermission(
                accessory,
                permissionIntent
            )
        }
    }

    private fun openUsb(accessory: UsbAccessory) {

        val g = generation

        setStatus("USB · opening accessory")

        worker.execute {

            try {

                val t = UsbAccessoryTransport(
                    usbManager,
                    accessory,
                    callback(g)
                )

                handler.post {

                    if (!destroyed && g == generation) {

                        transport = t

                        pad.reset()

                    } else {

                        t.close()
                    }
                }

            } catch (e: Exception) {

                callback(g)(
                    "USB: ${e.message}"
                )
            }
        }
    }




    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if(Build.VERSION.SDK_INT>=28)window.attributes=window.attributes.apply { layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER }
        pad=PadView(this,{transport?.update(it)},{showMenu()},{showSettings()})
        setContentView(pad); immersive(); setStatus(status)
        registerUsbReceiver()
    }
    @Suppress("DEPRECATION") private fun immersive(){window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE}
    override fun onWindowFocusChanged(hasFocus:Boolean){super.onWindowFocusChanged(hasFocus);if(hasFocus)immersive() else if(::pad.isInitialized)pad.reset()}
    private fun setStatus(s:String){status=s;pad.connection=s;pad.invalidate()}
//    private fun stopTransport(){generation++;pad.reset();transport?.close();transport=null;bluetooth=null;setStatus("LOCAL TEST · choose connection")}

    private fun stopTransport() {

        generation++

        usbGeneration = null

        pad.reset()

        transport?.close()

        transport = null
        bluetooth = null

        setStatus("LOCAL TEST · choose connection")
    }
    private fun callback(g:Int):(String)->Unit = {s->handler.post {if(!destroyed&&g==generation)setStatus(s)}}

//    private fun showMenu(){
//        pad.reset()
//        val options=arrayOf("Bluetooth HID · universal","Wi-Fi / hotspot · Linux","USB tethering · Linux","Bluetooth · discoverable","Bluetooth · connect paired host","Disconnect")
//        AlertDialog.Builder(this).setTitle("NIV-SETU / CONNECTION").setItems(options){_,which-> when(which){
//            0->startBluetooth();1,2->udpDialog(which==2);3->discover();4->paired();5->stopTransport()
//        }}.setNegativeButton("Close",null).show()
//    }
private fun showMenu() {

    pad.reset()

    val options = arrayOf(

        "Direct USB · data cable",

        "Bluetooth HID · universal",

        "Wi-Fi / hotspot · Linux",

        "USB tethering · Linux",

        "Bluetooth · discoverable",

        "Bluetooth · connect paired host",

        "Disconnect"
    )

    AlertDialog.Builder(this)
        .setTitle("NIV-SETU / CONNECTION")
        .setItems(options) { _, which ->

            when (which) {

                0 -> startUsb()

                1 -> startBluetooth()

                2 -> udpDialog(false)

                3 -> udpDialog(true)

                4 -> discover()

                5 -> paired()

                6 -> stopTransport()
            }
        }
        .setNegativeButton("Close", null)
        .show()
}
    private fun showSettings(){
        pad.reset()
        val density=resources.displayMetrics.density
        fun dp(n:Int)=(n*density).toInt()
        val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(12))}
        val scroll=ScrollView(this).apply{addView(content)}
        val dialog=AlertDialog.Builder(this).setTitle("NIV-SETU / SETTINGS").setView(scroll).setPositiveButton("Done",null).create()
        fun heading(text:String){content.addView(TextView(this).apply{this.text=text;setTextColor(0xffffc06d.toInt());textSize=13f;setPadding(0,dp(12),0,dp(3))})}
        fun action(text:String,run:()->Unit){content.addView(Button(this).apply{this.text=text;isAllCaps=false;minHeight=dp(48);setOnClickListener{dialog.dismiss();run()}})}
        fun toggle(text:String,initial:Boolean,change:(Boolean)->Unit){content.addView(Switch(this).apply{this.text=text;isChecked=initial;minHeight=dp(48);setOnCheckedChangeListener{_,checked->change(checked);pad.saveSettings()}})}
        heading("CONTROLLER LAYOUT")
        action("Preset: ${pad.preset.title}"){val choices=LayoutPreset.values();AlertDialog.Builder(this).setTitle("Controller layout").setSingleChoiceItems(choices.map{it.title+"\n"+it.description}.toTypedArray(),choices.indexOf(pad.preset)){d,i->pad.selectPreset(choices[i]);d.dismiss();showSettings()}.setNegativeButton("Back"){_,_->showSettings()}.show()}
        action("Edit layout · drag, resize, opacity"){pad.beginEditor()}
        action("Reset current layout"){AlertDialog.Builder(this).setTitle("Restore this preset?").setMessage("Custom positions and sizes for this preset will be removed.").setPositiveButton("Reset"){_,_->pad.resetLayout();showSettings()}.setNegativeButton("Cancel"){_,_->showSettings()}.show()}
        heading("INPUT BEHAVIOUR")
        action("Triggers: ${pad.triggerMode.title}"){val modes=TriggerMode.values();AlertDialog.Builder(this).setTitle("Trigger behaviour").setSingleChoiceItems(modes.map{it.title}.toTypedArray(),modes.indexOf(pad.triggerMode)){d,i->pad.triggerMode=modes[i];pad.saveSettings();d.dismiss();showSettings()}.setNegativeButton("Back"){_,_->showSettings()}.show()}
        toggle("Floating analog sticks",pad.floating){pad.floating=it}
        toggle("Button gliding (face buttons)",pad.glide){pad.glide=it}
        toggle("Haptic feedback",pad.haptics){pad.haptics=it}
        toggle("Volume keys as triggers (+ RT / − LT)",pad.volumeMapping){pad.volumeMapping=it}
        heading("ABOUT")
        content.addView(TextView(this).apply{text="Nivesh Setu · v0.2.0 UI update\nBluetooth HID / Wi-Fi UDP / USB tethering";textSize=12f;setPadding(0,0,0,dp(8))})
        dialog.show()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(::pad.isInitialized&&hasWindowFocus()&&event.keyCode in listOf(KeyEvent.KEYCODE_VOLUME_UP,KeyEvent.KEYCODE_VOLUME_DOWN)&&event.action in listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP)){
            if(pad.volume(if(event.keyCode==KeyEvent.KEYCODE_VOLUME_UP)"RT" else "LT",event.action==KeyEvent.ACTION_DOWN))return true
        }
        return super.dispatchKeyEvent(event)
    }
    @Suppress("DEPRECATION") override fun onBackPressed(){if(::pad.isInitialized&&pad.isEditing())pad.endEditor(false)else super.onBackPressed()}
    private fun udpDialog(usb:Boolean){
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,8,32,8)}
        val ip=EditText(this).apply{hint="Laptop IPv4 address";setSingleLine(true);setText(prefs.getString(if(usb)"usb_ip" else "wifi_ip",""))}
        val key=EditText(this).apply{hint="64-character receiver key";setSingleLine(true);inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD;setText(prefs.getString("key",""))}
        box.addView(ip);box.addView(key)
        AlertDialog.Builder(this).setTitle(if(usb)"USB tethering" else "Wi-Fi / hotspot").setMessage(if(usb)"Connect the data cable, enable USB tethering in Android settings, and enter the laptop's USB-interface IPv4 address." else "Connect both devices to the same network or your phone hotspot. Enter the laptop IPv4 address.").setView(box).setPositiveButton("Connect"){_,_->
            val host=ip.text.toString().trim();val secret=key.text.toString().trim()
            try{require(host.split('.').let{p->p.size==4&&p.all{it.toIntOrNull()?.let{n->n in 0..255}==true}}){"Enter a valid IPv4 address"};val raw=Protocol.parseKey(secret)
                stopTransport();prefs.edit().putString(if(usb)"usb_ip" else "wifi_ip",host).putString("key",secret).apply();val g=generation;setStatus("UDP · connecting")
                worker.execute { try { val t=UdpTransport(host,raw,callback(g));handler.post{if(!destroyed&&g==generation){transport=t;pad.reset()}else t.close()} }catch(e:Exception){callback(g)("UDP: ${e.message}")} }
            }catch(e:Exception){setStatus(e.message?:"Invalid connection details")}
        }.setNegativeButton("Cancel",null).show()
    }
    private fun permissions():Boolean=Build.VERSION.SDK_INT<31||(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)==PackageManager.PERMISSION_GRANTED)
    @Suppress("MissingPermission") private fun startBluetooth(){
        if(!permissions()){if(Build.VERSION.SDK_INT>=31)requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_ADVERTISE),1);return}
        val a=adapter ?: run{setStatus("No Bluetooth adapter");return}
        if(!a.isEnabled){try{startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),2)}catch(e:Exception){setStatus("Enable Bluetooth in settings")};return}
        stopTransport();val g=generation;setStatus("Bluetooth · registering HID")
        try{val t=BluetoothTransport(this,a,callback(g)){handler.post{if(g==generation&&!destroyed)setStatus("Bluetooth · ready; choose discoverable or paired host")}};bluetooth=t;transport=t}catch(e:Exception){setStatus("Bluetooth: ${e.message}")}
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==1){if(this.permissions())startBluetooth()else setStatus("Bluetooth permissions denied")}}
    @Deprecated("Legacy system activity result") override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode==2&&resultCode==RESULT_OK)startBluetooth()}
    @Suppress("MissingPermission") private fun discover(){if(bluetooth==null||!permissions()){setStatus("Start Bluetooth HID first");return};try{startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120))}catch(e:Exception){setStatus("Discoverability unavailable: ${e.message}")}}
    @Suppress("MissingPermission") private fun paired(){val t=bluetooth?:run{setStatus("Start Bluetooth HID first");return};if(!permissions())return;val devices=adapter?.bondedDevices?.toList().orEmpty();if(devices.isEmpty()){setStatus("No paired devices; use discoverable");return};AlertDialog.Builder(this).setTitle("Paired hosts").setItems(devices.map{it.name?:it.address}.toTypedArray()){_,i->try{if(!t.connect(devices[i]))setStatus("Connection rejected; try pairing from host")}catch(e:Exception){setStatus("Bluetooth: ${e.message}")}}.show()}
    override fun onPause(){if(::pad.isInitialized)pad.reset();super.onPause()}
//    override fun onDestroy(){destroyed=true;stopTransport();worker.shutdown();super.onDestroy()}
override fun onDestroy() {

    destroyed = true

    runCatching {
        unregisterReceiver(usbReceiver)
    }

    stopTransport()

    worker.shutdown()

    super.onDestroy()
}
}
