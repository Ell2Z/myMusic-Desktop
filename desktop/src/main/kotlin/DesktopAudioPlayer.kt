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
    private val generation = AtomicLong(0L)

    private fun ensureToolkit() {
        if (started.compareAndSet(false, true)) {
            try { Platform.startup {} } catch (_: IllegalStateException) { }
        }
    }

    fun play(url: String, onError: ((String) -> Unit)? = null, onEnded: (() -> Unit)? = null) {
        ensureToolkit()
        val playGeneration = generation.incrementAndGet()
        val errorReported = AtomicBoolean(false)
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
                next.setOnEndOfMedia {
                    if (generation.get() == playGeneration) {
                        playing.set(false)
                        position.set(duration.get())
                        onEnded?.invoke()
                    }
                }
                next.setOnError {
                    reportPlaybackError(playGeneration, errorReported, next.error?.message ?: "媒体播放失败", onError)
                }
                media.setOnError {
                    reportPlaybackError(playGeneration, errorReported, media.error?.message ?: "媒体地址无法读取", onError)
                }
            } catch (e: Exception) {
                reportPlaybackError(playGeneration, errorReported, e.message ?: e.javaClass.simpleName, onError)
            }
        }
    }

    private fun reportPlaybackError(playGeneration: Long, reported: AtomicBoolean, message: String, onError: ((String) -> Unit)?) {
        if (generation.get() != playGeneration || !reported.compareAndSet(false, true)) return
        error.set(message)
        playing.set(false)
        onError?.invoke(message)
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

    fun stop() {
        generation.incrementAndGet()
        if (started.get()) Platform.runLater {
            player.getAndSet(null)?.let { it.stop(); it.dispose() }
            playing.set(false)
            position.set(0L)
            duration.set(0L)
            error.set(null)
        }
    }

    fun close() {
        if (started.get()) Platform.runLater {
            generation.incrementAndGet()
            player.getAndSet(null)?.dispose()
            playing.set(false)
        }
    }

    data class Snapshot(val playing: Boolean, val positionMs: Long, val durationMs: Long, val error: String?)
}
