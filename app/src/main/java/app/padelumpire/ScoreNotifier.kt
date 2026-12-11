package app.padelumpire

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.padelumpire.engine.AlertPayload
import app.padelumpire.engine.AlertText
import app.padelumpire.engine.ScoreEvent
import app.padelumpire.engine.TeamNames
import app.padelumpire.ui.MainActivity

/**
 * Posts one brand-new Android notification per score change on a dedicated channel,
 * so a Fitbit (or any watch) that mirrors phone notifications buzzes with the new score.
 */
class ScoreNotifier(private val ctx: Context, private val settings: SettingsRepo) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private var lastId: Int? = null

    private val lang get() = settings.value.language

    init { createChannels() }

    fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        nm.createNotificationChannel(
            NotificationChannel(CH_SCORE, lang.t("Score alerts (Fitbit)", "Avisos de marcador (Fitbit)"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = lang.t("One alert after every point, game, set, match, undo or reset. Let your Fitbit mirror this channel.", "Un aviso tras cada punto, juego, set, partido, deshacer o reinicio. Deja que tu Fitbit refleje este canal.")
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 120)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_LISTEN, lang.t("Listening", "Escuchando"), NotificationManager.IMPORTANCE_LOW).apply {
                description = lang.t("Shown while the umpire is listening for voice commands.", "Se muestra mientras el árbitro escucha comandos de voz.")
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MIC, lang.t("Microphone needs attention", "El micrófono necesita atención"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = lang.t("Tells you when voice scoring has stopped and needs a tap.", "Te avisa cuando la voz se ha parado y hace falta un toque.")
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            },
        )
    }

    fun canPost(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Returns the notification id posted, or null when alerts are off or not permitted. */
    fun onScoreEvent(e: ScoreEvent, names: TeamNames): Int? {
        if (!settings.value.alertsEnabled) return null
        return post(AlertText.of(e, names, lang))
    }

    fun postTest(): Int? = post(AlertPayload(lang.t("Test alert", "Aviso de prueba"), lang.t("30–15 points · 4–3 games · 1–1 sets", "30–15 puntos · 4–3 juegos · 1–1 sets"), lang.t("If your Fitbit buzzed, you're set", "Si tu Fitbit vibró, está listo")))

    private fun post(p: AlertPayload): Int? {
        if (!canPost()) return null
        val id = settings.nextNotificationId()
        val n = NotificationCompat.Builder(ctx, CH_SCORE)
            .setSmallIcon(R.drawable.ic_stat_ball)
            .setContentTitle(p.title)
            .setContentText(p.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(p.text + (p.subText?.let { "\n$it" } ?: "")))
            .setSubText(p.subText)
            .setTicker("${p.title}: ${p.text}")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp())
            .build()
        try { nm.notify(id, n) } catch (_: SecurityException) { return null }
        // Keep the shade tidy: remove the previous alert after the new one is posted.
        val prev = lastId
        if (settings.value.keepOnlyLatestAlert && prev != null) nm.cancel(prev)
        lastId = id
        return id
    }

    fun micAttention(text: String) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(ctx, CH_MIC)
            .setSmallIcon(R.drawable.ic_stat_ball)
            .setContentTitle(lang.t("Microphone needs attention", "El micrófono necesita atención"))
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        try { nm.notify(ID_MIC, n) } catch (_: SecurityException) {}
    }

    fun clearMicAttention() = nm.cancel(ID_MIC)

    fun listeningNotification(text: String): Notification =
        NotificationCompat.Builder(ctx, CH_LISTEN)
            .setSmallIcon(R.drawable.ic_stat_ball)
            .setContentTitle(lang.t("Umpire is listening", "El árbitro está escuchando"))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openApp())
            .build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CH_SCORE = "score_alerts"
        const val CH_LISTEN = "listening"
        const val CH_MIC = "mic_attention"
        const val ID_LISTEN = 1
        const val ID_MIC = 2
    }
}
