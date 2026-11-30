package com.youngsu.pinlink.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import com.youngsu.pinlink.PinLinkApp
import com.youngsu.pinlink.core.RadioClip
import com.youngsu.pinlink.core.RadioCodec
import java.io.File

/**
 * 인터넷 무전의 소리 — 녹음과 재생 (v1.1.0, v1.1.1 수정).
 *
 * 녹음: AAC(MPEG_4) · 22kHz · 24kbps · 모노 → 8초에 약 24KB.
 *  · 라이더가 헬멧·이어폰으로 쓰는 것을 전제로 잡음이 많은 곳에서도 말이 들리도록 22kHz 를 쓴다.
 *  · 길이는 [RadioCodec.MAX_CLIP_MS] 에서 자른다(보내는 쪽이 버튼을 오래 눌러도 서버가 커지지 않게).
 *
 * **v1.1.1 — 녹음 입력**: v1.1.0 은 `VOICE_COMMUNICATION`(통화용) 하나만 썼다. 이 입력은
 * 대리 앱·내비·통화가 오디오를 잡고 있으면 **녹음이 실패하거나 무음**이 되는 기기가 있어
 * 실기기에서 "마이크가 안 된다"는 제보가 왔다. 이제 일반 `MIC` 로 먼저 시도하고,
 * 그것도 안 되면 `DEFAULT` 로 한 번 더 시도한다([recordingSources]).
 *
 * 재생: 블루투스 통화 기기(SCO·헬멧)가 있을 때만 통화 쪽 소리 길로 보내고,
 * 없으면 **스피커(미디어)** 로 크게 낸다(v1.1.0 은 늘 통화 모드라 수화부에서 작게 들렸다).
 */
object Radio {

    /** 녹음 결과 */
    data class Recorded(val durationMs: Long, val base64: String)

    /**
     * 녹음 입력 순서 (v1.1.1) — 앞에서부터 시도하고, 실패하면 다음 것으로 넘어간다.
     * `MIC` 가 기본, `DEFAULT` 가 폴백이다. 통화 전용(`VOICE_COMMUNICATION`)은 쓰지 않는다.
     */
    internal val recordingSources = intArrayOf(
        MediaRecorder.AudioSource.MIC,
        MediaRecorder.AudioSource.DEFAULT
    )

    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null
    private var recordStartedAt = 0L
    private var recordSource = 0

    private var player: MediaPlayer? = null
    private var playFile: File? = null
    private var focus: AudioFocusRequest? = null
    private var audio: AudioManager? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private var scoStarted = false
    private var playingRoute = RadioCodec.Route.SPEAKER_MEDIA

    // ------------------------------------------------------------------ 녹음

    /** 녹음을 시작한다 — 실패하면 false (권한·다른 앱의 마이크 점유) */
    fun startRecording(context: Context): Boolean {
        if (recorder != null) return true
        // 무전을 들으면서 말하면 하울링이 생긴다 — 녹음 전에 재생을 멈춘다
        stopPlayback()
        val file = File(context.cacheDir, "pinlink_radio_rec.m4a")
        runCatching { if (file.exists()) file.delete() }
        for (source in recordingSources) {
            val made = startWith(context, file, source) ?: continue
            recorder = made
            recordFile = file
            recordSource = source
            recordStartedAt = System.currentTimeMillis()
            return true
        }
        recorder = null
        recordFile = null
        return false
    }

    /**
     * 입력 하나로 녹음을 시작해 본다 — 실패하면 만든 recorder 를 정리하고 null.
     * (입력원은 prepare 전에만 바꿀 수 있어서 입력마다 새로 만든다)
     */
    private fun startWith(context: Context, file: File, source: Int): MediaRecorder? {
        val made = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { MediaRecorder(context) }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching { MediaRecorder() }.getOrNull()
        } ?: return null
        return try {
            made.setAudioSource(source)
            made.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            made.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            made.setAudioSamplingRate(22_050)
            made.setAudioEncodingBitRate(24_000)
            made.setAudioChannels(1)
            made.setOutputFile(file.absolutePath)
            made.prepare()
            made.start()
            made
        } catch (error: Throwable) {
            runCatching { made.reset() }
            runCatching { made.release() }
            null
        }
    }

    /** 녹음을 마치고 결과를 돌려준다 — 너무 짧으면 null */
    fun stopRecording(): Recorded? {
        val made = recorder ?: return null
        recorder = null
        val duration = (System.currentTimeMillis() - recordStartedAt).coerceAtMost(RadioCodec.MAX_CLIP_MS)
        val file = recordFile
        recordFile = null
        val stopped = runCatching { made.stop() }.isSuccess
        runCatching { made.release() }
        if (!stopped || file == null || !file.exists()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        runCatching { file.delete() }
        if (bytes.isEmpty()) return null
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return Recorded(durationMs = duration, base64 = base64)
    }

    /** 녹음을 버린다 (손가락을 밀어 취소) */
    fun cancelRecording() {
        val made = recorder ?: return
        recorder = null
        runCatching { made.stop() }
        runCatching { made.release() }
        recordFile?.let { runCatching { it.delete() } }
        recordFile = null
    }

    fun isRecording(): Boolean = recorder != null

    /** 화면 검사용 — 지금 녹음에 쓰고 있는 입력원 (MediaRecorder.AudioSource 값) */
    internal fun recordingSource(): Int = recordSource

    // ------------------------------------------------------------------ 재생

    /**
     * 받은 무전을 재생한다. [onState] 는 재생 시작(true)/끝(false)을 알린다.
     * 재생 중에는 마이크로 말하지 않도록 화면이 버튼을 잠근다.
     */
    fun play(clip: RadioClip, onState: (Boolean) -> Unit) {
        if (!clip.valid) {
            onState(false)
            return
        }
        stopPlayback()
        val context = PinLinkApp.appContext() ?: run {
            onState(false)
            return
        }
        val file = File(context.cacheDir, "pinlink_radio_play.m4a")
        val bytes = runCatching { Base64.decode(clip.audioBase64, Base64.NO_WRAP) }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            onState(false)
            return
        }
        if (!runCatching { file.writeBytes(bytes) }.isSuccess) {
            onState(false)
            return
        }
        val route = RadioCodec.route(hasBluetoothVoice(context))
        playingRoute = route
        prepareAudioRoute(context, route)
        val made = MediaPlayer()
        return runCatching {
            made.setAudioAttributes(attributes(route))
            made.setDataSource(file.absolutePath)
            made.setOnCompletionListener {
                stopPlayback()
                onState(false)
            }
            made.setOnErrorListener { _, _, _ ->
                stopPlayback()
                onState(false)
                true
            }
            made.prepare()
            made.start()
            player = made
            playFile = file
            onState(true)
        }.getOrElse {
            runCatching { made.release() }
            restoreAudioRoute()
            onState(false)
        }
    }

    fun stopPlayback() {
        val made = player
        player = null
        if (made != null) {
            runCatching { if (made.isPlaying) made.stop() }
            runCatching { made.release() }
        }
        playFile?.let { runCatching { it.delete() } }
        playFile = null
        restoreAudioRoute()
    }

    /** 재생에 쓰는 소리 속성 — 스피커면 미디어(음악과 같은 길), 블루투스 통화면 통화 쪽 */
    private fun attributes(route: RadioCodec.Route): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(
                if (route == RadioCodec.Route.BLUETOOTH_VOICE) AudioAttributes.USAGE_VOICE_COMMUNICATION
                else AudioAttributes.USAGE_MEDIA
            )
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    /** 블루투스 **통화**(SCO) 기기가 붙어 있는가 — 헬멧·이어폰 */
    private fun hasBluetoothVoice(context: Context): Boolean {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
        }.getOrDefault(false)
    }

    /**
     * 소리 길을 준비한다 (v1.1.1).
     *
     *  · [RadioCodec.Route.BLUETOOTH_VOICE]: 통화 모드로 바꾸고 SCO 를 연다 — 헬멧으로 들린다.
     *  · [RadioCodec.Route.SPEAKER_MEDIA]: 소리 모드는 그대로 두고(음악과 같은 길) 스피커로 낸다.
     *    v1.1.0 처럼 통화 모드로 바꾸면 블루투스가 없는 폰에서는 **수화부**로 나가 거의 안 들렸다.
     */
    private fun prepareAudioRoute(context: Context, route: RadioCodec.Route) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio = manager
        previousMode = manager.mode
        if (route == RadioCodec.Route.BLUETOOTH_VOICE) {
            runCatching { manager.mode = AudioManager.MODE_IN_COMMUNICATION }
            @Suppress("DEPRECATION")
            runCatching { manager.startBluetoothSco() }
            @Suppress("DEPRECATION")
            runCatching { manager.isBluetoothScoOn = true }
            scoStarted = true
            runCatching { manager.isSpeakerphoneOn = false }
        } else {
            runCatching { manager.isSpeakerphoneOn = false }
        }
        // 다른 앱의 음악이 섞이지 않게 잠깐 소리 독점을 요청한다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes(route))
                .build()
            focus = request
            runCatching { manager.requestAudioFocus(request) }
        }
    }

    private fun restoreAudioRoute() {
        val manager = audio ?: return
        audio = null
        if (scoStarted) {
            @Suppress("DEPRECATION")
            runCatching { manager.stopBluetoothSco() }
            @Suppress("DEPRECATION")
            runCatching { manager.isBluetoothScoOn = false }
            scoStarted = false
        }
        if (playingRoute == RadioCodec.Route.BLUETOOTH_VOICE) {
            runCatching { manager.isSpeakerphoneOn = false }
            runCatching { manager.mode = previousMode }
        }
        playingRoute = RadioCodec.Route.SPEAKER_MEDIA
        focus?.let { runCatching { manager.abandonAudioFocusRequest(it) } }
        focus = null
    }
}
