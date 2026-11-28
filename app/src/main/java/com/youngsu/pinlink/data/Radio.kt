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
 * 인터넷 무전의 소리 — 녹음과 재생 (v1.1.0).
 *
 * 녹음: AAC(MPEG_4) · 22kHz · 24kbps · 모노 → 8초에 약 24KB.
 *  · 라이더가 헬멧·이어폰으로 쓰는 것을 전제로 잡음이 많은 곳에서도 말이 들리도록 22kHz 를 쓴다.
 *  · 길이는 [RadioCodec.MAX_CLIP_MS] 에서 자른다(보내는 쪽이 버튼을 오래 눌러도 서버가 커지지 않게).
 *
 * 재생: 통화 모드(MODE_IN_COMMUNICATION)로 바꿔 **블루투스 이어폰·헬멧(SCO)** 으로도 들리게 하고,
 * 블루투스가 없으면 스피커로 낸다. 재생이 끝나면 원래 소리 모드로 되돌린다.
 */
object Radio {

    /** 녹음 결과 */
    data class Recorded(val durationMs: Long, val base64: String)

    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null
    private var recordStartedAt = 0L

    private var player: MediaPlayer? = null
    private var playFile: File? = null
    private var focus: AudioFocusRequest? = null
    private var audio: AudioManager? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private var scoStarted = false

    // ------------------------------------------------------------------ 녹음

    /** 녹음을 시작한다 — 실패하면 false (권한·다른 앱의 마이크 점유) */
    fun startRecording(context: Context): Boolean {
        if (recorder != null) return true
        // 무전을 들으면서 말하면 하울링이 생긴다 — 녹음 전에 재생을 멈춘다
        stopPlayback()
        val file = File(context.cacheDir, "pinlink_radio_rec.m4a")
        runCatching { if (file.exists()) file.delete() }
        val made = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { MediaRecorder(context) }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching { MediaRecorder() }.getOrNull()
        } ?: return false
        return runCatching {
            made.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            made.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            made.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            made.setAudioSamplingRate(22_050)
            made.setAudioEncodingBitRate(24_000)
            made.setAudioChannels(1)
            made.setOutputFile(file.absolutePath)
            made.prepare()
            made.start()
            recorder = made
            recordFile = file
            recordStartedAt = System.currentTimeMillis()
            true
        }.getOrElse {
            runCatching { made.release() }
            recorder = null
            recordFile = null
            false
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
        prepareAudioRoute(context)
        val made = MediaPlayer()
        return runCatching {
            made.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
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

    /**
     * 소리 길을 통화 쪽으로 돌린다 — 블루투스 이어폰·헬멧이 연결돼 있으면 그쪽(SCO),
     * 없으면 스피커. 재생이 끝나면 [restoreAudioRoute] 가 원래대로 돌린다.
     */
    private fun prepareAudioRoute(context: Context) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio = manager
        previousMode = manager.mode
        runCatching { manager.mode = AudioManager.MODE_IN_COMMUNICATION }
        val bt = runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        }.getOrDefault(false)
        if (bt) {
            @Suppress("DEPRECATION")
            runCatching { manager.startBluetoothSco() }
            @Suppress("DEPRECATION")
            runCatching { manager.isBluetoothScoOn = true }
            scoStarted = true
        }
        runCatching { manager.isSpeakerphoneOn = !bt }
        // 다른 앱의 음악이 섞이지 않게 잠깐 소리 독점을 요청한다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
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
        runCatching { manager.isSpeakerphoneOn = false }
        runCatching { manager.mode = previousMode }
        focus?.let { runCatching { manager.abandonAudioFocusRequest(it) } }
        focus = null
    }
}
