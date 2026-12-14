package com.aistudio.bravova.app

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.domain.AssistantPort
import com.aistudio.bravova.domain.BravIaEngine
import com.aistudio.bravova.domain.BravIaRequest
import com.aistudio.bravova.domain.ChatMessage
import com.aistudio.bravova.domain.Conversation
import com.aistudio.bravova.domain.GroundedReply
import com.aistudio.bravova.domain.Ports
import com.aistudio.bravova.domain.RawAiReply
import com.aistudio.bravova.domain.ReplySource
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.load
import com.aistudio.bravova.domain.save
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

/** Conversación con Bravo IA: envía, muestra en vivo, ancla al catálogo y guarda el historial */
class BravIaModel(private val scope: CoroutineScope, private val assistant: AssistantPort = Ports.assistant) {
    val messages = mutableStateListOf<ChatMessage>()
    var isBusy by mutableStateOf(false)
        private set
    val history = mutableStateListOf<Conversation>().apply { addAll(Ports.persistence.load<List<Conversation>>(HISTORY_KEY).orEmpty()) }
    private var conversationId = UUID.randomUUID().toString()
    var store: StoreMode = StoreMode.BRAVO
        private set
    private var job: Job? = null
    private val pendingImages = HashMap<String, ByteArray>()

    // Historial

    fun newConversation() {
        detach()
        messages.clear()
        pendingImages.clear()
        conversationId = UUID.randomUUID().toString()
    }

    fun open(c: Conversation) {
        detach()
        store = StoreMode.named(c.store)
        messages.clear()
        messages.addAll(c.messages.map { it.copy(isStreaming = false) })
        pendingImages.clear()
        conversationId = c.id
    }

    fun deleteConversation(id: String) {
        history.removeAll { it.id == id }
        persist()
        if (id == conversationId) newConversation()
    }

    private fun saveConversation() {
        if (messages.none { !it.fromUser && !it.isStreaming }) return
        history.removeAll { it.id == conversationId }
        history.add(0, Conversation(conversationId, store.raw, messages = messages.toList()))
        while (history.size > 30) history.removeAt(history.lastIndex)
        persist()
    }

    private fun persist() = Ports.persistence.save<List<Conversation>>(history.toList(), HISTORY_KEY)

    // Acciones sobre una respuesta

    fun rate(id: String, value: Int) {
        val i = messages.indexOfFirst { it.id == id }
        if (i < 0) return
        messages[i] = messages[i].copy(rating = if (messages[i].rating == value) null else value)
        saveConversation()
    }

    /** Vuelve a pedir la respuesta a la pregunta anterior a ese mensaje */
    fun retry(id: String, store: StoreMode) {
        val i = messages.indexOfFirst { it.id == id }
        if (isBusy || i < 1 || !messages[i - 1].fromUser) return
        val prev = messages[i - 1]
        val image = pendingImages.remove(prev.id)
        messages.removeAt(i)
        messages.removeAt(i - 1)
        this.store = store
        resolve(prev.text, store, image)
    }

    fun send(raw: String, store: StoreMode, imageJpeg: ByteArray? = null) {
        val query = raw.trim()
        if ((query.isEmpty() && imageJpeg == null) || isBusy) return
        this.store = store
        resolve(query.ifEmpty { "¿Qué ves en esta foto y qué me recomiendas del catálogo?" }, store, imageJpeg)
    }

    private fun resolve(query: String, store: StoreMode, image: ByteArray?) {
        val priorMessages = messages.toList()
        val turns = BravIaEngine.historyTurns(priorMessages)
        val userMsg = ChatMessage(fromUser = true, text = query, hadImage = image != null)
        if (image != null) {
            pendingImages[userMsg.id] = image
            if (pendingImages.size > 6) {
                val keep = priorMessages.takeLast(12).map { it.id }.toSet() + userMsg.id
                pendingImages.keys.retainAll(keep)
            }
        }
        messages += userMsg
        messages += ChatMessage(fromUser = false, text = "", isStreaming = true)
        val index = messages.lastIndex
        isBusy = true
        val catalog = Catalog.shared
        val request = BravIaRequest(
            query, store, image, turns, catalog.products(store), catalog.recipes,
            previousMessages = priorMessages, catalogRevision = catalog.content.revision,
        ) { catalog.availableProduct(it) }
        val owner = conversationId
        job = scope.launch {
            try {
                answer(request, index)
            } finally {
                // Si mientras tanto se abrió otra conversación, esta respuesta ya no le toca
                if (conversationId == owner) {
                    isBusy = false
                    if (index in messages.indices) messages[index] = messages[index].copy(isStreaming = false)
                    saveConversation()
                }
            }
        }
    }

    private suspend fun streamOnce(r: BravIaRequest, index: Int): String {
        var raw = ""
        assistant.stream(r.instruction, BravIaEngine.RESPONSE_SCHEMA, r.history, r.prompt, r.image).collect { chunk ->
            raw += chunk
            showLive(raw, index)
        }
        return raw
    }

    /** Pide la respuesta al asistente y la ancla al catálogo; si no hay IA, responde el motor local */
    private suspend fun answer(r: BravIaRequest, index: Int) {
        if (!assistant.isAvailable) return applyLocal(r, index, "esta versión no tiene acceso al asistente.")
        var raw = ""
        try {
            raw = streamOnce(r, index)
            BravIaEngine.parseReply(raw)?.takeIf {
                it.answer.isNotBlank() || it.products.isNotEmpty() || it.recipeId != null
            }?.let { return apply(r.ground(it), index, ReplySource.GEMINI, null) }

            // Si el JSON vino cortado o sin cerrar, reintentamos una vez antes de usar texto parcial o respuesta local
            if (BravIaEngine.looksLikeJson(raw)) {
                if (index in messages.indices) messages[index] = messages[index].copy(text = "")
                val retried = streamOnce(r, index)
                BravIaEngine.parseReply(retried)?.takeIf {
                    it.answer.isNotBlank() || it.products.isNotEmpty() || it.recipeId != null
                }?.let { return apply(r.ground(it), index, ReplySource.GEMINI, null) }

                val bestPartial = listOf(retried, raw).mapNotNull { BravIaEngine.streamingAnswer(it) }.maxByOrNull { it.length }
                if (!bestPartial.isNullOrBlank()) {
                    val partial = RawAiReply(bestPartial, emptyList(), r.recipe?.id, null)
                    return apply(r.ground(partial), index, ReplySource.PARTIAL, "La respuesta quedó incompleta. Toca Reintentar si falta algo.")
                }
                return applyLocal(r, index, "Gemini no devolvió texto.")
            }

            val parsed = BravIaEngine.fromPlainText(raw)
            if (parsed.answer.isBlank() && parsed.products.isEmpty()) {
                return applyLocal(r, index, "Gemini no devolvió texto.")
            }
            apply(r.ground(parsed), index, ReplySource.GEMINI, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            applyFailure(e, raw, r, index)
        }
    }

    private fun showLive(raw: String, index: Int) {
        val live = BravIaEngine.streamingAnswer(raw) ?: return
        if (index in messages.indices) messages[index] = messages[index].copy(text = BravIaEngine.sanitize(live))
    }

    /** Si se cortó a mitad, se conserva lo que ya se leía (con aviso) en vez de una respuesta genérica */
    private fun applyFailure(error: Throwable, raw: String, r: BravIaRequest, index: Int) {
        val reason = error.message ?: "sin conexión con el asistente"
        val partial = BravIaEngine.streamingAnswer(raw)
        if (partial.isNullOrBlank()) return applyLocal(r, index, reason)
        apply(r.ground(RawAiReply(partial, emptyList(), r.recipe?.id, null)), index, ReplySource.PARTIAL, "Respuesta incompleta: $reason")
    }

    private fun applyLocal(r: BravIaRequest, index: Int, reason: String) =
        apply(r.localReply(), index, ReplySource.LOCAL, "Respuesta sin IA: $reason")

    fun stop() { job?.cancel() }

    /** Corta la respuesta en curso y deja escribir de inmediato en la conversación nueva */
    private fun detach() {
        stop()
        job = null
        isBusy = false
    }

    private fun apply(reply: GroundedReply, i: Int, source: ReplySource, notice: String?) {
        if (i !in messages.indices) return
        messages[i] = messages[i].copy(
            text = reply.text, items = reply.items, recipe = reply.recipe, total = reply.total,
            budgetExceededBy = reply.budgetExceededBy, source = source, notice = notice,
        )
        // Para la prueba del CI (sin datos personales ni la clave)
        Log.i("BravoVa", "BRAVIA_FUENTE=${source.name.lowercase()}" + (notice?.let { " ($it)" } ?: ""))
    }

    private companion object {
        const val HISTORY_KEY = "conversaciones"
    }
}
