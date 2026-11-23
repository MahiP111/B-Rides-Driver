package com.example.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Plays a looping alert sound & vibration while an incoming ride request is active
 * (up to 30 seconds), stopping immediately on accept, decline, timeout, or mute.
 */
class RideAlertPlayer(private val appContext: Context) {

  private var ringtone: Ringtone? = null
  private var fallbackTone: ToneGenerator? = null
  private var isPlaying = false
  private var isMuted = false

  fun startAlert() {
    if (isPlaying || isMuted) return
    isPlaying = true
    try {
      val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

      val rt = RingtoneManager.getRingtone(appContext, soundUri)
      if (rt != null) {
        rt.audioAttributes = AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          rt.isLooping = true
        }
        rt.play()
        ringtone = rt
      } else {
        playFallbackBeep()
      }
    } catch (e: Exception) {
      Log.w(TAG, "Ringtone playback fallback triggered: ${e.message}")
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
      ringtone?.stop()
    } catch (_: Exception) {
    }
    ringtone = null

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
      val tone = ToneGenerator(AudioManager.STREAM_RING, 90)
      tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1200)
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
