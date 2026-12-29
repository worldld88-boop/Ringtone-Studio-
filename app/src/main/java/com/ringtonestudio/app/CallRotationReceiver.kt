package com.ringtonestudio.app

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.os.Build
import java.io.OutputStream
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Rotates the default ringtone only after an observed call has ended.
 * Android does not expose a supported API for replacing the ringtone
 * already playing during an incoming call.
 *
 * This receiver never reads caller IDs, phone numbers, or call logs.
 */
class CallRotationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val prefs = context.getSharedPreferences("ringtone_studio", Context.MODE_PRIVATE)
        val mode = prefs.getString("call_rotation_mode", null) ?: return
        if (mode != "RANDOM" && mode != "SEQUENTIAL") return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING,
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                prefs.edit().putBoolean("call_rotation_call_seen", true).apply()
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                if (!prefs.getBoolean("call_rotation_call_seen", false)) return
                prefs.edit().putBoolean("call_rotation_call_seen", false).apply()
                rotateForNextCall(context, prefs, mode)
            }
        }
    }

    private fun rotateForNextCall(context: Context, prefs: android.content.SharedPreferences, mode: String) {
        if (!Settings.System.canWrite(context)) return
        val importedUris = prefs.getString("rotation_playlist", "").orEmpty()
            .split("\\n")
            .filter { it.isNotBlank() }
            .mapNotNull { raw -> try { Uri.parse(raw) } catch (_: Exception) { null } }
        val previous = prefs.getInt("call_rotation_index", 0).coerceAtLeast(0)
        val importedUri = if (importedUris.isNotEmpty()) {
            val selectedIndex = if (mode == "RANDOM") {
                Random.nextInt(importedUris.size)
            } else {
                (previous + 1) % importedUris.size
            }
            prefs.edit().putInt("call_rotation_index", selectedIndex).apply()
            importedUris[selectedIndex]
        } else null
        val generatedIndex = if (mode == "RANDOM") Random.nextInt(0, 120) else (previous + 1) % 120
        val uri = importedUri ?: saveGeneratedTone(context, generatedIndex) ?: return
        try {
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
            if (importedUris.isEmpty()) prefs.edit().putInt("call_rotation_index", generatedIndex).apply()
        } catch (_: SecurityException) {
            // The user may have revoked Modify system settings access.
        } catch (_: Exception) {
            // Keep the existing default ringtone if this device rejects the change.
        }
    }

    private fun saveGeneratedTone(context: Context, index: Int): Uri? {
        val resolver = context.contentResolver
        val toneNumber = index + 1
        val displayName = String.format(Locale.US, "Studio Auto Ringtone %03d.wav", toneNumber)
        val projection = arrayOf(MediaStore.Audio.Media._ID)
        val existing = resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection,
            MediaStore.MediaColumns.DISPLAY_NAME + "=?", arrayOf(displayName), null
        )?.use { cursor ->
            if (cursor.moveToFirst()) ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
            ) else null
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Ringtones/Ringtone Studio")
            }
            put(MediaStore.Audio.Media.IS_RINGTONE, 1)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, 0)
            put(MediaStore.Audio.Media.IS_ALARM, 0)
        }
        val uri = existing ?: resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri, "wt")?.use { writeToneWav(it, toneNumber) } ?: return null
            uri
        } catch (_: Exception) {
            if (existing == null) try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            null
        }
    }

    private fun writeToneWav(output: OutputStream, toneNumber: Int) {
        val sampleRate = 44100
        val sampleCount = sampleRate * 8
        val dataBytes = sampleCount * 2
        output.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeIntLe(output, 36 + dataBytes)
        output.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        writeIntLe(output, 16)
        writeShortLe(output, 1)
        writeShortLe(output, 1)
        writeIntLe(output, sampleRate)
        writeIntLe(output, sampleRate * 2)
        writeShortLe(output, 2)
        writeShortLe(output, 16)
        output.write("data".toByteArray(Charsets.US_ASCII))
        writeIntLe(output, dataBytes)
        val firstHz = 330 + ((toneNumber * 37) % 700)
        val secondHz = 440 + ((toneNumber * 53) % 850)
        for (frame in 0 until sampleCount) {
            val time = frame.toDouble() / sampleRate
            val frequency = if ((time.toInt() % 2) == 0) firstHz else secondHz
            val envelope = if ((time % 1.0) < 0.62) 0.24 else 0.0
            val sample = (sin(2.0 * PI * frequency * time) * Short.MAX_VALUE * envelope).toInt().coerceIn(-32768, 32767)
            output.write(sample and 0xFF)
            output.write((sample shr 8) and 0xFF)
        }
    }

    private fun writeIntLe(output: OutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
        output.write((value shr 16) and 0xFF)
        output.write((value shr 24) and 0xFF)
    }

    private fun writeShortLe(output: OutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
    }
}
