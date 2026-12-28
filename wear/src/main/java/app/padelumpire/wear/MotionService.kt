package app.padelumpire.wear

import android.Manifest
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
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import app.padelumpire.watch.Example
import app.padelumpire.watch.MatchMotion
import app.padelumpire.watch.Shot
import app.padelumpire.watch.SwingDetector
import kotlinx.coroutines.CoroutineScope
import androidx.core.app.NotificationCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Runs while a match is on. It keeps PadelPop on the watch screen for the whole match (an ongoing activity: Wear OS
 * would otherwise go back to the watch face after a while, and a tap on the PadelPop icon there brings it back), and,
 * when shot counting is on (or while teaching), it reads the motion sensors at 100 Hz and the heart rate, keeps a few
 * numbers per swing, and sends this match's statistics to the phone. It never scores a point.
 *
 * Everything heavy runs on its own thread, never on the screen's: 200 sensor readings a second, recognising shots
 * and writing the files would otherwise make the score slow to answer taps.
 */
class MotionService : Service(), SensorEventListener {
    private val thread = HandlerThread("motion").apply { start() }
    private val handler = Handler(thread.looper)
    /** All the match state below is only touched on [thread]. */
    private val scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher())
    private lateinit var store: MotionStore
    private lateinit var sensors: SensorManager
    private var classifier = app.padelumpire.watch.ShotClassifier()
    private var match: MatchMotion? = null
    private var t0 = 0L
    private var lastSent = 0L
    private var lastSaved = 0L
    private var lastSet = 0
    private var listening = false
    private val detector = SwingDetector { s -> onSwing(s) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = MotionStore(this)
        sensors = getSystemService(SensorManager::class.java)
        t0 = SystemClock.elapsedRealtime()
        startForegroundNow()
        handler.post { classifier = store.classifier() }
        scope.launch {
            PhoneLink.current.collect { s ->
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

    /** Started again when shot counting is turned on or off, or teaching starts: the sensors follow. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handler.post { applySensors() }
        return START_NOT_STICKY
    }

    private fun applySensors() {
        val want = store.tracking || Motion.teach != null
        if (want == listening) return
        listening = want
        if (want) {
            val period = 10_000 // 100 Hz
            sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, period, handler) }
            sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.registerListener(this, it, period, handler) }
            if (checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED)
                sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, handler) }
        } else {
            sensors.unregisterListener(this)
        }
        Motion.view.value = Motion.view.value.copy(running = want)
    }

    private fun startForegroundNow() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("motion", "PadelPop match", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, WatchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = Lang.tr(Lang.cur)(if (store.tracking) "Counting your shots" else "Match on", if (store.tracking) "Contando tus golpes" else "Partido en juego")
        val builder = NotificationCompat.Builder(this, "motion")
            .setSmallIcon(R.drawable.ic_watch).setContentTitle("PadelPop").setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true).setContentIntent(open)
        // Keeps PadelPop on screen during the match, with its icon on the watch face as a one-tap way back.
        runCatching {
            OngoingActivity.Builder(applicationContext, NOTIFICATION, builder)
                .setStaticIcon(R.drawable.ic_watch)
                .setTouchIntent(open)
                .setStatus(Status.Builder().addTemplate(text).build())
                .build()
                .apply(applicationContext)
        }
        val n = builder.build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH) else startForeground(NOTIFICATION, n)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val t = e.timestamp / 1_000_000
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> detector.accel(t, e.values[0], e.values[1], e.values[2])
            Sensor.TYPE_GYROSCOPE -> detector.gyro(t, e.values[0], e.values[1], e.values[2])
            Sensor.TYPE_HEART_RATE -> {
                val bpm = e.values[0].toInt()
                if (bpm > 0) {
                    if (bpm != Motion.view.value.heart) Motion.view.value = Motion.view.value.copy(heart = bpm)
                    match = match?.withHeart(PhoneLink.current.value?.setNumber ?: 1, bpm)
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
        if (PhoneLink.current.value?.winner != null) return
        val shot = Shot(s, PhoneLink.current.value?.setNumber ?: 1, classifier.classify(s))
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
            PhoneLink.postStats(m.encodeForPhone())
        }
    }

    override fun onDestroy() {
        runCatching { sensors.unregisterListener(this) }
        Motion.view.value = Motion.view.value.copy(running = false)
        scope.cancel()
        // The last save and send, still on the motion thread, then the thread ends.
        handler.post { flush(force = true); thread.quitSafely() }
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION = 1
        fun start(ctx: Context) { ctx.startForegroundService(Intent(ctx, MotionService::class.java)) }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, MotionService::class.java)) }
    }
}
