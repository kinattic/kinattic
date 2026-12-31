package app.fittrack.planner

import app.fittrack.plugin.web.Network
import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.tr
import app.fittrack.content.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Base64

data class HttpResponse(val code: Int, val body: String)

/** The one thing the clients need from the network, so tests can fake it. */
fun interface HttpTransport {
    fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse

    /** Posts a body that is not text, such as a form with a recording in it. */
    fun post(url: String, headers: Map<String, String>, body: ByteArray): HttpResponse = throw UnsupportedOperationException()
}

/** Plain java.net transport: no extra libraries in the APK. Blocking; call it off the main thread. */
class UrlConnectionTransport(private val timeoutMs: Int = 180_000) : HttpTransport {
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse =
        request(method, url, headers, body?.toByteArray(Charsets.UTF_8))

    override fun post(url: String, headers: Map<String, String>, body: ByteArray): HttpResponse = request("POST", url, headers, body)

    private fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpResponse {
        val conn = Network.open(LlmClient.ASSISTANT_ID, url)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = timeoutMs
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }
}

data class Completion(
    val text: String,
    val inputTokens: Long,
    val outputTokens: Long,
    /** True when the reply stopped at the output ceiling, so the JSON is probably cut off. */
    val truncated: Boolean,
    /** Web searches the provider ran for this reply (0 when search was off or unsupported). */
    val webSearches: Int = 0,
)

class LlmException(message: String, val httpCode: Int? = null) : IOException(message)

/** One request shape per provider, all plain HTTPS + JSON. */
class LlmClient(private val transport: HttpTransport = UrlConnectionTransport()) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * @param webSearch let the model search the web before answering, where the provider offers it
     *   through this API: Anthropic (web search tool), OpenRouter (web plugin), Gemini (Google Search
     *   grounding). OpenAI's Chat Completions has no search for general models, so it is ignored there.
     * @param files photos, PDFs and text files the person attached; sent ahead of [user].
     */
    fun complete(
        provider: ProviderId, apiKey: String, model: String, system: String, user: String,
        maxOutputTokens: Int, effort: Effort, webSearch: Boolean = false,
        files: List<AiAttachment> = emptyList(),
    ): Completion =
        when (provider) {
            ProviderId.ANTHROPIC -> anthropic(apiKey, model, system, user, maxOutputTokens, effort, webSearch, files)
            ProviderId.OPENAI -> chatCompletions(OPENAI_BASE, apiKey, model, system, user, maxOutputTokens, emptyMap(), webSearch = false, files)
            ProviderId.OPENROUTER -> chatCompletions(OPENROUTER_BASE, apiKey, model, system, user, maxOutputTokens, OPENROUTER_HEADERS, webSearch, files)
            ProviderId.GEMINI -> gemini(apiKey, model, system, user, maxOutputTokens, webSearch, files)
        }

    /** Model ids the key can use, for the model picker. OpenRouter also reports prices. */
    fun listModels(provider: ProviderId, apiKey: String): ModelList = when (provider) {
        ProviderId.ANTHROPIC -> {
            val o = get("$ANTHROPIC_BASE/models?limit=1000", anthropicHeaders(apiKey))
            ModelList(o.arr("data").mapNotNull { it.jsonObject.string("id") })
        }
        ProviderId.OPENAI -> {
            val o = get("$OPENAI_BASE/models", mapOf("Authorization" to "Bearer $apiKey"))
            ModelList(o.arr("data").mapNotNull { it.jsonObject.string("id") }.filter { CHAT_MODEL.containsMatchIn(it) }.sorted())
        }
        ProviderId.OPENROUTER -> {
            val o = get("$OPENROUTER_BASE/models", mapOf("Authorization" to "Bearer $apiKey") + OPENROUTER_HEADERS)
            val prices = HashMap<String, Price>()
            val ids = o.arr("data").mapNotNull { m ->
                val obj = m.jsonObject
                val id = obj.string("id") ?: return@mapNotNull null
                val pricing = obj["pricing"] as? JsonObject
                val pin = pricing?.string("prompt")?.toDoubleOrNull()
                val pout = pricing?.string("completion")?.toDoubleOrNull()
                // "-1" marks a router whose price depends on the model it picks: not a real price.
                if (pin != null && pout != null && pin >= 0 && pout >= 0) prices[id] = Price(pin * 1_000_000, pout * 1_000_000)
                id
            }
            ModelList(ModelSort.freeFirst(ids, prices), prices)
        }
        ProviderId.GEMINI -> {
            val o = get("$GEMINI_BASE/models?pageSize=1000", mapOf("x-goog-api-key" to apiKey))
            ModelList(
                o.arr("models").mapNotNull { m ->
                    val obj = m.jsonObject
                    val methods = (obj["supportedGenerationMethods"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    if ("generateContent" in methods) obj.string("name")?.removePrefix("models/") else null
                },
            )
        }
    }

    data class ModelList(val ids: List<String>, val prices: Map<String, Price> = emptyMap())

    object ModelSort {
        /** Free models (both prices 0, or a ":free" id) first, then the rest; each group by id. */
        fun freeFirst(ids: List<String>, prices: Map<String, Price>): List<String> =
            ids.distinct().sortedWith(compareBy({ !isFree(it, prices) }, { it }))

        fun isFree(id: String, prices: Map<String, Price>): Boolean =
            id.endsWith(":free") || prices[id]?.let { it.inputPerMTok == 0.0 && it.outputPerMTok == 0.0 } == true
    }

    enum class Effort { LOW, MEDIUM }

    // --- Anthropic Messages API ------------------------------------------------

    private fun anthropicHeaders(apiKey: String) = mapOf(
        "x-api-key" to apiKey,
        "anthropic-version" to ANTHROPIC_VERSION,
        "content-type" to "application/json",
    )

    internal fun anthropicBody(
        model: String, system: String, user: String, maxOutputTokens: Int, effort: Effort,
        webSearch: Boolean = false, priorAssistant: JsonArray? = null, files: List<AiAttachment> = emptyList(),
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", maxOutputTokens)
        put("system", system)
        putJsonArray("messages") {
            add(buildJsonObject { put("role", "user"); put("content", content(user, files, ::anthropicPart)) })
            // A paused server-tool turn is continued by sending its content back as is.
            if (priorAssistant != null) add(buildJsonObject { put("role", "assistant"); put("content", priorAssistant) })
        }
        // Current Claude models think adaptively; effort sets how hard (and how many tokens).
        if (supportsEffort(model)) putJsonObject("output_config") { put("effort", effort.name.lowercase()) }
        if (webSearch) putJsonArray("tools") {
            add(buildJsonObject {
                put("type", anthropicWebSearchTool(model))
                put("name", "web_search")
                put("max_uses", MAX_WEB_SEARCHES)
            })
        }
    }

    private fun anthropic(apiKey: String, model: String, system: String, user: String, maxOutputTokens: Int, effort: Effort, webSearch: Boolean, files: List<AiAttachment>): Completion {
        var o = post("$ANTHROPIC_BASE/messages", anthropicHeaders(apiKey), anthropicBody(model, system, user, maxOutputTokens, effort, webSearch, files = files))
        var input = 0L
        var output = 0L
        var searches = 0
        fun count(r: JsonObject) {
            val usage = r["usage"] as? JsonObject
            input += usage.num("input_tokens")
            output += usage.num("output_tokens")
            searches += (usage?.get("server_tool_use") as? JsonObject).num("web_search_requests").toInt()
        }
        count(o)
        // Long server-tool turns can pause; continue them a couple of times at most.
        var continued = 0
        while (o.string("stop_reason") == "pause_turn" && continued < 2) {
            val content = o["content"] as? JsonArray ?: break
            o = post("$ANTHROPIC_BASE/messages", anthropicHeaders(apiKey), anthropicBody(model, system, user, maxOutputTokens, effort, webSearch, content, files))
            count(o)
            continued++
        }
        val stop = o.string("stop_reason")
        if (stop == "refusal") throw LlmException("The model declined this request. Try rewording it.")
        val text = o.arr("content").filter { (it as? JsonObject)?.string("type") == "text" }
            .joinToString("") { it.jsonObject.string("text").orEmpty() }
        return Completion(text, input, output, stop == "max_tokens", searches)
    }

    // --- OpenAI-style Chat Completions (OpenAI, OpenRouter) ---------------------

    internal fun chatBody(model: String, system: String, user: String, maxOutputTokens: Int, webPlugin: Boolean = false, files: List<AiAttachment> = emptyList()): JsonObject = buildJsonObject {
        put("model", model)
        putJsonArray("messages") {
            add(buildJsonObject { put("role", "system"); put("content", system) })
            add(buildJsonObject { put("role", "user"); put("content", content(user, files, ::chatPart)) })
        }
        put("max_completion_tokens", maxOutputTokens)
        putJsonObject("response_format") { put("type", "json_object") }
        // OpenRouter's web plugin: runs a search and adds the results to the prompt, for any model.
        if (webPlugin) putJsonArray("plugins") {
            add(buildJsonObject { put("id", "web"); put("max_results", OPENROUTER_WEB_RESULTS) })
        }
    }

    private fun chatCompletions(
        base: String, apiKey: String, model: String, system: String, user: String,
        maxOutputTokens: Int, extra: Map<String, String>, webSearch: Boolean, files: List<AiAttachment>,
    ): Completion {
        val headers = mapOf("Authorization" to "Bearer $apiKey", "Content-Type" to "application/json") + extra
        val o = post("$base/chat/completions", headers, chatBody(model, system, user, maxOutputTokens, webSearch, files))
        val choice = o.arr("choices").firstOrNull()?.jsonObject ?: throw LlmException("The reply had no content.")
        val message = choice["message"] as? JsonObject
        message?.string("refusal")?.let { throw LlmException("The model declined: $it") }
        val usage = o["usage"] as? JsonObject
        return Completion(
            message?.string("content").orEmpty(),
            usage.num("prompt_tokens"),
            usage.num("completion_tokens"),
            choice.string("finish_reason") == "length",
            if (webSearch) 1 else 0,
        )
    }

    // --- Google Gemini generateContent -----------------------------------------

    internal fun geminiBody(
        system: String, user: String, maxOutputTokens: Int, webSearch: Boolean = false, files: List<AiAttachment> = emptyList(),
    ): JsonObject = buildJsonObject {
        putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", system) }) } }
        putJsonArray("contents") {
            add(buildJsonObject { put("role", "user"); putJsonArray("parts") { files.forEach { add(geminiPart(it)) }; add(buildJsonObject { put("text", user) }) } })
        }
        putJsonObject("generationConfig") {
            put("maxOutputTokens", maxOutputTokens)
            put("responseMimeType", "application/json")
        }
        // Grounding with Google Search.
        if (webSearch) putJsonArray("tools") { add(buildJsonObject { putJsonObject("google_search") {} }) }
    }

    private fun gemini(apiKey: String, model: String, system: String, user: String, maxOutputTokens: Int, webSearch: Boolean, files: List<AiAttachment>): Completion {
        val url = "$GEMINI_BASE/models/${URLEncoder.encode(model, "UTF-8")}:generateContent"
        return geminiReply(post(url, geminiHeaders(apiKey), geminiBody(system, user, maxOutputTokens, webSearch, files)))
    }

    /** Asks Gemini to write out a recording as [system] says. */
    fun transcribeWithGemini(apiKey: String, model: String, system: String, note: VoiceNote, maxOutputTokens: Int): Completion {
        val body = buildJsonObject {
            putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", system) }) } }
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        add(buildJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", note.mimeType)
                                put("data", Base64.getEncoder().encodeToString(note.audio))
                            }
                        })
                        add(buildJsonObject { put("text", "Write out this recording.") })
                    }
                })
            }
            putJsonObject("generationConfig") {
                put("maxOutputTokens", maxOutputTokens)
                put("responseMimeType", "application/json")
                // Writing down speech needs little thought; the default level is slower and costs more.
                putJsonObject("thinkingConfig") { put("thinkingLevel", "low") }
            }
        }
        return geminiReply(post("$GEMINI_BASE/models/${URLEncoder.encode(model, "UTF-8")}:generateContent", geminiHeaders(apiKey), body))
    }

    /** What a speech-to-text service heard; [costUsd] when it reports its price. */
    data class Transcript(val text: String, val inputTokens: Long, val outputTokens: Long, val costUsd: Double?)

    /** @param language two-letter code of the language most likely spoken. */
    fun transcribeWithOpenRouter(apiKey: String, model: String, note: VoiceNote, language: String): Transcript {
        val headers = mapOf("Authorization" to "Bearer $apiKey", "Content-Type" to "application/json") + OPENROUTER_HEADERS
        return transcript(post("$OPENROUTER_BASE/audio/transcriptions", headers, buildJsonObject {
            put("model", model)
            putJsonObject("input_audio") {
                put("data", Base64.getEncoder().encodeToString(note.audio))
                put("format", note.mimeType.substringAfter('/'))
            }
            put("language", language)
        }))
    }

    /** OpenAI takes recordings as an uploaded file only. */
    fun transcribeWithOpenAi(apiKey: String, model: String, note: VoiceNote): Transcript {
        val boundary = "fittrack-" + java.util.UUID.randomUUID()
        val head = "--$boundary\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n$model\r\n" +
            "--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.${note.mimeType.substringAfter('/')}\"\r\n" +
            "Content-Type: ${note.mimeType}\r\n\r\n"
        val headers = mapOf("Authorization" to "Bearer $apiKey", "Content-Type" to "multipart/form-data; boundary=$boundary")
        return transcript(parse(transport.post("$OPENAI_BASE/audio/transcriptions", headers, head.toByteArray() + note.audio + "\r\n--$boundary--\r\n".toByteArray())))
    }

    private fun transcript(o: JsonObject): Transcript {
        val usage = o["usage"] as? JsonObject
        val text = o.string("text") ?: throw LlmException("Unexpected reply from the provider.")
        return Transcript(text.trim(), usage.num("input_tokens"), usage.num("output_tokens"), (usage?.get("cost") as? JsonPrimitive)?.doubleOrNull)
    }

    private fun geminiHeaders(apiKey: String) = mapOf("x-goog-api-key" to apiKey, "Content-Type" to "application/json")

    private fun geminiReply(o: JsonObject): Completion {
        val candidate = o.arr("candidates").firstOrNull()?.jsonObject
            ?: throw LlmException("No answer: " + ((o["promptFeedback"] as? JsonObject)?.string("blockReason") ?: "empty reply"))
        val parts = ((candidate["content"] as? JsonObject)?.get("parts") as? JsonArray).orEmpty()
        val text = parts.filter { (it as? JsonObject)?.get("thought")?.jsonPrimitive?.contentOrNull != "true" }
            .joinToString("") { (it as? JsonObject)?.string("text").orEmpty() }
        val usage = o["usageMetadata"] as? JsonObject
        val out = usage.num("candidatesTokenCount") + usage.num("thoughtsTokenCount")
        val queries = ((candidate["groundingMetadata"] as? JsonObject)?.get("webSearchQueries") as? JsonArray)?.size ?: 0
        return Completion(text, usage.num("promptTokenCount"), out, candidate.string("finishReason") == "MAX_TOKENS", queries)
    }

    // --- Attached files ----------------------------------------------------------

    /** The user turn: plain text as before, or the files followed by the text. */
    private fun content(user: String, files: List<AiAttachment>, part: (AiAttachment) -> JsonObject): JsonElement =
        if (files.isEmpty()) JsonPrimitive(user)
        else buildJsonArray { files.forEach { add(part(it)) }; add(textPart(user)) }

    private fun textPart(text: String) = buildJsonObject { put("type", "text"); put("text", text) }

    private fun base64(f: AiAttachment): String = Base64.getEncoder().encodeToString(f.bytes)

    /** Text files go in as text for every provider: none of them reads more from the file itself. */
    private fun asText(f: AiAttachment) = "Attached file \"${f.name}\":\n${f.text}\n(end of \"${f.name}\")"

    private fun anthropicPart(f: AiAttachment): JsonObject = when (f.kind) {
        AiAttachment.Kind.TEXT -> textPart(asText(f))
        else -> buildJsonObject {
            put("type", if (f.kind == AiAttachment.Kind.PDF) "document" else "image")
            putJsonObject("source") { put("type", "base64"); put("media_type", f.mimeType); put("data", base64(f)) }
        }
    }

    private fun chatPart(f: AiAttachment): JsonObject = when (f.kind) {
        AiAttachment.Kind.TEXT -> textPart(asText(f))
        AiAttachment.Kind.IMAGE -> buildJsonObject {
            put("type", "image_url")
            putJsonObject("image_url") { put("url", "data:${f.mimeType};base64,${base64(f)}") }
        }
        AiAttachment.Kind.PDF -> buildJsonObject {
            put("type", "file")
            putJsonObject("file") { put("filename", f.name); put("file_data", "data:${f.mimeType};base64,${base64(f)}") }
        }
    }

    private fun geminiPart(f: AiAttachment): JsonObject = buildJsonObject {
        if (f.kind == AiAttachment.Kind.TEXT) put("text", asText(f))
        else putJsonObject("inline_data") { put("mime_type", f.mimeType); put("data", base64(f)) }
    }

    // --- Plumbing --------------------------------------------------------------

    private fun post(url: String, headers: Map<String, String>, body: JsonObject): JsonObject =
        parse(transport.send("POST", url, headers, body.toString()))

    private fun get(url: String, headers: Map<String, String>): JsonObject = parse(transport.send("GET", url, headers, null))

    private fun parse(r: HttpResponse): JsonObject {
        val obj = runCatching { json.parseToJsonElement(r.body).jsonObject }.getOrNull()
        if (r.code !in 200..299) throw LlmException(errorMessage(r.code, obj), r.code)
        return obj ?: throw LlmException("Unexpected reply from the provider.")
    }

    private fun errorMessage(code: Int, obj: JsonObject?): String {
        val err = obj?.get("error")
        val detail = when (err) {
            is JsonObject -> err.string("message")
            is JsonPrimitive -> err.contentOrNull
            else -> null
        } ?: obj?.string("message")
        val what = when (code) {
            400 -> "The provider rejected the request"
            401, 403 -> "The key was refused. Check it in Assistant settings"
            402 -> "The provider account has no credit left"
            404 -> "Model not found. Pick another model in Assistant settings"
            413 -> tr("The request is too big for the provider. Attach fewer or smaller files")
            429 -> "Rate limited or out of quota at the provider. Try again later"
            in 500..599 -> "The provider is having trouble. Try again shortly"
            else -> "Request failed ($code)"
        }
        return if (detail.isNullOrBlank()) "$what." else "$what: ${detail.take(300)}"
    }

    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()
    private fun JsonObject?.num(key: String): Long = (this?.get(key) as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() } ?: 0L

    companion object {
        /** The assistant's plugin id, which its connections go out under. */
        const val ASSISTANT_ID = "app.fittrack.plan.ai"

        /** The only addresses the assistant talks to: the AI providers. */
        val hosts: Set<String> get() = setOf(ANTHROPIC_BASE, OPENAI_BASE, OPENROUTER_BASE, GEMINI_BASE).mapTo(HashSet()) { java.net.URI(it).host }

        const val ANTHROPIC_BASE = "https://api.anthropic.com/v1"
        const val ANTHROPIC_VERSION = "2026-10-21"
        const val OPENAI_BASE = "https://api.openai.com/v1"
        const val OPENROUTER_BASE = "https://openrouter.ai/api/v1"
        const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"

        /** OpenRouter's optional app attribution headers. */
        val OPENROUTER_HEADERS = mapOf("X-Title" to "KinAttic")

        /** Searches one Anthropic reply may run. */
        const val MAX_WEB_SEARCHES = 3

        /** Pages OpenRouter's web plugin adds to the prompt. */
        const val OPENROUTER_WEB_RESULTS = 4

        /** Which providers can search the web through the API this client uses. */
        fun canSearchWeb(provider: ProviderId): Boolean = provider != ProviderId.OPENAI

        /** Dynamic-filtering web search on Claude 4.6 and later; the basic tool on older models. */
        fun anthropicWebSearchTool(model: String): String {
            val m = model.substringAfterLast('/')
            return if (supportsEffort(m) && !m.startsWith("claude-opus-4-5")) "web_search_20260318" else "web_search_20250305"
        }

        /** Text chat models in OpenAI's list (skips embeddings, audio, image, moderation). */
        private val CHAT_MODEL = Regex("^(gpt-|o\\d|chatgpt-)(?!.*(audio|realtime|image|transcribe|tts|search))")

        /** Claude models that take output_config.effort (4.6 and later families, Haiku 5.5). */
        fun supportsEffort(model: String): Boolean {
            val m = model.substringAfterLast('/')
            if (!m.startsWith("claude-")) return false
            if (m.startsWith("claude-haiku-4") || m.contains("-3-") || m.startsWith("claude-sonnet-4-5") || m.startsWith("claude-opus-4-1")) return false
            return true
        }
    }
}
