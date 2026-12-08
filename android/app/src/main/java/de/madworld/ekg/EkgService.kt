// MadWorld EKG (Android) - Vordergrunddienst: Bluetooth-Verbindung, Wiederverbinden, Alarm (Ton, Vibration,
// Benachrichtigung). Laeuft auch bei ausgeschaltetem Bildschirm. Test-App, kein Medizinprodukt.
package de.madworld.ekg

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import android.os.PowerManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.ArrayDeque

@SuppressLint("MissingPermission")
class EkgService : Service() {

    companion object {
        const val ACTION_CONNECT = "de.madworld.ekg.CONNECT"
        const val ACTION_STOP = "de.madworld.ekg.STOP"
        const val ACTION_ACK = "de.madworld.ekg.ACK"
        const val ACTION_TEST_ALARM = "de.madworld.ekg.TEST_ALARM"
        const val CH_STATUS = "mwekg_status"
        const val CH_ALARM = "mwekg_alarm"
        const val ID_STATUS = 11
        const val ID_ALARM = 12
        @Volatile var running = false

        fun hasBlePermissions(ctx: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= 31) {
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                    // ab 0.29 ohne neverForLocation im Manifest: Android liefert Suchergebnisse nur mit Standort-Berechtigung
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            } else {
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var device: BluetoothDevice? = null
    private var ctrlChr: BluetoothGattCharacteristic? = null
    private var logChr: BluetoothGattCharacteristic? = null
    private var timeChr: BluetoothGattCharacteristic? = null
    private var wantConnected = false
    private var scanning = false
    private var wake: PowerManager.WakeLock? = null
    private var tone: ToneGenerator? = null
    private var wakeAt = 0L

    // einfache Warteschlange fuer Bluetooth-Befehle (immer nur einer gleichzeitig)
    private val ops = ArrayDeque<() -> Boolean>()
    private var busy = false
    private val opTimeout = Runnable { busy = false; nextOp() }

    override fun onBind(intent: Intent?): IBinder? = null

    // Bewegung des Handys (Beschleunigungssensor, 25 Hz). Braucht keine Berechtigung.
    private val accelListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.values.size >= 3) Ekg.onAccel(System.currentTimeMillis(), e.values[0], e.values[1], e.values[2])
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private val gyroListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.values.size >= 3) Ekg.onGyro(e.values[0], e.values[1], e.values[2])
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun startMotion() {
        try {
            val sm = getSystemService(SENSOR_SERVICE) as SensorManager
            val s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (s == null) Ekg.log("Kein Beschleunigungssensor im Handy")
            else sm.registerListener(accelListener, s, 40000)
            val g = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            if (g != null) sm.registerListener(gyroListener, g, 40000)
        } catch (e: Exception) {
            Ekg.log("Beschleunigungssensor nicht nutzbar: " + e.message)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        Ekg.ctx = applicationContext
        createChannels()
        startMotion()
        Ekg.sendCtrl = { bytes -> writeCtrl(bytes) }
        Ekg.readLogMeta = { readLogNow() }
        Ekg.alarmHook = object : AlarmHook {
            override fun start(text: String) { postAlarm(text); beepAndVibrate() }
            override fun repeat() { beepAndVibrate() }
            override fun end() { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(ID_ALARM) }
        }
        try {
            tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
        } catch (e: Exception) {
            tone = null
        }
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mwekg:service")
        wake?.setReferenceCounted(false)
        wake?.acquire(60L * 60 * 1000)                // wird alle 20 min erneuert (Dauerbetrieb ueber viele Stunden)
        wakeAt = System.currentTimeMillis()
        main.post(ticker500)
        main.post(tickerUi)
        main.post(tickerAlarm)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        startForegroundNow()                       // Android verlangt das nach startForegroundService
        if (action == ACTION_ACK) {
            Ekg.ackAlarm()
            return START_STICKY
        }
        if (action == ACTION_TEST_ALARM) {
            Ekg.testAlarm()
            return START_STICKY
        }
        if (!wantConnected) {
            wantConnected = true
            Ekg.log("Dienst gestartet, suche Gerät")
            connectNow()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        try { (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(accelListener); (getSystemService(SENSOR_SERVICE) as SensorManager).unregisterListener(gyroListener) } catch (e: Exception) { }
        main.removeCallbacksAndMessages(null)
        closeGatt()
        try { wake?.release() } catch (e: Exception) { }
        try { tone?.release() } catch (e: Exception) { }
        Ekg.sendCtrl = null
        Ekg.readLogMeta = null
        Ekg.alarmHook = null
        if (!TestSource.active) Ekg.connected = false
        Ekg.onDisconnected()
        super.onDestroy()
    }

    private fun shutdown() {
        wantConnected = false
        Ekg.recWanted = false
        if (Ekg.rec.on) Ekg.stopRec()
        stopScan()
        closeGatt()
        if (!TestSource.active) Ekg.connected = false
        if (!TestSource.active) Ekg.setConn("getrennt (Dienst beendet)")
        Ekg.log("Dienst beendet")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------- Takt ----------------
    private val ticker500: Runnable = object : Runnable {
        override fun run() {
            Ekg.tick500()
            updateStatusNotification()
            main.postDelayed(this, 500)
        }
    }
    private val tickerUi: Runnable = object : Runnable {
        override fun run() {
            Ekg.tickUi()
            main.postDelayed(this, 100)
        }
    }
    // Temperatur-Verlauf (ab V40): 1,5 s nach dem Verbinden anfordern, danach alle 5 Minuten
    private val tickerTemp: Runnable = object : Runnable {
        override fun run() {
            if (gatt != null && ctrlChr != null) TempData.requestHistory()
            main.postDelayed(this, 300000)
        }
    }
    private val tickerAlarm: Runnable = object : Runnable {
        override fun run() {
            Ekg.alarmRepeat()
            if (System.currentTimeMillis() - wakeAt > 20L * 60 * 1000) {
                try { wake?.acquire(60L * 60 * 1000) } catch (e: Exception) { }
                wakeAt = System.currentTimeMillis()
            }
            main.postDelayed(this, 2500)
        }
    }

    // ---------------- Benachrichtigungen ----------------
    private fun createChannels() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val st = NotificationChannel(CH_STATUS, "EKG läuft", NotificationManager.IMPORTANCE_LOW)
        st.description = "Zeigt, dass die EKG-Überwachung (Test-App) im Hintergrund läuft"
        nm.createNotificationChannel(st)
        val al = NotificationChannel(CH_ALARM, "EKG-Alarm", NotificationManager.IMPORTANCE_HIGH)
        al.description = "Alarm der Test-App (Ton und Vibration macht die App selbst)"
        al.setSound(null, null)
        al.enableVibration(false)
        nm.createNotificationChannel(al)
    }

    private fun openAppIntent(): PendingIntent {
        val i = Intent(this, MainActivity::class.java)
        i.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent {
        val i = Intent(this, EkgService::class.java)
        i.action = action
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun statusNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CH_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("MadWorld EKG (Test-App)")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .addAction(0, "Beenden", serviceIntent(ACTION_STOP, 2))
            .build()
    }

    private fun startForegroundNow() {
        val n = statusNotification("startet ...")
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(ID_STATUS, n)
    }

    private var lastNotifText = ""
    private fun updateStatusNotification() {
        val u = Ekg.ui.value
        val text = if (!u.connected) u.connText
        else (if (u.hr > 0) f0(u.hr) + "/min · " else "") + (if (u.verdictLvl >= 0) LVL[u.verdictLvl] else u.verdictText) +
            (if (u.alarmActive) " · ALARM" else "")
        if (text == lastNotifText) return
        lastNotifText = text
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID_STATUS, statusNotification(text))
    }

    private fun postAlarm(text: String) {
        val n = NotificationCompat.Builder(this, CH_ALARM)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("ALARM (Test-App)")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openAppIntent())
            .addAction(0, "Quittieren", serviceIntent(ACTION_ACK, 1))
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID_ALARM, n)
    }

    @Suppress("DEPRECATION")
    private fun beepAndVibrate() {
        if (Ekg.soundOn) {
            try { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700) } catch (e: Exception) { }
        }
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
        } catch (e: Exception) { }
    }

    // ---------------- Verbinden ----------------
    private val retry = Runnable { connectNow() }

    private fun retryLater(ms: Long = 3000) {
        main.removeCallbacks(retry)
        if (wantConnected) main.postDelayed(retry, ms)
    }

    private fun connectNow() {
        if (!wantConnected) return
        if (!hasBlePermissions(this)) {
            Ekg.setConn("Berechtigung für Bluetooth fehlt (in der App erlauben)")
            retryLater(5000)
            return
        }
        val bm = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val ad = bm.adapter
        if (ad == null || !ad.isEnabled) {
            Ekg.setConn("Bluetooth am Handy ist aus")
            retryLater(4000)
            return
        }
        val d = device
        if (d != null) connectTo(d) else startScan()
    }

    private fun startScan() {
        val bm = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val sc = bm.adapter?.bluetoothLeScanner
        if (sc == null) {
            Ekg.setConn("Bluetooth-Suche nicht möglich")
            retryLater(4000)
            return
        }
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(Proto.SVC)).build(),
            ScanFilter.Builder().setDeviceName("MadWorld-EKG").build()
        )
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanning = true
        Ekg.setConn("suche MadWorld-EKG ...")
        try {
            sc.startScan(filters, settings, scanCb)
        } catch (e: Exception) {
            scanning = false
            Ekg.setConn("Suche fehlgeschlagen: " + (e.message ?: e.toString()))
            retryLater(4000)
            return
        }
        main.postDelayed(scanTimeout, 15000)
    }

    private val scanTimeout = Runnable {
        if (scanning) {
            stopScan()
            Ekg.setConn("Gerät nicht gefunden (ESP32 an? Standort am Handy an?), neuer Versuch ...")
            retryLater(2000)
        }
    }

    private fun stopScan() {
        main.removeCallbacks(scanTimeout)
        if (!scanning) return
        scanning = false
        try {
            val bm = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
            bm.adapter?.bluetoothLeScanner?.stopScan(scanCb)
        } catch (e: Exception) { }
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            main.post {
                if (scanning) {
                    stopScan()
                    device = d
                    connectTo(d)
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post {
                scanning = false
                Ekg.setConn("Suche fehlgeschlagen (Fehler $errorCode)")
                retryLater(4000)
            }
        }
    }

    private val connectTimeout = Runnable {
        if (!Ekg.connected) {
            Ekg.log("Verbindung kam nicht zustande, neuer Versuch")
            closeGatt()
            retryLater(1500)
        }
    }

    private fun connectTo(d: BluetoothDevice) {
        closeGatt()
        Ekg.resetSession()
        TempData.reset()
        Ekg.devName = d.name ?: "MadWorld-EKG"
        Ekg.setConn("verbinde mit " + Ekg.devName + " ...")
        gatt = d.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        main.removeCallbacks(connectTimeout)
        main.postDelayed(connectTimeout, 20000)
    }

    private fun closeGatt() {
        main.removeCallbacks(connectTimeout)
        ops.clear()
        busy = false
        main.removeCallbacks(opTimeout)
        main.removeCallbacks(tickerTemp)
        ctrlChr = null
        logChr = null
        timeChr = null
        try { gatt?.disconnect() } catch (e: Exception) { }
        try { gatt?.close() } catch (e: Exception) { }
        gatt = null
    }

    // ---------------- Befehlswarteschlange ----------------
    private fun enqueue(op: () -> Boolean) {
        ops.add(op)
        if (!busy) nextOp()
    }

    private fun nextOp() {
        if (busy) return
        val op = ops.poll() ?: return
        busy = true
        main.removeCallbacks(opTimeout)
        main.postDelayed(opTimeout, 5000)
        val started = try { op() } catch (e: Exception) { false }
        if (!started) {
            busy = false
            main.removeCallbacks(opTimeout)
            nextOp()
        }
    }

    private fun opDone() {
        main.removeCallbacks(opTimeout)
        busy = false
        nextOp()
    }

    @Suppress("DEPRECATION")
    private fun readChr(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean = g.readCharacteristic(c)

    @Suppress("DEPRECATION")
    private fun writeChr(g: BluetoothGatt, c: BluetoothGattCharacteristic, b: ByteArray): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, b, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            c.value = b
            g.writeCharacteristic(c)
        }
    }

    @Suppress("DEPRECATION")
    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic): Boolean {
        if (!g.setCharacteristicNotification(c, true)) return false
        val d = c.getDescriptor(Proto.CCCD) ?: return false
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        } else {
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(d)
        }
    }

    private fun writeCtrl(bytes: ByteArray) {
        main.post {
            val g = gatt
            val c = ctrlChr
            if (g != null && c != null) enqueue { writeChr(g, c, bytes) }
        }
    }

    /** Stellt die Geraete-Uhr auf die Handy-Zeit (4 Byte Unix-Sekunden, little endian). */
    private fun sendPhoneTime() {
        val g = gatt
        val c = timeChr
        if (g == null || c == null) return
        val s = System.currentTimeMillis() / 1000
        val b = ByteArray(4) { ((s shr (8 * it)) and 0xFF).toByte() }
        enqueue { writeChr(g, c, b) }
    }

    private fun readLogNow() {
        main.post {
            val g = gatt
            val c = logChr
            if (g != null && c != null && Ekg.connected) enqueue { readChr(g, c) }
        }
    }

    // ---------------- Bluetooth-Rueckmeldungen ----------------
    private fun onServices(g: BluetoothGatt, status: Int) {
        val svc = g.getService(Proto.SVC)
        if (status != BluetoothGatt.GATT_SUCCESS || svc == null) {
            Ekg.log("Dienst nicht gefunden (Status $status). Bluetooth am Handy aus/an, dann neu starten.")
            closeGatt()
            retryLater(3000)
            return
        }
        ctrlChr = svc.getCharacteristic(Proto.chr(Proto.CTRL))
        val info = svc.getCharacteristic(Proto.chr(Proto.INFO))
        val evt = svc.getCharacteristic(Proto.chr(Proto.EVT))
        val evd = svc.getCharacteristic(Proto.chr(Proto.EVD))
        Ekg.hasEvt = evt != null && evd != null
        if (info != null) enqueue { readChr(g, info) }
        else {
            Ekg.fwMissing = true
            Ekg.log("Gerät meldet keine Version (Sketch älter als V31)")
        }
        for (n in intArrayOf(Proto.ECG, Proto.BEAT, Proto.STATUS)) {
            val c = svc.getCharacteristic(Proto.chr(n))
            if (c != null) enqueue { enableNotify(g, c) }
        }
        val lg = svc.getCharacteristic(Proto.chr(Proto.LOG))
        Ekg.hasLog = lg != null
        logChr = lg
        if (lg != null) {                          // Rhythmus-Protokoll (V35): zuerst Stand lesen, daraus startet das Nachholen
            Ekg.syncPending = true
            enqueue { enableNotify(g, lg) }
            enqueue { readChr(g, lg) }
        }
        if (Ekg.hasEvt && evt != null && evd != null) {
            enqueue { enableNotify(g, evt) }
            enqueue { enableNotify(g, evd) }
            enqueue { readChr(g, evt) }
        }
        val tm = svc.getCharacteristic(Proto.chr(Proto.TIME))   // V36: Geraete-Uhr lesen, dann Handy-Zeit schicken
        timeChr = tm
        if (tm != null) enqueue { readChr(g, tm) }
        val st = svc.getCharacteristic(Proto.chr(Proto.STATUS))
        if (st != null) enqueue { readChr(g, st) }
        val tp = svc.getCharacteristic(Proto.chr(Proto.TEMP))   // V40: Temperatur (fehlt bei aelterem Sketch: dann nichts tun)
        TempData.has.value = tp != null
        if (tp != null) {
            enqueue { enableNotify(g, tp) }
            enqueue { readChr(g, tp) }
            main.removeCallbacks(tickerTemp)
            main.postDelayed(tickerTemp, 1500)
        }
        Ekg.connected = true
        main.removeCallbacks(connectTimeout)
        Ekg.setConn("verbunden mit " + Ekg.devName)
        Ekg.log("Verbunden mit " + Ekg.devName)
    }

    private fun handleValue(uuid: java.util.UUID, v: ByteArray, fromRead: Boolean = false) {
        when (uuid) {
            Proto.chr(Proto.ECG) -> {
                if (v.size >= 5) {
                    val n = v.u8(4)
                    val vals = IntArray(n) { v.s24(5 + it * 3) }
                    Ekg.onEcg(v.u32(0), vals)
                }
            }
            Proto.chr(Proto.BEAT) -> if (v.size >= 6) Ekg.onBeat(v.u32(0))
            Proto.chr(Proto.STATUS) -> Ekg.onStatus(v)
            Proto.chr(Proto.INFO) -> Ekg.onInfo(String(v, Charsets.UTF_8).replace("\u0000", ""))
            Proto.chr(Proto.EVT) -> Ekg.onEvtMeta(v)
            Proto.chr(Proto.EVD) -> Ekg.onEvtData(v)
            Proto.chr(Proto.TIME) -> if (fromRead) { Ekg.onDevTime(v); sendPhoneTime() }
            Proto.chr(Proto.LOG) -> if (fromRead) Ekg.onLogMeta(v) else Ekg.onLogData(v)
            Proto.chr(Proto.TEMP) -> TempData.onPacket(v)
        }
    }

    private fun handleDisconnected(g: BluetoothGatt, status: Int) {
        if (gatt != null && g !== gatt) return
        Ekg.log("Verbindung getrennt (Status $status)")
        closeGatt()
        Ekg.onDisconnected()
        if (wantConnected) {
            Ekg.setConn("getrennt, verbinde neu ...")
            retryLater(3000)
        } else Ekg.setConn("nicht verbunden")
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Ekg.setConn("verbunden, lese Dienste ...")
                    g.discoverServices()
                } else {
                    handleDisconnected(g, status)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post { onServices(g, status) }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value ?: return
            val copy = v.copyOf()
            val u = c.uuid
            main.post { handleValue(u, copy) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val copy = value.copyOf()
            val u = c.uuid
            main.post { handleValue(u, copy) }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            val v = c.value
            val u = c.uuid
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS && v != null) handleValue(u, v.copyOf(), true)
                opDone()
            }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            val u = c.uuid
            val copy = value.copyOf()
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS) handleValue(u, copy, true)
                opDone()
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            main.post { opDone() }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post { opDone() }
        }
    }
}
