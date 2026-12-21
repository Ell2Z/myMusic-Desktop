import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicLong

class DesktopAudioPlayer {
    private val started = AtomicBoolean(false)
    private val player = AtomicReference<MediaPlayer?>(null)
    private val playing = AtomicBoolean(false)
    private val error = AtomicReference<String?>(null)
    private val position = AtomicLong(0L)
    private val duration = AtomicLong(0L)

    private fun ensureToolkit() {
        if (started.compareAndSet(false, true)) {
            try { Platform.startup {} } catch (_: IllegalStateException) { }
        }
    }

    fun play(url: String) {
        ensureToolkit()
        Platform.runLater {
            try {
                player.getAndSet(null)?.dispose()
                error.set(null); playing.set(false); position.set(0L); duration.set(0L)
                val media = Media(url)
                val next = MediaPlayer(media)
                player.set(next)
                next.setOnReady {
                    duration.set(next.totalDuration.toMillis().toLong().coerceAtLeast(0L))
                    next.play()
                }
                next.setOnPlaying { playing.set(true) }
                next.setOnPaused { playing.set(false) }
                next.setOnEndOfMedia { playing.set(false); position.set(duration.get()) }
                next.setOnError { error.set(next.error?.message ?: "媒体播放失败"); playing.set(false) }
                media.setOnError { error.set(media.error?.message ?: "媒体地址无法读取"); playing.set(false) }
            } catch (e: Exception) {
                error.set(e.message ?: e.javaClass.simpleName)
                playing.set(false)
            }
        }
    }

    fun toggle() {
        Platform.runLater {
            val p = player.get() ?: return@runLater
            if (playing.get()) p.pause() else p.play()
        }
    }

    fun seekTo(ms: Long) {
        Platform.runLater { player.get()?.seek(Duration.millis(ms.toDouble().coerceAtLeast(0.0))) }
    }

    fun snapshot(): Snapshot {
        val p = player.get()
        if (p != null && playing.get()) Platform.runLater {
            position.set(p.currentTime.toMillis().toLong().coerceAtLeast(0L))
        }
        return Snapshot(playing.get(), position.get(), duration.get(), error.get())
    }

    fun close() {
        if (started.get()) Platform.runLater {
            player.getAndSet(null)?.dispose()
            playing.set(false)
        }
    }

    data class Snapshot(val playing: Boolean, val positionMs: Long, val durationMs: Long, val error: String?)
}
