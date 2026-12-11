package app.padelumpire.ai

import android.os.Handler
import android.os.Looper
import app.padelumpire.engine.AiProtocol
import app.padelumpire.engine.Command
import app.padelumpire.engine.Lang
import app.padelumpire.engine.MatchState
import app.padelumpire.engine.TeamNames
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import java.time.Duration
import java.util.concurrent.Executors

/** Turns free wording after the wake word into commands. Callbacks arrive on the main thread. */
interface AiHelper {
    fun interpret(words: String, state: MatchState, names: TeamNames, voice: Lang, listen: Lang, done: (AiResult) -> Unit)
}

sealed interface AiResult {
    data class Ok(val commands: List<Command>) : AiResult
    data class Failed(val why: String) : AiResult
}

/**
 * Calls Claude with the player's own API key. Only the words after the wake word and the current score
 * are sent; nothing is stored anywhere but on this phone.
 */
class ClaudeAiHelper(private val key: () -> String, private val model: () -> String) : AiHelper {
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "ai-helper").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    private var client: AnthropicClient? = null
    private var clientKey = ""

    private val format: JsonOutputFormat by lazy {
        val schema = JsonOutputFormat.Schema.builder()
        AiProtocol.SCHEMA.forEach { (k, v) -> schema.putAdditionalProperty(k, JsonValue.from(v)) }
        JsonOutputFormat.builder().schema(schema.build()).build()
    }

    private fun client(k: String): AnthropicClient {
        if (client == null || clientKey != k) {
            client = AnthropicOkHttpClient.builder()
                .apiKey(k)
                .timeout(Duration.ofSeconds(8)) // a courtside answer is useless after a few seconds
                .maxRetries(1)
                .build()
            clientKey = k
        }
        return client!!
    }

    /** One short request: low effort, JSON shaped by [AiProtocol.SCHEMA]. */
    fun params(turn: String, model: String): MessageCreateParams = MessageCreateParams.builder()
        .model(model.ifBlank { AiProtocol.DEFAULT_MODEL })
        .maxTokens(1024L)
        .system(AiProtocol.SYSTEM)
        .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).format(format).build())
        .addUserMessage(turn)
        .build()

    override fun interpret(words: String, state: MatchState, names: TeamNames, voice: Lang, listen: Lang, done: (AiResult) -> Unit) {
        val k = key()
        if (k.isBlank()) { done(AiResult.Failed("no API key")); return }
        val turn = AiProtocol.userTurn(words, state, names, voice, listen)
        worker.execute {
            val result = try {
                val msg = client(k).messages().create(params(turn, model()))
                if (msg.stopReason().orElse(null) == StopReason.REFUSAL) AiResult.Failed("refused")
                else {
                    val text = msg.content().mapNotNull { b -> b.text().orElse(null)?.text() }.joinToString("")
                    AiResult.Ok(AiProtocol.parse(text))
                }
            } catch (e: UnauthorizedException) {
                AiResult.Failed("the API key was not accepted")
            } catch (e: RateLimitException) {
                AiResult.Failed("rate limited, try again in a moment")
            } catch (e: AnthropicServiceException) {
                AiResult.Failed("API error ${e.statusCode()}")
            } catch (e: AnthropicIoException) {
                AiResult.Failed("no connection")
            } catch (e: Exception) {
                AiResult.Failed(e.message ?: e.javaClass.simpleName)
            }
            main.post { done(result) }
        }
    }
}
