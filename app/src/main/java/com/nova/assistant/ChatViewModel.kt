package com.nova.assistant

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

 data class NovaChatState(
    val ready: Boolean = false,
    val loading: Boolean = false,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val busy: Boolean = false,
    val reply: String = "سلام! من نوا هستم. آماده‌ام باهات صحبت کنم ✨",
    val error: String? = null
)

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val executor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private val _state = MutableStateFlow(NovaChatState())
    val state: StateFlow<NovaChatState> = _state.asStateFlow()

    fun prepareModel() {
        if (_state.value.loading || _state.value.downloading || _state.value.ready) return
        scope.launch {
            val model = OfflineModel.file(getApplication())
            if (!model.exists()) {
                _state.update { it.copy(downloading = true, progress = 0, error = null) }
                try {
                    withContext(Dispatchers.IO) {
                        OfflineModel.download(getApplication()) { p -> _state.update { it.copy(progress = p) } }
                    }
                } catch (e: Exception) {
                    _state.update { it.copy(downloading = false, error = "دانلود مدل کامل نشد: ${e.message ?: "خطای شبکه"}") }
                    return@launch
                }
                _state.update { it.copy(downloading = false) }
            }
            _state.update { it.copy(loading = true, error = null) }
            var initializedEngine: Engine? = null
            try {
                val newEngine = Engine(EngineConfig(
                    modelPath = model.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = getApplication<Application>().cacheDir.absolutePath
                ))
                newEngine.initialize()
                initializedEngine = newEngine
                engine = newEngine
                conversation = newEngine.createConversation(
                    ConversationConfig(systemInstruction = Contents.of(
                        "تو NOVA هستی؛ یک دستیار رباتیک مهربان، باهوش و خوش‌برخورد. " +
                        "به فارسی روان و طبیعی پاسخ بده مگر کاربر انگلیسی صحبت کند. " +
                        "پاسخ‌ها روشن، مفید و دوستانه باشند. ادعا نکن احساسات انسانی واقعی داری؛ " +
                        "می‌توانی حالت چهره‌ی نمایشی خود را با لبخند کاربر هماهنگ کنی."
                    ))
                )
                _state.update { it.copy(ready = true, loading = false, reply = "مدل آفلاین نوا آماده است. از این به بعد برای گفتگو به اینترنت نیاز ندارم 💙") }
            } catch (e: Exception) {
                try { conversation?.close() } catch (_: Exception) {}
                conversation = null
                try { initializedEngine?.close() } catch (_: Exception) {}
                engine = null
                _state.update { it.copy(loading = false, ready = false, error = "راه‌اندازی مدل انجام نشد: ${e.message ?: "خطای مدل"}") }
            }
        }
    }

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || !_state.value.ready || _state.value.busy) return
        scope.launch {
            _state.update { it.copy(busy = true, reply = "", error = null) }
            try {
                // LiteRT-LM 0.18.x streams Message objects, not raw String chunks.
                conversation!!.sendMessageStream(prompt).collect { message ->
                    val chunk = message.text
                    if (chunk.isNotEmpty()) {
                        _state.update { current -> current.copy(reply = current.reply + chunk) }
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(error = "پاسخ‌گویی با خطا روبه‌رو شد: ${e.message ?: "خطای ناشناخته"}") }
            } finally { _state.update { it.copy(busy = false) } }
        }
    }

    override fun onCleared() {
        scope.launch {
            try { conversation?.close() } catch (_: Exception) {}
            conversation = null
            try { engine?.close() } catch (_: Exception) {}
            engine = null
            executor.shutdown()
        }.invokeOnCompletion { scope.cancel() }
    }
}
