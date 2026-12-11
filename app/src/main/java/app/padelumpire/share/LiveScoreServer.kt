package app.padelumpire.share

import app.padelumpire.UmpireApp
import app.padelumpire.engine.ScoreText
import app.padelumpire.engine.Team
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Optional live scoreboard for other players' phones on the same Wi-Fi or hotspot.
 * Serves only the score (never the transcript). No internet, no cloud. Off by default.
 */
class LiveScoreServer(private val app: UmpireApp) {
    @Volatile private var server: ServerSocket? = null
    val port = 8765

    val running get() = server != null

    fun start() {
        if (server != null) return
        val s = runCatching { ServerSocket(port) }.getOrNull() ?: return
        server = s
        thread(name = "live-score", isDaemon = true) {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { handle(c) }
            }
        }
    }

    fun stop() { runCatching { server?.close() }; server = null }

    fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().map { "http://${it.hostAddress}:$port" }
    }.getOrDefault(emptyList())

    private fun handle(c: Socket) = c.use { sock ->
        sock.soTimeout = 5000
        val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine() ?: return
        val path = line.split(' ').getOrNull(1) ?: "/"
        val (type, body) = if (path.startsWith("/score.json")) "application/json" to json() else "text/html; charset=utf-8" to PAGE
        val bytes = body.toByteArray()
        val out = sock.getOutputStream()
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun json(): String {
        val ui = app.controller.ui.value
        val s = ui.state
        val n = ui.record.names
        return JSONObject()
            .put("us", n.us).put("them", n.them)
            .put("pointsUs", if (s.inTiebreak) "${s.pointsUs}" else s.pointLabel(Team.US))
            .put("pointsThem", if (s.inTiebreak) "${s.pointsThem}" else s.pointLabel(Team.THEM))
            .put("gamesUs", s.gamesUs).put("gamesThem", s.gamesThem)
            .put("setsUs", s.setsUs).put("setsThem", s.setsThem)
            .put("sets", ScoreText.completedSets(s)).put("tiebreak", s.inTiebreak)
            .put("server", if (s.server == Team.US) "us" else "them")
            .put("summary", ScoreText.compact(s)).put("call", ui.lastCall)
            .toString()
    }

    companion object {
        private val PAGE = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Padel score</title>
<style>body{margin:0;background:#0a3b2c;color:#fff;font-family:system-ui,sans-serif;text-align:center}
.row{display:flex}.col{flex:1;padding:16px}.name{font-size:24px;opacity:.85}.pts{font-size:96px;font-weight:800}
.us .pts{color:#e3f542}.them .pts{color:#8fd8ff}.small{font-size:22px;opacity:.9}.call{font-size:20px;padding:12px;opacity:.8}
.srv{color:#e3f542}</style></head><body>
<div class="row"><div class="col us"><div class="name" id="us"></div><div class="pts" id="pu">0</div><div class="small">games <b id="gu"></b> · sets <b id="su"></b></div></div>
<div class="col them"><div class="name" id="them"></div><div class="pts" id="pt">0</div><div class="small">games <b id="gt"></b> · sets <b id="st"></b></div></div></div>
<div class="small" id="sets"></div><div class="call" id="call"></div>
<script>async function t(){try{const r=await fetch('/score.json');const s=await r.json();
us.textContent=s.us+(s.server=='us'?' ●':'');them.textContent=s.them+(s.server=='them'?' ●':'');
pu.textContent=s.pointsUs;pt.textContent=s.pointsThem;gu.textContent=s.gamesUs;gt.textContent=s.gamesThem;
su.textContent=s.setsUs;st.textContent=s.setsThem;sets.textContent=(s.tiebreak?'Tiebreak · ':'')+s.sets;call.textContent=s.call}catch(e){}}
t();setInterval(t,1000)</script></body></html>
""".trimIndent()
    }
}
