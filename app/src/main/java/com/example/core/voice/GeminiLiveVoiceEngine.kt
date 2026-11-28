package com.example.core.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.assistant.AssistantSessionStateManager
import com.example.core.assistant.VoiceSubsystemPhase
import com.example.domain.model.VerifiedModelCatalog
import com.example.domain.model.VoicePreferences
import com.example.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject

sealed interface LiveVoiceSessionStatus {
  data object Disconnected : LiveVoiceSessionStatus

  data object Connecting : LiveVoiceSessionStatus

  data object Active : LiveVoiceSessionStatus

  data object Paused : LiveVoiceSessionStatus

  data class Reconnecting(val attempt: Int) : LiveVoiceSessionStatus

  data class Failed(val message: String) : LiveVoiceSessionStatus
}

/**
 * Direct OkHttp WebSocket Bidirectional Speech-to-Speech (S2S) engine for Gemini Multimodal Live API.
 * - Zero Firebase dependency: connects straight to `BidiGenerateContent` with the user's Gemini API key.
 * - Captures 16kHz PCM Mono audio with hardware AcousticEchoCanceler & NoiseSuppressor.
 * - Plays 24kHz PCM Mono audio through low-latency [AudioTrack] and drives Smoke Orb metrics.
 * - Supports instant barge-in interruption, Female/Male personas (Aoede/Kore/Puck/Charon),
 *   mute/unmute, pause/resume, and automatic fallback to standard SpeechRecognizer + TTS if unkeyed/offline.
 */
@Singleton
class GeminiLiveVoiceEngine @Inject constructor(
  @ApplicationContext private val context: Context,
  private val audioSmokeAnalyzer: AudioSmokeAnalyzer,
  private val sessionStateManager: AssistantSessionStateManager,
  private val connectionManager: LiveConnectionManager,
  private val micManager: MicrophoneInputManager,
  private val liveVoiceSessionManager: LiveVoiceSessionManager,
  private val audioOutputAnalyzer: AudioOutputAnalyzer,
  private val settingsRepository: SettingsRepository,
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  @Volatile private var activeWebSocket: WebSocket? = null
  @Volatile private var audioTrack: AudioTrack? = null
  @Volatile private var playbackChannel: Channel<ByteArray>? = null
  @Volatile private var lastVisualFrameSentAtMs: Long = 0L

  private var sessionJob: Job? = null
  private var micStreamJob: Job? = null
  private var audioPlayJob: Job? = null
  private var reconnectJob: Job? = null
  private var outputDecayJob: Job? = null
  private var focusRequest: AudioFocusRequest? = null

  private val isUserPaused = AtomicBoolean(false)
  private val isUserMuted = AtomicBoolean(false)
  private val isShuttingDown = AtomicBoolean(false)
  private val isAiSpeakingNow = AtomicBoolean(false)

  private var lastPreferences: VoicePreferences = VoicePreferences()
  private var lastSystemInstruction: String = DEFAULT_SYSTEM_INSTRUCTION
  private var lastAllowInterruptions: Boolean = true
  private var lastApiKey: String = ""
  private var reconnectAttempts = 0

  private val _status = MutableStateFlow<LiveVoiceSessionStatus>(LiveVoiceSessionStatus.Disconnected)
  val status: StateFlow<LiveVoiceSessionStatus> = _status.asStateFlow()

  private val _userTranscript = MutableStateFlow("")
  val userTranscript: StateFlow<String> = _userTranscript.asStateFlow()

  private val _assistantTranscript = MutableStateFlow("")
  val assistantTranscript: StateFlow<String> = _assistantTranscript.asStateFlow()

  private val focusListener =
    AudioManager.OnAudioFocusChangeListener { focusChange ->
      when (focusChange) {
        AudioManager.AUDIOFOCUS_LOSS,
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
          if (_status.value == LiveVoiceSessionStatus.Active && !isUserPaused.get()) {
            pauseSessionInternal(reasonToast = null)
          }
        }
        AudioManager.AUDIOFOCUS_GAIN -> Unit
      }
    }

  fun isLiveApiConfigured(geminiApiKey: String): Boolean =
    connectionManager.isLiveApiConfigured(geminiApiKey)

  fun hasMicPermission(): Boolean = micManager.hasMicPermission()

  fun startSession(
    preferences: VoicePreferences,
    systemInstruction: String? = null,
    allowInterruptions: Boolean = true,
    onFallbackRequired: ((String) -> Unit)? = null,
  ) {
    lastPreferences = preferences
    lastSystemInstruction =
      connectionManager.buildSystemInstruction(systemInstruction, preferences.preferredLanguage)
    lastAllowInterruptions = allowInterruptions

    if (!hasMicPermission()) {
      val msg = "Microphone permission is required for Live Voice."
      _status.value = LiveVoiceSessionStatus.Failed(msg)
      liveVoiceSessionManager.onFailed(msg)
      sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.ERROR, msg)
      return
    }

    isShuttingDown.set(false)
    isUserPaused.set(false)
    isUserMuted.set(false)
    reconnectAttempts = 0

    micManager.acquireExclusiveForExternal(OWNER_TAG)
    sessionJob?.cancel()
    reconnectJob?.cancel()
    outputDecayJob?.cancel()

    _status.value = LiveVoiceSessionStatus.Connecting
    liveVoiceSessionManager.onBeginSession(preferences, allowInterruptions)
    sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.CONNECTING)

    sessionJob =
      scope.launch {
        try {
          val apiKey = settingsRepository.getSettingsSnapshot().geminiApiKey.trim()
          lastApiKey = apiKey
          if (apiKey.isBlank()) {
            val msg = "Add your Gemini API key in Settings for Gemini Live S2S; using standard Speech + TTS."
            connectionManager.markFallbackContinuous(msg)
            _status.value = LiveVoiceSessionStatus.Failed(msg)
            micManager.releaseExternalOwnership(OWNER_TAG)
            onFallbackRequired?.invoke(msg)
            return@launch
          }

          closeSocketAndAudioQuietly()
          requestLiveAudioFocus()
          connectAndRunBidiSession(
            apiKey = apiKey,
            modelId = VerifiedModelCatalog.DEFAULT_LIVE_AUDIO_MODEL_ID,
            allowModelFallback = true,
            onFallbackRequired = onFallbackRequired,
          )
        } catch (ce: CancellationException) {
          throw ce
        } catch (t: Throwable) {
          Log.w(TAG, "Gemini Live S2S error", t)
          closeSocketAndAudioQuietly()
          micManager.releaseExternalOwnership(OWNER_TAG)
          if (!isShuttingDown.get() && !isUserPaused.get()) {
            val errMsg =
              t.localizedMessage?.takeIf { it.isNotBlank() } ?: "Unable to connect to Gemini Live session."
            if (reconnectAttempts == 0 && isTransientNetworkError(t)) {
              scheduleBoundedReconnect(onFallbackRequired)
            } else {
              _status.value = LiveVoiceSessionStatus.Failed(errMsg)
              liveVoiceSessionManager.onFailed(errMsg)
              sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.ERROR, errMsg)
              onFallbackRequired?.invoke(errMsg)
            }
          }
        }
      }
  }

  private suspend fun connectAndRunBidiSession(
    apiKey: String,
    modelId: String,
    allowModelFallback: Boolean,
    onFallbackRequired: ((String) -> Unit)?,
  ) {
    val setupConfirmed = CompletableDeferred<Result<Unit>>()
    val sessionClosed = CompletableDeferred<Unit>()
    val aiTextAccum = StringBuilder()

    val channel = Channel<ByteArray>(capacity = 96)
    playbackChannel = channel
    startPcmPlaybackLoop(channel)

    lateinit var socket: WebSocket
    socket =
      connectionManager.openWebSocket(
        apiKey = apiKey,
        listener =
          object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
              val setupJson =
                LiveConnectionManager.buildBidiSetupPayloadJson(
                  modelId = modelId,
                  preferences = lastPreferences,
                  systemInstruction = lastSystemInstruction,
                )
              webSocket.send(setupJson)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
              handleServerPayload(text, setupConfirmed, aiTextAccum, channel)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
              handleServerPayload(bytes.utf8(), setupConfirmed, aiTextAccum, channel)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
              if (!setupConfirmed.isCompleted) {
                setupConfirmed.complete(
                  Result.failure(IllegalStateException("Live handshake closed ($code): $reason"))
                )
              }
              sessionClosed.complete(Unit)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
              if (!setupConfirmed.isCompleted) {
                setupConfirmed.complete(
                  Result.failure(IllegalStateException("Live socket closed ($code): $reason"))
                )
              }
              sessionClosed.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
              if (!setupConfirmed.isCompleted) {
                setupConfirmed.complete(Result.failure(t))
              }
              sessionClosed.complete(Unit)
            }
          },
      )
    activeWebSocket = socket

    val handshake =
      withTimeout(12_000L) {
        setupConfirmed.await()
      }
    if (handshake.isFailure) {
      val err = handshake.exceptionOrNull() ?: IllegalStateException("Live setup failed.")
      closeSocketAndAudioQuietly()
      if (allowModelFallback && modelId != LiveConnectionManager.FALLBACK_LIVE_MODEL_ID) {
        connectAndRunBidiSession(
          apiKey = apiKey,
          modelId = LiveConnectionManager.FALLBACK_LIVE_MODEL_ID,
          allowModelFallback = false,
          onFallbackRequired = onFallbackRequired,
        )
        return
      }
      throw err
    }

    if (isShuttingDown.get()) {
      closeSocketAndAudioQuietly()
      return
    }

    connectionManager.markConnected()
    _status.value = LiveVoiceSessionStatus.Active
    liveVoiceSessionManager.onHandshakeSucceeded()
    sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.LISTENING)

    startMicPcmStreaming(socket)
    sessionClosed.await()

    if (!isShuttingDown.get() && !isUserPaused.get()) {
      scheduleBoundedReconnect(onFallbackRequired)
    }
  }

  private fun handleServerPayload(
    rawText: String,
    setupConfirmed: CompletableDeferred<Result<Unit>>,
    aiTextAccum: StringBuilder,
    channel: Channel<ByteArray>,
  ) {
    val root = runCatching { JSONObject(rawText) }.getOrNull() ?: return
    if (root.has("setupComplete")) {
      setupConfirmed.complete(Result.success(Unit))
      return
    }
    if (root.has("goAway")) {
      return
    }
    val serverContent = root.optJSONObject("serverContent") ?: return

    if (serverContent.optBoolean("interrupted", false)) {
      flushAiPlaybackForBargeIn()
      aiTextAccum.clear()
      return
    }

    serverContent.optJSONObject("inputTranscription")?.optString("text")?.trim()?.takeIf { it.isNotBlank() }?.let { ut ->
      _userTranscript.value = ut
      liveVoiceSessionManager.onUserSpeakingDetected()
      sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.USER_SPEAKING)
      scheduleSilenceReturnToListening()
    }

    serverContent.optJSONObject("outputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let { mt ->
      if (aiTextAccum.isNotEmpty() && !aiTextAccum.endsWith(" ") && !mt.startsWith(" ")) {
        // Keep partial tokens smooth
      }
      aiTextAccum.append(mt)
      _assistantTranscript.value = aiTextAccum.toString().trim()
    }

    val modelTurn = serverContent.optJSONObject("modelTurn")
    val parts = modelTurn?.optJSONArray("parts")
    if (parts != null) {
      for (i in 0 until parts.length()) {
        val part = parts.optJSONObject(i) ?: continue
        part.optString("text").takeIf { it.isNotBlank() }?.let { txt ->
          aiTextAccum.append(txt)
          _assistantTranscript.value = aiTextAccum.toString().trim()
        }
        val inline = part.optJSONObject("inlineData")
        val mime = inline?.optString("mimeType").orEmpty()
        val dataB64 = inline?.optString("data").orEmpty()
        if (mime.startsWith("audio/") && dataB64.isNotBlank()) {
          val pcm = runCatching { Base64.decode(dataB64, Base64.DEFAULT) }.getOrNull()
          if (pcm != null && pcm.isNotEmpty()) {
            isAiSpeakingNow.set(true)
            liveVoiceSessionManager.onAiSpeakingStarted(0)
            sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.AI_RESPONDING)
            channel.trySend(pcm)
          }
        }
      }
    }

    if (serverContent.optBoolean("turnComplete", false)) {
      isAiSpeakingNow.set(false)
      aiTextAccum.clear()
      scheduleOutputIdleReturn()
    }
  }

  @SuppressLint("MissingPermission")
  private fun startMicPcmStreaming(webSocket: WebSocket) {
    micStreamJob?.cancel()
    micStreamJob =
      scope.launch {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
          PackageManager.PERMISSION_GRANTED
        ) {
          return@launch
        }
        val sampleRate = INPUT_SAMPLE_RATE_HZ
        val minBuf =
          AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          ).coerceAtLeast(FRAME_BYTES * 2)
        val recorder =
          runCatching {
            AudioRecord(
              MediaRecorder.AudioSource.VOICE_COMMUNICATION,
              sampleRate,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              minBuf,
            )
          }.getOrNull()
            ?: runCatching {
              AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf,
              )
            }.getOrNull()
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
          runCatching { recorder?.release() }
          return@launch
        }

        val aec =
          runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
              AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
            } else null
          }.getOrNull()
        val ns =
          runCatching {
            if (NoiseSuppressor.isAvailable()) {
              NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
            } else null
          }.getOrNull()

        val buffer = ByteArray(FRAME_BYTES)
        var consecutiveSpeechFrames = 0
        try {
          recorder.startRecording()
          while (isActive && !isShuttingDown.get()) {
            val read = recorder.read(buffer, 0, buffer.size)
            if (read <= 0) continue
            if (isUserPaused.get() || isUserMuted.get()) {
              audioSmokeAnalyzer.publishExternalRms(0f)
              continue
            }

            val rms = computePcm16NormalizedRms(buffer, read)
            audioSmokeAnalyzer.publishExternalRms(rms)

            if (rms > BARGE_IN_RMS_THRESHOLD) {
              consecutiveSpeechFrames++
              if (lastAllowInterruptions && isAiSpeakingNow.get() && consecutiveSpeechFrames >= 3) {
                flushAiPlaybackForBargeIn()
              }
              liveVoiceSessionManager.onUserSpeakingDetected(rms)
            } else {
              consecutiveSpeechFrames = 0
            }

            val chunkBytes = if (read == buffer.size) buffer else buffer.copyOf(read)
            val b64 = Base64.encodeToString(chunkBytes, Base64.NO_WRAP)
            webSocket.send(LiveConnectionManager.buildAudioChunkJson(b64))
          }
        } finally {
          audioSmokeAnalyzer.publishExternalRms(0f)
          runCatching { recorder.stop() }
          runCatching { aec?.release() }
          runCatching { ns?.release() }
          runCatching { recorder.release() }
        }
      }
  }

  private fun startPcmPlaybackLoop(channel: Channel<ByteArray>) {
    audioPlayJob?.cancel()
    audioPlayJob =
      scope.launch {
        val sampleRate = OUTPUT_SAMPLE_RATE_HZ
        val minBuf =
          AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          ).coerceAtLeast(4800)
        val track =
          runCatching {
            AudioTrack.Builder()
              .setAudioAttributes(
                AudioAttributes.Builder()
                  .setUsage(AudioAttributes.USAGE_ASSISTANT)
                  .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                  .build()
              )
              .setAudioFormat(
                AudioFormat.Builder()
                  .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                  .setSampleRate(sampleRate)
                  .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                  .build()
              )
              .setTransferMode(AudioTrack.MODE_STREAM)
              .setBufferSizeInBytes(minBuf * 2)
              .build()
          }.getOrNull() ?: return@launch

        audioTrack = track
        runCatching {
          val vol = lastPreferences.volume.coerceIn(0.1f, 1.0f)
          track.setVolume(vol)
          track.play()
        }

        try {
          for (chunk in channel) {
            if (!isActive || isShuttingDown.get() || isUserPaused.get()) break
            val rms = computePcm16NormalizedRms(chunk, chunk.size)
            audioOutputAnalyzer.onPlaybackAmplitudeSample(rms)
            liveVoiceSessionManager.onAiSpeakingAmplitude(rms)
            runCatching { track.write(chunk, 0, chunk.size) }
          }
        } finally {
          audioOutputAnalyzer.stopMonitoring()
          runCatching { track.pause() }
          runCatching { track.flush() }
          runCatching { track.release() }
          if (audioTrack === track) audioTrack = null
        }
      }
  }

  private fun flushAiPlaybackForBargeIn() {
    isAiSpeakingNow.set(false)
    val channel = playbackChannel
    while (channel?.tryReceive()?.isSuccess == true) {
      // Drain buffered AI output chunks
    }
    audioTrack?.let { tr ->
      runCatching {
        tr.pause()
        tr.flush()
        tr.play()
      }
    }
    audioOutputAnalyzer.stopMonitoring()
    liveVoiceSessionManager.onUserSpeakingDetected()
    sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.USER_SPEAKING)
  }

  private fun scheduleOutputIdleReturn() {
    outputDecayJob?.cancel()
    outputDecayJob =
      scope.launch {
        delay(850L)
        if (!isShuttingDown.get() && !isUserPaused.get() && !isAiSpeakingNow.get()) {
          liveVoiceSessionManager.onAiSpeakingFinished()
          sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.LISTENING)
        }
      }
  }

  private fun scheduleSilenceReturnToListening() {
    outputDecayJob?.cancel()
    outputDecayJob =
      scope.launch {
        delay(750L)
        if (!isShuttingDown.get() && !isUserPaused.get() && !isUserMuted.get() && !isAiSpeakingNow.get()) {
          liveVoiceSessionManager.onSilenceTick()
          sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.LISTENING)
        }
      }
  }

  fun pauseSession() {
    isUserPaused.set(true)
    pauseSessionInternal(reasonToast = null)
  }

  private fun pauseSessionInternal(reasonToast: String?) {
    reconnectJob?.cancel()
    outputDecayJob?.cancel()
    flushAiPlaybackForBargeIn()
    abandonLiveAudioFocus()
    audioOutputAnalyzer.stopMonitoring()
    liveVoiceSessionManager.onPaused()
    _status.value = LiveVoiceSessionStatus.Paused
    sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.PAUSED, reasonToast)
  }

  fun resumeSession(onFallbackRequired: ((String) -> Unit)? = null) {
    if (!hasMicPermission()) return
    isUserPaused.set(false)
    micManager.acquireExclusiveForExternal(OWNER_TAG)
    liveVoiceSessionManager.onResumed()
    if (activeWebSocket != null) {
      requestLiveAudioFocus()
      _status.value = LiveVoiceSessionStatus.Active
      liveVoiceSessionManager.onHandshakeSucceeded()
      sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.LISTENING)
    } else {
      startSession(lastPreferences, lastSystemInstruction, lastAllowInterruptions, onFallbackRequired)
    }
  }

  fun setMuted(muted: Boolean) {
    isUserMuted.set(muted)
    liveVoiceSessionManager.setMuted(muted)
    if (muted && !isUserPaused.get()) {
      sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.LISTENING)
    }
  }

  fun isSocketConnected(): Boolean =
    activeWebSocket != null &&
      !isShuttingDown.get() &&
      _status.value == LiveVoiceSessionStatus.Active

  fun sendVisualFrame(jpegBytes: ByteArray): Boolean {
    if (jpegBytes.isEmpty() || isShuttingDown.get() || isUserPaused.get()) return false
    val socket = activeWebSocket ?: return false
    val now = System.currentTimeMillis()
    if (now - lastVisualFrameSentAtMs < MIN_VISUAL_FRAME_INTERVAL_MS) return false
    lastVisualFrameSentAtMs = now
    scope.launch(Dispatchers.IO) {
      runCatching {
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        socket.send(LiveConnectionManager.buildVideoFrameChunkJson(b64))
      }
    }
    return true
  }

  fun sendFollowUpText(text: String) {
    val clean = text.trim()
    val socket = activeWebSocket ?: return
    if (clean.isBlank()) return
    liveVoiceSessionManager.onAiProcessing()
    scope.launch {
      runCatching {
        socket.send(LiveConnectionManager.buildClientContentTextJson(clean))
      }
    }
  }

  fun stopAndClose(keepScreenShare: Boolean = false) {
    isShuttingDown.set(true)
    isUserPaused.set(false)
    isUserMuted.set(false)
    isAiSpeakingNow.set(false)
    reconnectJob?.cancel()
    reconnectJob = null
    outputDecayJob?.cancel()
    outputDecayJob = null
    sessionJob?.cancel()
    sessionJob = null
    closeSocketAndAudioQuietly()
    micManager.releaseExternalOwnership(OWNER_TAG)
    audioOutputAnalyzer.stopMonitoring()
    abandonLiveAudioFocus()
    _status.value = LiveVoiceSessionStatus.Disconnected
    liveVoiceSessionManager.onEnded(keepScreenShare = keepScreenShare)
  }

  private fun closeSocketAndAudioQuietly() {
    micStreamJob?.cancel()
    micStreamJob = null
    playbackChannel?.close()
    playbackChannel = null
    audioPlayJob?.cancel()
    audioPlayJob = null
    activeWebSocket?.let { ws -> runCatching { ws.close(1000, "Session ended") } }
    activeWebSocket = null
    audioTrack?.let { tr ->
      runCatching { tr.pause() }
      runCatching { tr.flush() }
      runCatching { tr.release() }
    }
    audioTrack = null
  }

  private fun scheduleBoundedReconnect(onFallbackRequired: ((String) -> Unit)?) {
    if (reconnectAttempts >= 2 || isShuttingDown.get()) {
      val msg = "Live voice connection closed after retry attempts."
      _status.value = LiveVoiceSessionStatus.Failed(msg)
      liveVoiceSessionManager.onFailed(msg)
      sessionStateManager.onVoicePhaseChanged(VoiceSubsystemPhase.ERROR, msg)
      onFallbackRequired?.invoke(msg)
      return
    }
    reconnectAttempts += 1
    _status.value = LiveVoiceSessionStatus.Reconnecting(reconnectAttempts)
    liveVoiceSessionManager.onReconnecting(reconnectAttempts)
    reconnectJob?.cancel()
    reconnectJob =
      scope.launch {
        delay(850L * reconnectAttempts)
        if (!isShuttingDown.get() && !isUserPaused.get()) {
          startSession(lastPreferences, lastSystemInstruction, lastAllowInterruptions, onFallbackRequired)
        }
      }
  }

  private fun requestLiveAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANT)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setOnAudioFocusChangeListener(focusListener)
          .build()
      focusRequest = req
      runCatching { am.requestAudioFocus(req) }
    } else {
      @Suppress("DEPRECATION")
      runCatching {
        am.requestAudioFocus(focusListener, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
      }
    }
  }

  private fun abandonLiveAudioFocus() {
    val am = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      focusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
      focusRequest = null
    } else {
      @Suppress("DEPRECATION")
      runCatching { am.abandonAudioFocus(focusListener) }
    }
  }

  private fun isTransientNetworkError(t: Throwable): Boolean {
    val msg = t.message.orEmpty().lowercase()
    return msg.contains("timeout") || msg.contains("socket") || msg.contains("connection") || msg.contains("unavailable")
  }

  companion object {
    private const val TAG = "GeminiLiveVoiceEngine"
    private const val OWNER_TAG = "gemini_live_session"
    private const val INPUT_SAMPLE_RATE_HZ = 16_000
    private const val OUTPUT_SAMPLE_RATE_HZ = 24_000
    private const val FRAME_BYTES = 1280 // 40ms @ 16kHz mono 16-bit PCM
    private const val BARGE_IN_RMS_THRESHOLD = 0.16f
    private const val MIN_VISUAL_FRAME_INTERVAL_MS = 900L
    private const val DEFAULT_SYSTEM_INSTRUCTION =
      "You are Mousomi AI, a fast, helpful, conversational Android assistant."

    fun computePcm16NormalizedRms(bytes: ByteArray, length: Int): Float {
      val sampleCount = (length / 2).coerceAtMost(bytes.size / 2)
      if (sampleCount <= 0) return 0f
      var sumSq = 0.0
      for (i in 0 until sampleCount) {
        val lo = bytes[i * 2].toInt() and 0xFF
        val hi = bytes[i * 2 + 1].toInt()
        val sample = ((hi shl 8) or lo).toShort().toFloat() / 32768f
        sumSq += sample * sample
      }
      val rms = sqrt(sumSq / sampleCount).toFloat()
      return (rms * 3.2f).coerceIn(0f, 1f)
    }
  }
}
