package app.padelumpire.wear

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import app.padelumpire.watch.Example
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.Shot
import app.padelumpire.watch.SwingDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Counts shots while a match is on (or while teaching): reads the motion sensors at 100 Hz and the heart rate,
 * keeps a few numbers per swing, and sends this match's statistics to the phone. Runs as a foreground service so
 * it keeps counting when the screen goes to the watch face. It never scores a point.
 */
class MotionService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var store: MotionStore
    private lateinit var sensors: SensorManager
    private var classifier = app.padelumpire.watch.ShotClassifier()
    private var match: MatchMotion? = null
    private var t0 = 0L
    private var lastSent = 0L
    private var lastSaved = 0L
    private var lastSet = 0
    private val detector = SwingDetector { s -> onSwing(s) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = MotionStore(this)
        classifier = store.classifier()
        sensors = getSystemService(SensorManager::class.java)
        t0 = SystemClock.elapsedRealtime()
        startForegroundNow()
        val period = 10_000 // 100 Hz
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, period) }
        sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.registerListener(this, it, period) }
        if (checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED)
            sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        Motion.view.value = Motion.view.value.copy(running = true)
        scope.launch {
            PhoneLink.score.collect { s ->
                if (s == null) return@collect
                if (match?.matchId != s.matchId) {
                    flush(force = true)
                    match = store.match(s.matchId) ?: MatchMotion(s.matchId, System.currentTimeMillis())
                    Motion.view.value = Motion.view.value.copy(shots = match!!.shots.size)
                }
                if (s.setNumber != lastSet || s.winner != null) { lastSet = s.setNumber; flush(force = true) }
                if (s.winner != null && Motion.teach == null) stopSelf()
            }
        }
    }

    private fun startForegroundNow() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("motion", "Shot counting", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, WatchActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "motion")
            .setSmallIcon(R.drawable.ic_watch).setContentTitle("PadelPop").setContentText("Counting your shots")
            .setOngoing(true).setContentIntent(open).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) else startForeground(1, n)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val t = e.timestamp / 1_000_000
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> detector.accel(t, e.values[0], e.values[1], e.values[2])
            Sensor.TYPE_GYROSCOPE -> detector.gyro(t, e.values[0], e.values[1], e.values[2])
            Sensor.TYPE_HEART_RATE -> {
                val bpm = e.values[0].toInt()
                if (bpm > 0) {
                    Motion.view.value = Motion.view.value.copy(heart = bpm)
                    match = match?.withHeart(PhoneLink.score.value?.setNumber ?: 1, bpm)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun onSwing(raw: app.padelumpire.watch.Swing) {
        val s = raw.copy(t = SystemClock.elapsedRealtime() - t0)
        val teach = Motion.teach
        if (teach != null) {
            classifier.add(Example(teach, s))
            store.save(classifier)
            Buzz.swing(this)
            Motion.view.value = Motion.view.value.copy(teaching = teach, taught = Motion.view.value.taught + 1, lastPower = s.power)
            return
        }
        val m = match ?: return // no match on the phone: nothing to count against
        if (PhoneLink.score.value?.winner != null) return
        val shot = Shot(s, PhoneLink.score.value?.setNumber ?: 1, classifier.classify(s))
        match = m.withShot(shot)
        Motion.view.value = Motion.view.value.copy(shots = match!!.shots.size, lastPower = s.power)
        flush(force = false)
    }

    /** Saves on the watch and sends to the phone: at most every 15 s while playing, at once at a set's end. */
    private fun flush(force: Boolean) {
        val m = match ?: return
        val now = SystemClock.elapsedRealtime()
        if (force || now - lastSaved > 5_000) { store.save(m); lastSaved = now }
        if (force || now - lastSent > 15_000) {
            lastSent = now
            val json = m.encode()
            PhoneLink.postStats(json)
        }
    }

    override fun onDestroy() {
        runCatching { sensors.unregisterListener(this) }
        flush(force = true)
        Motion.view.value = Motion.view.value.copy(running = false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(ctx: Context) { ctx.startForegroundService(Intent(ctx, MotionService::class.java)) }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, MotionService::class.java)) }
    }
}
