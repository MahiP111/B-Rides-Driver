package com.example.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.R

/**
 * Plays B RIDES' dedicated custom ride dispatch alert tone (separate from the
 * device phone ringtone) with vibration while an incoming ride request is active
 * (up to 30 seconds), stopping immediately on accept, decline, timeout, or mute.
 */
class RideAlertPlayer(private val appContext: Context) {

  private var mediaPlayer: MediaPlayer? = null
  private var fallbackTone: ToneGenerator? = null
  private var isPlaying = false
  private var isMuted = false

  fun startAlert() {
    if (isPlaying || isMuted) return
    isPlaying = true
    try {
      val afd = appContext.resources.openRawResourceFd(R.raw.ride_alert_tone)
      val player = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        isLooping = true
        setVolume(1.0f, 1.0f)
        prepare()
        start()
      }
      afd.close()
      mediaPlayer = player
    } catch (e: Exception) {
      Log.w(TAG, "Custom ride alert tone fallback triggered: ${e.message}")
      playFallbackBeep()
    }

    startVibration()
  }

  fun setMuted(muted: Boolean) {
    isMuted = muted
    if (muted) {
      stopAlert()
    } else {
      startAlert()
    }
  }

  fun stopAlert() {
    isPlaying = false
    try {
      mediaPlayer?.let { player ->
        if (player.isPlaying) {
          player.stop()
        }
        player.release()
      }
    } catch (_: Exception) {
    }
    mediaPlayer = null

    try {
      fallbackTone?.stopTone()
      fallbackTone?.release()
    } catch (_: Exception) {
    }
    fallbackTone = null

    stopVibration()
  }

  private fun playFallbackBeep() {
    try {
      val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 95)
      tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 1200)
      fallbackTone = tone
    } catch (e: Exception) {
      Log.w(TAG, "Fallback tone failed: ${e.message}")
    }
  }

  private fun startVibration() {
    try {
      val pattern = longArrayOf(0L, 450L, 350L, 450L, 650L)
      val vibrator = resolveVibrator() ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(pattern, 0)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Vibration unavailable: ${e.message}")
    }
  }

  private fun stopVibration() {
    try {
      resolveVibrator()?.cancel()
    } catch (_: Exception) {
    }
  }

  private fun resolveVibrator(): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
  }

  companion object {
    private const val TAG = "RideAlertPlayer"
  }
}
