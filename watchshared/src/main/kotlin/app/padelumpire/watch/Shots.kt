package app.padelumpire.watch

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The padel shots the watch can learn. Shot type is only ever a statistic: it never scores a point. */
enum class ShotType(val en: String, val es: String, val ca: String, val ko: String) {
    FOREHAND("Forehand", "Derecha", "Dreta", "포핸드"),
    BACKHAND("Backhand", "Revés", "Revés", "백핸드"),
    VOLLEY("Volley", "Volea", "Volea", "발리"),
    BANDEJA("Bandeja", "Bandeja", "Safata", "반데하"),
    SMASH("Smash", "Remate", "Rematada", "스매시"),
    LOB("Lob", "Globo", "Globus", "로브"),
    SERVE("Serve", "Saque", "Servei", "서브");

    fun label(lang: String) = when (lang) { "es" -> es; "ca" -> ca; "ko" -> ko; else -> en }
}

/** One swing the watch felt, described by a few numbers (no raw sensor stream is kept). */
@Serializable
data class Swing(
    /** Milliseconds since the match started on the watch. */
    val t: Long = 0,
    /** Fastest wrist rotation in the swing, rad/s. */
    val peakGyro: Float,
    /** Direction of that rotation (unit vector, watch axes). */
    val gx: Float = 0f, val gy: Float = 0f, val gz: Float = 0f,
    /** Which way gravity pointed just before the swing (unit vector): tells a low swing from an overhead one. */
    val ax: Float = 0f, val ay: Float = 0f, val az: Float = 0f,
    /** Strongest push of the arm, m/s² with gravity removed. */
    val linAcc: Float = 0f,
    /** How long the swing lasted, ms. */
    val durationMs: Int = 0,
) {
    /** 0 to 100: how fast the wrist turned, 30 rad/s (a hard smash) or more being 100. */
    val power: Int get() = (peakGyro / 30f * 100f).toInt().coerceIn(0, 100)

    fun features(): FloatArray = floatArrayOf(
        peakGyro / 30f, gx * 1.5f, gy * 1.5f, gz * 1.5f, ax * 1.5f, ay * 1.5f, az * 1.5f, linAcc / 60f * 0.7f, durationMs / 1000f * 0.5f,
    )
}

/**
 * Finds swings in the watch's gyroscope and accelerometer stream. Feed every sample in time order;
 * [onSwing] is called once per swing, when it ends. Thresholds are on wrist rotation speed: a padel swing turns the
 * wrist at 8 to 35 rad/s, walking and waving stay well under 5.
 */
class SwingDetector(private val onSwing: (Swing) -> Unit) {
    var startThreshold = 5f
    var endThreshold = 2.5f
    var minPeak = 8f
    var refractoryMs = 350L

    private var grav = floatArrayOf(0f, 0f, 9.81f)
    private var lastAcc = floatArrayOf(0f, 0f, 9.81f)
    private var inSwing = false
    private var start = 0L
    private var belowSince = -1L
    private var lastEnd = Long.MIN_VALUE / 2
    private var peak = 0f
    private var peakVec = floatArrayOf(0f, 0f, 0f)
    private var startGrav = floatArrayOf(0f, 0f, 1f)
    private var maxLin = 0f

    fun accel(tMs: Long, x: Float, y: Float, z: Float) {
        lastAcc = floatArrayOf(x, y, z)
        if (!inSwing) { // gravity follows the arm only between swings
            val a = 0.1f
            grav = floatArrayOf(grav[0] + a * (x - grav[0]), grav[1] + a * (y - grav[1]), grav[2] + a * (z - grav[2]))
        } else {
            val lin = norm(x - grav[0], y - grav[1], z - grav[2])
            if (lin > maxLin) maxLin = lin
        }
    }

    fun gyro(tMs: Long, x: Float, y: Float, z: Float) {
        val m = norm(x, y, z)
        if (!inSwing) {
            if (m >= startThreshold && tMs - lastEnd >= refractoryMs) {
                inSwing = true; start = tMs; belowSince = -1; peak = m; peakVec = floatArrayOf(x, y, z); maxLin = 0f
                val g = norm(grav[0], grav[1], grav[2]).coerceAtLeast(0.1f)
                startGrav = floatArrayOf(grav[0] / g, grav[1] / g, grav[2] / g)
            }
            return
        }
        if (m > peak) { peak = m; peakVec = floatArrayOf(x, y, z) }
        if (m < endThreshold) {
            if (belowSince < 0) belowSince = tMs
            if (tMs - belowSince >= 40) finish(belowSince)
        } else belowSince = -1
        if (inSwing && tMs - start > 1200) finish(tMs)
    }

    private fun finish(end: Long) {
        inSwing = false
        lastEnd = end
        val d = (end - start).toInt()
        if (peak < minPeak || d < 60) return
        val n = peak.coerceAtLeast(0.001f)
        onSwing(Swing(start, peak, peakVec[0] / n, peakVec[1] / n, peakVec[2] / n, startGrav[0], startGrav[1], startGrav[2], maxLin, d))
    }

    private fun norm(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)
}

/** A swing the player labelled in the watch's "teach me" mode. */
@Serializable
data class Example(val type: ShotType, val swing: Swing)

/**
 * Names a swing from the examples the player taught (nearest neighbours). Needs at least
 * [MIN_PER_TYPE] examples of two shot types before it names anything; a swing unlike every example stays unnamed.
 */
class ShotClassifier(examples: List<Example> = emptyList()) {
    private val ex = examples.toMutableList()
    val examples: List<Example> get() = ex

    fun add(e: Example) { ex += e }
    fun clear(type: ShotType? = null) { if (type == null) ex.clear() else ex.removeAll { it.type == type } }
    fun count(type: ShotType) = ex.count { it.type == type }
    val ready: Boolean get() = ex.groupBy { it.type }.count { it.value.size >= MIN_PER_TYPE } >= 2

    fun classify(s: Swing): ShotType? {
        if (!ready) return null
        val f = s.features()
        val near = ex.filter { count(it.type) >= MIN_PER_TYPE }.map { it to dist(f, it.swing.features()) }.sortedBy { it.second }.take(K)
        if (near.isEmpty() || near.first().second > MAX_DIST) return null
        val votes = near.groupBy { it.first.type }.mapValues { (_, v) -> v.sumOf { 1.0 / (it.second + 0.05) } }
        val best = votes.maxBy { it.value }
        return if (best.value / votes.values.sum() >= 0.5) best.key else null
    }

    fun encode(): String = WatchProtocol.json.encodeToString(ex.toList())

    companion object {
        const val K = 5
        const val MIN_PER_TYPE = 4
        const val MAX_DIST = 1.6f
        fun decode(s: String?): ShotClassifier =
            ShotClassifier(s?.let { runCatching { WatchProtocol.json.decodeFromString<List<Example>>(it) }.getOrNull() }.orEmpty())

        private fun dist(a: FloatArray, b: FloatArray): Double {
            var d = 0.0
            for (i in a.indices) { val x = (a[i] - b[i]).toDouble(); d += x * x }
            return sqrt(d)
        }
    }
}

/** One shot during a match. */
@Serializable
data class Shot(val swing: Swing, val set: Int, val type: ShotType? = null)

/** Heart rate for one set: average and highest, beats per minute. */
@Serializable
data class SetHeart(val set: Int, val sum: Long = 0, val count: Int = 0, val max: Int = 0) {
    val avg: Int get() = if (count == 0) 0 else (sum / count).toInt()
    fun plus(bpm: Int) = copy(sum = sum + bpm, count = count + 1, max = maxOf(max, bpm))
}

/** Everything the watch measured in one match. Kept on the watch and the phone only. */
@Serializable
data class MatchMotion(
    val matchId: String,
    val startedAt: Long,
    val shots: List<Shot> = emptyList(),
    val heart: List<SetHeart> = emptyList(),
) {
    fun encode(): String = WatchProtocol.json.encodeToString(this)

    /**
     * What the phone needs, small enough for one Bluetooth message (the data layer drops anything over 100 KB, which
     * the full file passes after about 500 shots; this copy holds about 1,800): per shot only its set, type and peak wrist speed (the phone
     * works out power from it), and the heart rate per set. Reads back with [decode].
     */
    fun encodeForPhone(): String = buildJsonObject {
        put("matchId", matchId)
        put("startedAt", startedAt)
        putJsonArray("shots") {
            shots.forEach { sh ->
                addJsonObject {
                    putJsonObject("swing") { put("peakGyro", (sh.swing.peakGyro * 10).roundToInt() / 10f) }
                    put("set", sh.set)
                    sh.type?.let { put("type", it.name) }
                }
            }
        }
        put("heart", WatchProtocol.json.encodeToJsonElement(heart))
    }.toString()

    fun withShot(s: Shot) = copy(shots = shots + s)

    fun withHeart(set: Int, bpm: Int): MatchMotion {
        if (bpm !in 30..230) return this
        val cur = heart.firstOrNull { it.set == set } ?: SetHeart(set)
        return copy(heart = heart.filter { it.set != set } + cur.plus(bpm))
    }

    fun summary(): MotionSummary = summarize(shots, heart.fold(SetHeart(0)) { a, h -> a.copy(sum = a.sum + h.sum, count = a.count + h.count, max = maxOf(a.max, h.max)) })

    fun setSummaries(): List<Pair<Int, MotionSummary>> =
        (shots.map { it.set } + heart.map { it.set }).distinct().sorted().map { set ->
            set to summarize(shots.filter { it.set == set }, heart.firstOrNull { it.set == set } ?: SetHeart(set))
        }

    companion object {
        fun decode(s: String?): MatchMotion? = s?.let { runCatching { WatchProtocol.json.decodeFromString<MatchMotion>(it) }.getOrNull() }
    }
}

data class MotionSummary(
    val shots: Int,
    val avgPower: Int,
    val maxPower: Int,
    val avgHeart: Int,
    val maxHeart: Int,
    val byType: Map<ShotType, Int>,
    /** Average power of the hardest third of the shots in the first and the second half of the time: shows tiring. */
    val earlyPower: Int,
    val latePower: Int,
)

private fun summarize(shots: List<Shot>, h: SetHeart): MotionSummary {
    val p = shots.map { it.swing.power }
    fun topThird(l: List<Int>) = l.sortedDescending().take(maxOf(1, l.size / 3)).let { if (it.isEmpty()) 0 else it.average().toInt() }
    val half = shots.size / 2
    return MotionSummary(
        shots = shots.size,
        avgPower = if (p.isEmpty()) 0 else p.average().toInt(),
        maxPower = p.maxOrNull() ?: 0,
        avgHeart = h.avg, maxHeart = h.max,
        byType = shots.mapNotNull { it.type }.groupingBy { it }.eachCount(),
        earlyPower = topThird(p.take(half)), latePower = topThird(p.drop(half)),
    )
}
