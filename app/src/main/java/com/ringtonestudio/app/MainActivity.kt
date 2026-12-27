package com.ringtonestudio.app

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var toneList: LinearLayout
    private lateinit var searchBox: EditText
    private var audioTrack: AudioTrack? = null
    private var selectedTone: Tone? = null
    private var sequentialIndex = 0
    private var pendingSetUri: Uri? = null

    data class Tone(val id: Int, val title: String, val category: String, val firstHz: Int, val secondHz: Int)

    private val tones: List<Tone> = (1..120).map { n ->
        val categories = listOf("Classic", "Melody", "Soft", "Digital", "Nature", "Rhythm")
        Tone(n, "Studio Ringtone %03d".format(n), categories[(n - 1) % categories.size],
            330 + ((n * 37) % 700), 440 + ((n * 53) % 850))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderHome()
    }

    private fun renderHome() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 22, 20, 16)
            setBackgroundColor(0xFF10131B.toInt())
        }
        page.addView(TextView(this).apply {
            text = "Ringtone Studio"
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
        })
        page.addView(TextView(this).apply {
            text = "120 original ringtone patterns • Preview • Save • Set as ringtone"
            textSize = 13f
            setTextColor(0xFFB8C0D4.toInt())
            setPadding(0, 6, 0, 12)
        })

        val premium = Button(this).apply {
            text = "Premium • ₹15/month"
            setOnClickListener {
                status.text = "Premium plan: ₹15/month. Google Play subscription checkout and premium activation still need Play Console product setup."
            }
        }
        page.addView(premium)

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modes.addView(Button(this).apply {
            text = "Random"
            setOnClickListener { chooseAndSet(tones[Random.nextInt(tones.size)]) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modes.addView(Button(this).apply {
            text = "Next"
            setOnClickListener {
                val tone = tones[sequentialIndex % tones.size]
                sequentialIndex++
                chooseAndSet(tone)
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modes.addView(Button(this).apply {
            text = "Contact"
            setOnClickListener {
                status.text = "Per-contact ringtone assignment is not enabled yet. It needs contact permission and a separate contact-selection flow."
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(modes)

        searchBox = EditText(this).apply {
            hint = "Search ringtone or category"
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA4B8.toInt())
            setOnEditorActionListener { _, _, _ -> filterTones(); false }
        }
        page.addView(searchBox)
        page.addView(Button(this).apply {
            text = "Search"
            setOnClickListener { filterTones() }
        })

        status = TextView(this).apply {
            text = "Choose a tone to preview, save, or set as your phone ringtone."
            textSize = 13f
            setTextColor(0xFFFFD88A.toInt())
            setPadding(0, 10, 0, 10)
        }
        page.addView(status)

        val scroll = ScrollView(this)
        toneList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(toneList)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
        showTones(tones)
    }

    private fun filterTones() {
        val query = searchBox.text.toString().trim().lowercase()
        showTones(if (query.isEmpty()) tones else tones.filter {
            it.title.lowercase().contains(query) || it.category.lowercase().contains(query)
        })
    }

    private fun showTones(items: List<Tone>) {
        toneList.removeAllViews()
        items.forEach { tone ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(10, 8, 10, 8)
                setBackgroundColor(0xFF1B2130.toInt())
            }
            card.addView(TextView(this).apply {
                text = "${tone.title}  •  ${tone.category}"
                textSize = 15f
                setTextColor(0xFFFFFFFF.toInt())
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(this).apply {
                text = "▶ Play"
                setOnClickListener { preview(tone) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(Button(this).apply {
                text = "Save"
                setOnClickListener { saveTone(tone, false) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            actions.addView(Button(this).apply {
                text = "Set"
                setOnClickListener { chooseAndSet(tone) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(actions)
            toneList.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 })
        }
        if (items.isEmpty()) status.text = "No matching ringtones found."
    }

    private fun makePcm(tone: Tone, seconds: Int = 3): ShortArray {
        val rate = 44100
        val samples = ShortArray(rate * seconds)
        for (i in samples.indices) {
            val t = i.toDouble() / rate
            val beat = (t % 1.0) < 0.62
            val frequency = if ((t.toInt() % 2) == 0) tone.firstHz else tone.secondHz
            val fade = if (beat) 0.24 else 0.0
            samples[i] = (sin(2.0 * PI * frequency * t) * Short.MAX_VALUE * fade).toInt().toShort()
        }
        return samples
    }

    private fun preview(tone: Tone) {
        selectedTone = tone
        Thread {
            try {
                audioTrack?.let { old ->
                    try { old.stop() } catch (_: Exception) {}
                    old.release()
                }
                val samples = makePcm(tone, 3)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(44100)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC).build()
                audioTrack = track
                track.write(samples, 0, samples.size)
                track.play()
            } catch (_: Exception) {
                runOnUiThread { status.text = "Preview failed on this device." }
            }
        }.start()
        status.text = "Previewing ${tone.title}."
    }

    private fun saveTone(tone: Tone, setAsDefault: Boolean) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${tone.title}.wav")
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Ringtones/Ringtone Studio")
                    put(MediaStore.Audio.Media.IS_RINGTONE, 1)
                    put(MediaStore.Audio.Media.IS_NOTIFICATION, 0)
                    put(MediaStore.Audio.Media.IS_ALARM, 0)
                }
            }
            val uri = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create ringtone file")
            contentResolver.openOutputStream(uri)?.use { out ->
                val samples = makePcm(tone, 8)
                val dataSize = samples.size * 2
                out.write("RIFF".toByteArray())
                writeInt(out, 36 + dataSize)
                out.write("WAVEfmt ".toByteArray())
                writeInt(out, 16)
                writeShort(out, 1)
                writeShort(out, 1)
                writeInt(out, 44100)
                writeInt(out, 88200)
                writeShort(out, 2)
                writeShort(out, 16)
                out.write("data".toByteArray())
                writeInt(out, dataSize)
                samples.forEach { s ->
                    out.write(s.toInt() and 0xFF)
                    out.write((s.toInt() shr 8) and 0xFF)
                }
            } ?: throw IllegalStateException("Could not write ringtone file")
            if (setAsDefault) setDefaultRingtone(uri) else status.text = "${tone.title} saved in Ringtones/Ringtone Studio."
        } catch (e: Exception) {
            status.text = "Save failed: ${e.message ?: "unknown error"}"
        }
    }

    private fun writeInt(out: java.io.OutputStream, value: Int) {
        out.write(value and 0xFF); out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF); out.write((value shr 24) and 0xFF)
    }

    private fun writeShort(out: java.io.OutputStream, value: Int) {
        out.write(value and 0xFF); out.write((value shr 8) and 0xFF)
    }

    private fun chooseAndSet(tone: Tone) {
        status.text = "Preparing ${tone.title}…"
        saveTone(tone, true)
    }

    private fun setDefaultRingtone(uri: Uri) {
        if (!Settings.System.canWrite(this)) {
            pendingSetUri = uri
            status.text = "Allow Ringtone Studio to change system settings. Return here after granting permission."
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:$packageName"))
            startActivity(intent)
            return
        }
        try {
            RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, uri)
            status.text = "Phone ringtone successfully set."
        } catch (e: Exception) {
            status.text = "Could not set ringtone: ${e.message ?: "system restriction"}"
        }
    }

    override fun onResume() {
        super.onResume()
        pendingSetUri?.let { uri ->
            if (Settings.System.canWrite(this)) {
                pendingSetUri = null
                try {
                    RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, uri)
                    status.text = "Phone ringtone successfully set."
                } catch (_: Exception) {
                    status.text = "The phone did not allow this ringtone change."
                }
            }
        }
    }

    override fun onDestroy() {
        audioTrack?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        audioTrack = null
        super.onDestroy()
    }
}
