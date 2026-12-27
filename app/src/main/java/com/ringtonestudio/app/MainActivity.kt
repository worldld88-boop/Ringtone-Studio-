package com.ringtonestudio.app

import android.app.Activity
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.sin

class MainActivity : Activity() {
    private lateinit var status: TextView
    private var mode = "Random"
    private var audioTrack: AudioTrack? = null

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
            setPadding(22, 24, 22, 18)
            setBackgroundColor(0xFF10131B.toInt())
        }
        page.addView(TextView(this).apply {
            text = "Ringtone Studio"
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
        })
        page.addView(TextView(this).apply {
            text = "120 built-in tone patterns • Preview before choosing"
            textSize = 14f
            setTextColor(0xFFB8C0D4.toInt())
            setPadding(0, 6, 0, 16)
        })

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Random", "Sequential", "Contact").forEach { item ->
            modes.addView(Button(this).apply {
                text = item
                setOnClickListener {
                    mode = item
                    status.text = when (mode) {
                        "Random" -> "Random mode selected. Choose a tone to preview."
                        "Sequential" -> "Sequential mode selected. Automatic rotation will be added next."
                        else -> "Contact mode selected. Contact assignment and permissions are coming next."
                    }
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        page.addView(modes)
        page.addView(Button(this).apply {
            text = "Premium • ₹15/month"
            setOnClickListener {
                status.text = "Premium plan: ₹15/month for Random, Sequential and Contact modes. Payment activation is not connected yet."
            }
        })

        status = TextView(this).apply {
            text = "Select any ringtone below to listen."
            textSize = 13f
            setTextColor(0xFFFFD88A.toInt())
            setPadding(0, 12, 0, 12)
        }
        page.addView(status)

        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tones.forEach { tone ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 5, 8, 5)
            }
            row.addView(TextView(this).apply {
                text = "${tone.title}\n${tone.category}"
                textSize = 15f
                setTextColor(0xFFFFFFFF.toInt())
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Button(this).apply {
                text = "▶ Play"
                setOnClickListener { preview(tone) }
            })
            list.addView(row)
        }
        scroll.addView(list)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(page)
    }

    private fun preview(tone: Tone) {
        Thread {
            try {
                audioTrack?.let {
                    if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.stop()
                    it.release()
                }
                val sampleRate = 44100
                val count = sampleRate * 1400 / 1000
                val samples = ShortArray(count)
                for (i in 0 until count) {
                    val t = i.toDouble() / sampleRate
                    val active = t < 0.48 || (t >= 0.68 && t < 1.12)
                    val note = if (t < 0.48) tone.firstHz else tone.secondHz
                    val envelope = if (active) 0.22 else 0.0
                    samples[i] = (sin(2.0 * PI * note * t) * Short.MAX_VALUE * envelope).toInt().toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                audioTrack = track
                track.write(samples, 0, samples.size)
                track.play()
            } catch (_: Exception) {
                runOnUiThread { status.text = "Could not play this preview on this device." }
            }
        }.start()
        status.text = "Playing ${tone.title}…"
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
