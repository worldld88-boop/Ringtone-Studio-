package com.ringtonestudio.app

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.app.DownloadManager
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.widget.ProgressBar
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.os.Vibrator
import android.os.VibratorManager
import android.os.VibrationEffect
import android.provider.MediaStore
import android.provider.Settings
import android.provider.ContactsContract
import android.content.pm.PackageManager
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.HorizontalScrollView
import android.widget.TextView
import android.widget.Toast
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.JavascriptInterface
import android.widget.ImageView
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private var uploadCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private val filePickerRequest = 4107
    private lateinit var status: TextView
    private lateinit var toneList: LinearLayout
    private lateinit var searchBox: EditText
    private var audioTrack: AudioTrack? = null
    private var importedPlayer: MediaPlayer? = null
    private var importedAudioName: String? = null
    private val downloadHandler = Handler(Looper.getMainLooper())
    private var downloadProgressDialog: AlertDialog? = null
    private var downloadProgressBar: ProgressBar? = null
    private var downloadProgressLabel: TextView? = null
    private var downloadProgressRunnable: Runnable? = null
    private lateinit var editorActions: LinearLayout
    private lateinit var editorFileLabel: TextView
    private var selectedTone: Tone? = null
    private var sequentialIndex = 0
    private var pendingSetUri: Uri? = null
    private var lastSavedUri: Uri? = null
    private var pendingContactUri: Uri? = null
    private var pendingAudioUri: Uri? = null
    private var pendingContactGroup: String? = null
    private var pendingGroupApply: String? = null
    private var pendingRingtoneType: Int = RingtoneManager.TYPE_RINGTONE
    private var showingSavedOnly = false
    private var selectedCategory = "All"
    private lateinit var mainScroll: ScrollView
    private val favorites by lazy { getSharedPreferences("ringtone_studio", MODE_PRIVATE) }

    data class Tone(val id: Int, val title: String, val category: String, val firstHz: Int, val secondHz: Int)

    private val tones: List<Tone> = (1..120).map { n ->
        val categories = listOf("Classic", "Melody", "Soft", "Digital", "Nature", "Rhythm")
        Tone(n, "Studio Ringtone %03d".format(n), categories[(n - 1) % categories.size],
            330 + ((n * 37) % 700), 440 + ((n * 53) % 850))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this)
        openLiveApp()
    }

    private fun openLiveApp() {
        // Keep the web content below Android's system bars. Android 15+
        // enforces edge-to-edge for targetSdk 35 unless the app opts out.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(true)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = 0
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        window.statusBarColor = android.graphics.Color.rgb(11, 8, 32)
        window.navigationBarColor = android.graphics.Color.rgb(11, 8, 32)
        window.setFlags(0, android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        webView = WebView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(android.graphics.Color.rgb(11, 8, 32))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE // Always load the latest AppDeploy Live UI, including Settings menu updates.
            // Render the Live site at the device's actual CSS viewport width,
            // rather than scaling a desktop-sized page down to phone width.
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            settings.textZoom = 100
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(false)
            settings.userAgentString = settings.userAgentString + " RingtoneStudioAndroid"
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(CREATOR_PANEL_MOBILE_FIX, null)
                    view?.evaluateJavascript(NATIVE_AUDIO_PANEL, null)
                }
            }
            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                enqueueSoundLibraryDownload(url, URLUtil.guessFileName(url ?: "", contentDisposition, mimeType), mimeType, userAgent ?: settings.userAgentString)
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: android.webkit.ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    uploadCallback?.onReceiveValue(null)
                    uploadCallback = filePathCallback
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "image/*"))
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                    }
                    return try {
                        startActivityForResult(Intent.createChooser(intent, "Choose a file"), filePickerRequest)
                        true
                    } catch (_: Exception) {
                        uploadCallback = null
                        false
                    }
                }
            }
        }
        webView.addJavascriptInterface(AndroidRingtoneBridge(), "RingtoneStudioNative")
        setContentView(webView)
        webView.loadUrl("https://ringtone-studio-l0laky.v2.appdeploy.ai/")
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }


    private fun enqueueSoundLibraryDownload(url: String?, suggestedName: String?, mimeType: String?, userAgent: String?) {
        try {
            if (url.isNullOrBlank() || !(url.startsWith("https://") || url.startsWith("http://"))) {
                Toast.makeText(this, "This download link is not supported.", Toast.LENGTH_LONG).show()
                return
            }
            val rawName = suggestedName?.takeIf { it.isNotBlank() } ?: "Ringtone_Studio_Audio.mp3"
            val safeName = rawName.replace(Regex("""[\\/:*?"<>|]"""), "_").take(120).ifBlank { "Ringtone_Studio_Audio.mp3" }
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(safeName)
                setDescription("Downloading from Ringtone Studio Sound Library")
                setMimeType(mimeType ?: "audio/mpeg")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                addRequestHeader("User-Agent", userAgent ?: webView.settings.userAgentString)
                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Ringtone Studio/$safeName")
            }
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)
            showDownloadProgress(downloadId, safeName)
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed: ${e.message ?: "please try again"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showDownloadProgress(downloadId: Long, title: String) {
        downloadProgressRunnable?.let { downloadHandler.removeCallbacks(it) }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val progressLabel = TextView(this).apply {
            text = "Preparing download…"
            textSize = 14f
            setPadding(0, 14, 0, 8)
        }
        downloadProgressBar = progressBar
        downloadProgressLabel = progressLabel
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 8)
            addView(progressBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 18))
            addView(progressLabel)
        }
        val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        downloadProgressDialog = AlertDialog.Builder(this)
            .setTitle("Downloading: $title")
            .setView(content)
            .setNegativeButton("Cancel") { _, _ ->
                manager.remove(downloadId)
                downloadProgressRunnable?.let { downloadHandler.removeCallbacks(it) }
                downloadProgressLabel?.text = "Download cancelled."
            }
            .create()
        downloadProgressDialog?.setOnDismissListener {
            downloadProgressRunnable?.let { downloadHandler.removeCallbacks(it) }
        }
        downloadProgressDialog?.show()

        val poll = object : Runnable {
            override fun run() {
                val query = DownloadManager.Query().setFilterById(downloadId)
                val cursor = try { manager.query(query) } catch (_: Exception) { null }
                var keepPolling = false
                cursor?.use {
                    if (it.moveToFirst()) {
                        val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val state = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        if (total > 0) {
                            val percent = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            downloadProgressBar?.progress = percent
                            downloadProgressLabel?.text = "$percent% • ${formatBytes(downloaded)} / ${formatBytes(total)}"
                        } else {
                            downloadProgressLabel?.text = "${formatBytes(downloaded)} downloaded…"
                        }
                        when (state) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                downloadProgressBar?.progress = 100
                                downloadProgressLabel?.text = "100% • Download complete. Files > Downloads > Ringtone Studio."
                            }
                            DownloadManager.STATUS_FAILED -> downloadProgressLabel?.text = "Download failed. Please try again."
                            DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> keepPolling = true
                        }
                    }
                }
                if (keepPolling && downloadProgressDialog?.isShowing == true) {
                    downloadHandler.postDelayed(this, 400)
                }
            }
        }
        downloadProgressRunnable = poll
        downloadHandler.post(poll)
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return "${bytes / 1024} KB"
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private inner class AndroidRingtoneBridge {
        @JavascriptInterface fun chooseAudio() { runOnUiThread { openAudioPicker() } }
        @JavascriptInterface fun chooseAndSetRingtone() { runOnUiThread { pendingRingtoneType = RingtoneManager.TYPE_RINGTONE; setRingtoneAfterImport = true; openAudioPicker() } }
        @JavascriptInterface fun previewAudio() { runOnUiThread { previewImportedAudio() } }
        @JavascriptInterface fun stopAudio() { runOnUiThread { stopImportedPreview(); showNativeMessage("Preview stopped.") } }
        @JavascriptInterface fun setRingtone() { runOnUiThread { setImportedSystemSound(RingtoneManager.TYPE_RINGTONE) } }
        @JavascriptInterface fun setNotification() { runOnUiThread { setImportedSystemSound(RingtoneManager.TYPE_NOTIFICATION) } }
        @JavascriptInterface fun setAlarm() { runOnUiThread { setImportedSystemSound(RingtoneManager.TYPE_ALARM) } }
        @JavascriptInterface fun setContactRingtone() { runOnUiThread { startContactPicker() } }
        @JavascriptInterface fun setFamilyContactRingtone() { runOnUiThread { startGroupContactPicker("Family") } }
        @JavascriptInterface fun setFriendsContactRingtone() { runOnUiThread { startGroupContactPicker("Friends") } }
        @JavascriptInterface fun downloadLibraryTone(url: String, name: String) { runOnUiThread { enqueueSoundLibraryDownload(url, name, "audio/mpeg", webView.settings.userAgentString) } }
        @JavascriptInterface fun setLibraryTone(url: String, name: String, target: String) { runOnUiThread { importLibraryTone(url, name, target) } }
        @JavascriptInterface fun setRandomRotation() { runOnUiThread { requestCallRotation("RANDOM") } }
        @JavascriptInterface fun setSequentialRotation() { runOnUiThread { requestCallRotation("SEQUENTIAL") } }
        @JavascriptInterface fun disableCallRotation() { runOnUiThread { disableCallRotationMode() } }
        @JavascriptInterface fun checkSystemPermission() { runOnUiThread {
            if (Settings.System.canWrite(this@MainActivity)) showNativeMessage("Modify system settings permission is allowed.")
            else { showNativeMessage("Permission required: allow Modify system settings."); startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) }
        } }
        @JavascriptInterface fun previewVibration() { runOnUiThread {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(VibratorManager::class.java).defaultVibrator else (getSystemService(VIBRATOR_SERVICE) as Vibrator)
            if (vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator.vibrate(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE)) else vibrator.vibrate(350)
                showNativeMessage("Vibration test played. No extra runtime prompt is required for Android's normal VIBRATE permission.")
            } else showNativeMessage("This phone does not report a vibrator.")
        } }
    }

    private fun requestCallRotation(mode: String) {
        favorites.edit().putString("pending_call_rotation_mode", mode).apply()
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.READ_PHONE_STATE), 4104)
            showNativeMessage("Allow Phone state permission to detect when a call ends. The app does not read phone numbers or call logs.")
            return
        }
        continuePendingCallRotation()
    }

    private fun continuePendingCallRotation() {
        val mode = favorites.getString("pending_call_rotation_mode", null) ?: return
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        if (!Settings.System.canWrite(this)) {
            showNativeMessage("Allow Modify system settings to enable automatic ringtone rotation, then return to the app.")
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            return
        }
        val playlist = favorites.getString("rotation_playlist", "").orEmpty()
            .split("\\n").filter { it.isNotBlank() }.mapNotNull { raw -> try { Uri.parse(raw) } catch (_: Exception) { null } }
        val index = if (mode == "RANDOM" && playlist.isNotEmpty()) Random.nextInt(playlist.size) else 0
        favorites.edit()
            .putString("call_rotation_mode", mode)
            .putInt("call_rotation_index", index)
            .putBoolean("call_rotation_call_seen", false)
            .remove("pending_call_rotation_mode")
            .apply()
        pendingRingtoneType = RingtoneManager.TYPE_RINGTONE
        if (playlist.isNotEmpty()) {
            try {
                RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, playlist[index])
            } catch (e: Exception) {
                showNativeMessage("Could not activate imported playlist: ${e.message ?: "system rejected ringtone"}.")
                return
            }
        } else {
            saveTone(tones[if (mode == "RANDOM") Random.nextInt(tones.size) else 0], true)
        }
        val sourceLabel = if (playlist.isEmpty()) "built-in demo tones (import audio to use your own playlist)" else "${playlist.size} imported tones"
        showNativeMessage(if (mode == "RANDOM") "Random rotation enabled using $sourceLabel. The next tone is selected after each call ends." else "Sequential rotation enabled using $sourceLabel. The next tone advances after each call ends.")
    }

    private fun disableCallRotationMode() {
        favorites.edit()
            .remove("call_rotation_mode")
            .remove("pending_call_rotation_mode")
            .putBoolean("call_rotation_call_seen", false)
            .apply()
        showNativeMessage("Automatic call rotation is off. Your current phone ringtone was not changed.")
    }

    private fun showNativeMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (::webView.isInitialized) webView.evaluateJavascript("document.dispatchEvent(new CustomEvent('rs-native-status',{detail:" + org.json.JSONObject.quote(message) + "}));", null)
    }

    private fun importLibraryTone(url: String, name: String, target: String) {
        val targetType = when (target) {
            "ringtone" -> RingtoneManager.TYPE_RINGTONE
            "notification" -> RingtoneManager.TYPE_NOTIFICATION
            "alarm" -> RingtoneManager.TYPE_ALARM
            "contact" -> RingtoneManager.TYPE_RINGTONE
            else -> {
                showNativeMessage("Unknown sound destination.")
                return
            }
        }
        if (!url.startsWith("https://")) {
            showNativeMessage("Only secure HTTPS audio links can be imported.")
            return
        }
        showNativeMessage("Downloading $name from Sound Library…")
        Thread {
            var savedUri: Uri? = null
            try {
                val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                connection.connect()
                if (connection.responseCode !in 200..299) {
                    throw IllegalStateException("Audio server returned HTTP ${connection.responseCode}")
                }
                val mimeType = connection.contentType?.substringBefore(";")?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
                val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "mp3"
                val safeName = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(70).ifBlank { "Ringtone Studio Track" }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "${safeName}.${extension}")
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Ringtones/Ringtone Studio")
                    put(MediaStore.Audio.Media.IS_RINGTONE, if (targetType == RingtoneManager.TYPE_RINGTONE) 1 else 0)
                    put(MediaStore.Audio.Media.IS_NOTIFICATION, if (targetType == RingtoneManager.TYPE_NOTIFICATION) 1 else 0)
                    put(MediaStore.Audio.Media.IS_ALARM, if (targetType == RingtoneManager.TYPE_ALARM) 1 else 0)
                }
                savedUri = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create the downloaded audio file")
                connection.inputStream.use { input ->
                    contentResolver.openOutputStream(savedUri!!)?.use { output -> input.copyTo(output) }
                        ?: throw IllegalStateException("Could not save the downloaded audio")
                }
                connection.disconnect()
                val completedUri = savedUri
                runOnUiThread {
                    lastSavedUri = completedUri
                    importedAudioName = name
                    pendingRingtoneType = targetType
                    if (target == "contact") {
                        showNativeMessage("$name downloaded. Choose the contact to assign it.")
                        startContactPicker()
                    } else {
                        setSystemSound(completedUri!!, targetType)
                        showNativeMessage("$name downloaded. Android will apply it as your $target sound after permission is granted.")
                    }
                }
            } catch (e: Exception) {
                savedUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
                runOnUiThread { showNativeMessage("Could not import $name: ${e.message ?: "download failed"}") }
            }
        }.start()
    }

    private fun setImportedSystemSound(type: Int) {
        val uri = lastSavedUri
        if (uri == null) { showNativeMessage("पहले audio file चुनें।"); return }
        pendingRingtoneType = type
        setSystemSound(uri, type)
    }

    private val NATIVE_AUDIO_PANEL = """
      (function(){
        if (!/RingtoneStudioAndroid/i.test(navigator.userAgent) || window.__rsNativePanel) return;
        window.__rsNativePanel = true;
        var box=document.createElement('section'); box.id='rs-native-audio-tools';
        box.innerHTML='<b>Android Ringtone Tools</b><p>System sound changes require your approval. No setting is changed before permission is granted.</p><div class="rs-native-grid"><button data-a="chooseAudio">Import audio</button><button data-a="previewAudio">Preview</button><button data-a="stopAudio">Stop</button><button data-a="checkSystemPermission">Check / allow system permission</button><button data-a="setRingtone">Set phone ringtone</button><button data-a="setNotification">Set notification sound</button><button data-a="setAlarm">Set alarm sound</button><button data-a="setContactRingtone" style="grid-column:1/-1">Choose contact ringtone</button><button data-a="setFamilyContactRingtone">Set Family ringtone</button><button data-a="setFriendsContactRingtone">Set Friends ringtone</button><button data-a="previewVibration" style="grid-column:1/-1">Test vibration</button><button data-a="setRandomRotation">Enable random call rotation</button><button data-a="setSequentialRotation">Enable sequential call rotation</button><button data-a="disableCallRotation" style="grid-column:1/-1">Turn off automatic rotation</button></div><small id="rs-native-status"></small><p><b>Rotation playlist:</b> imported audio is automatically added to the Random / Sequential playlist. Use Family or Friends to assign the currently imported sound to a selected contact. <b>Automatic rotation:</b> after each completed or missed call, the app selects the ringtone for the next call. Android does not allow this app to replace the ringtone already playing during an incoming call. Phone-state permission is used only to detect ringing/off-hook/idle state; phone numbers and call logs are not read.</p>';
        var st=document.createElement('style'); st.textContent='#rs-native-audio-tools{display:none;margin:18px 0;padding:16px;border:1px solid #6650a5;border-radius:18px;background:#17112f;color:#fff}#rs-native-audio-tools p{font-size:12px;opacity:.8}#rs-native-audio-tools .rs-native-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}#rs-native-audio-tools button{min-height:44px;border:1px solid #8068c9;border-radius:12px;background:#302257;color:#fff;font-weight:600;padding:8px}#rs-native-status{display:block;margin-top:8px}'; document.head.appendChild(st);
        var target=document.querySelector('main')||document.body; target.insertBefore(box,target.firstChild);
        var gear=document.querySelector('.topbar .icon-btn:last-child');
        if(gear){gear.setAttribute('aria-label','Android sound settings');gear.setAttribute('title','Android sound settings');gear.addEventListener('click',function(e){e.preventDefault();e.stopPropagation();box.style.display=box.style.display==='block'?'none':'block';if(box.style.display==='block')box.scrollIntoView({behavior:'smooth',block:'start'});},true);}
        else {var toggle=document.createElement('button');toggle.type='button';toggle.textContent='⚙';toggle.setAttribute('aria-label','Android sound settings');toggle.style.cssText='position:fixed;right:18px;top:90px;z-index:9999;width:48px;height:48px;border-radius:14px;background:#302257;color:white;border:1px solid #8068c9;font-size:24px';toggle.onclick=function(){box.style.display=box.style.display==='block'?'none':'block';};document.body.appendChild(toggle);}
        box.addEventListener('click',function(e){var b=e.target.closest('button[data-a]');if(!b)return;var a=b.getAttribute('data-a');if(window.RingtoneStudioNative&&typeof window.RingtoneStudioNative[a]==='function')window.RingtoneStudioNative[a]();});
        document.addEventListener('rs-native-status',function(e){var el=document.getElementById('rs-native-status');if(el)el.textContent=String(e.detail||'');});
      })();
    """.trimIndent()
    private val CREATOR_PANEL_MOBILE_FIX = """
        (function() {
          if (window.__rsCreatorMobileFix) return;
          window.__rsCreatorMobileFix = true;
          var style = document.createElement('style');
          style.id = 'rs-creator-mobile-fix';
          style.textContent = `
            .admin-preview { margin-top: 24px !important; padding-top: 18px !important; }
            .admin-preview .section-heading { align-items: flex-start !important; gap: 12px !important; }
            .admin-preview .admin-row { display:flex !important; justify-content:space-between !important; align-items:center !important; gap:12px !important; flex-wrap:wrap !important; }
            .admin-preview .approval-item { display:flex !important; flex-direction:column !important; align-items:stretch !important; gap:14px !important; width:100% !important; box-sizing:border-box !important; padding:16px !important; margin:12px 0 !important; overflow-wrap:anywhere !important; }
            .admin-preview .approval-item > div:first-child { display:flex !important; flex-direction:column !important; align-items:flex-start !important; gap:9px !important; min-width:0 !important; width:100% !important; }
            .admin-preview .approval-item strong, .admin-preview .approval-item small, .admin-preview .approval-item b { display:block !important; max-width:100% !important; line-height:1.45 !important; overflow-wrap:anywhere !important; }
            .admin-preview .approval-item .saved-download { display:inline-flex !important; align-items:center !important; gap:8px !important; min-height:42px !important; padding:8px 12px !important; }
            .admin-preview .approval-actions { display:grid !important; grid-template-columns:repeat(2,minmax(0,1fr)) !important; gap:10px !important; width:100% !important; }
            .admin-preview .approval-actions button { min-width:0 !important; min-height:46px !important; width:100% !important; white-space:normal !important; }
            /* Mobile layout pass: preserve the Live site's visual language while making controls thumb-friendly. */
            .topbar { min-height:72px !important; height:auto !important; padding-left:16px !important; padding-right:16px !important; gap:10px !important; }
            .brand { min-width:0 !important; flex:1 1 auto !important; gap:9px !important; }
            .brand strong { font-size:clamp(13px,4vw,16px) !important; letter-spacing:.5px !important; white-space:nowrap !important; }
            .brand small { font-size:8px !important; letter-spacing:1px !important; }
            .icon-btn { flex:0 0 42px !important; width:42px !important; height:42px !important; }
            main { padding-left:14px !important; padding-right:14px !important; }
            .hero { padding:28px 18px 30px !important; min-height:0 !important; }
            .hero h1 { font-size:clamp(30px,8vw,40px) !important; line-height:1.08 !important; letter-spacing:-1px !important; }
            .hero p { font-size:14px !important; }
            .primary-btn, .bundle-btn, .save-clip-btn, .upload-zone { min-height:48px !important; }
            .upload-zone { padding:18px 12px !important; }
            .tone-row { display:grid !important; grid-template-columns:46px minmax(0,1fr) 40px 34px !important; grid-template-areas:'play info favorite more' 'wave info favorite more' !important; gap:8px 8px !important; padding:14px 8px !important; min-height:88px !important; }
            .tone-play { grid-area:play !important; width:44px !important; height:44px !important; border-radius:13px !important; }
            .tone-wave { grid-area:wave !important; width:44px !important; }
            .tone-info { grid-area:info !important; width:100% !important; }
            .tone-info strong { font-size:14px !important; line-height:1.35 !important; white-space:normal !important; overflow-wrap:anywhere !important; }
            .tone-info small { font-size:11px !important; line-height:1.4 !important; }
            .tone-length { display:none !important; }
            .favorite-btn { grid-area:favorite !important; width:44px !important; height:44px !important; display:grid !important; place-items:center !important; border:1px solid #8e78ff44 !important; border-radius:12px !important; font-size:18px !important; }\n            .tone-more-wrap { grid-area:more !important; align-self:center !important; }\n            .tone-more-btn { width:34px !important; height:40px !important; }\n            .tone-action-menu { right:0 !important; }
            .category { min-height:38px !important; padding:9px 14px !important; font-size:11px !important; }
            .search-box { min-height:50px !important; }
            .search-box input { font-size:15px !important; }
            .set-grid { gap:10px !important; }
            .set-item { min-height:112px !important; padding:15px !important; }
            .set-item strong { font-size:13px !important; line-height:1.3 !important; }
            .set-item small { font-size:11px !important; line-height:1.4 !important; }
            .bottom-nav { min-height:68px !important; }
            @media (max-width:360px) {
              .tone-row { grid-template-columns:42px minmax(0,1fr) 40px !important; gap:7px !important; }
              .tone-play,.favorite-btn { width:40px !important; height:40px !important; }
              .brand strong { font-size:12px !important; }
              .set-grid { grid-template-columns:1fr !important; }
            }
            #rs-payment-image-viewer { position:fixed; inset:0; z-index:2147483647; background:#080615; display:flex; flex-direction:column; padding:env(safe-area-inset-top) 12px env(safe-area-inset-bottom); box-sizing:border-box; }
            #rs-payment-image-viewer .rs-viewer-bar { height:54px; flex:0 0 54px; display:flex; align-items:center; gap:14px; color:#fff; font:600 16px sans-serif; }
            #rs-payment-image-viewer button { border:1px solid #55447d; background:#211a3d; color:#fff; border-radius:12px; min-width:76px; min-height:42px; padding:8px 14px; font-size:15px; }
            #rs-payment-image-viewer .rs-viewer-image-wrap { flex:1; min-height:0; display:flex; align-items:center; justify-content:center; overflow:hidden; }
            #rs-payment-image-viewer img { display:block; max-width:100%; max-height:100%; width:auto; height:auto; object-fit:contain; }
          `;
          document.head.appendChild(style);

          // Do not synthesize substitute audio for catalog tracks. Playback must use the page's actual media source.
          function rsHideInstallPrompt() {
            Array.prototype.forEach.call(document.querySelectorAll('body *'), function(el) {
              if (el.children.length > 3) return;
              var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
              if (!txt || txt.length > 90 || !txt.includes('install')) return;
              if (!txt.includes('ringtone studio')) return;
              var node = el;
              for (var depth = 0; depth < 4 && node && node !== document.body; depth++, node = node.parentElement) {
                var pos = window.getComputedStyle(node).position;
                if (pos === 'fixed' || pos === 'sticky') {
                  node.style.setProperty('display', 'none', 'important');
                  break;
                }
              }
            });
          }
          rsHideInstallPrompt();
          var rsObserver = new MutationObserver(function() {
            rsHideInstallPrompt();
          });
          rsObserver.observe(document.documentElement, {childList:true, subtree:true});
          function closeViewer() {
            var v = document.getElementById('rs-payment-image-viewer');
            if (v) v.remove();
            if (history.state && history.state.rsPaymentViewer) history.back();
          }
          function openViewer(src) {
            if (!src) return;
            var old = document.getElementById('rs-payment-image-viewer');
            if (old) old.remove();
            var v = document.createElement('div');
            v.id = 'rs-payment-image-viewer';
            v.innerHTML = '<div class="rs-viewer-bar"><button type="button" aria-label="Back">← Back</button><span>Payment screenshot</span></div><div class="rs-viewer-image-wrap"><img alt="Payment screenshot" /></div>';
            v.querySelector('img').src = src;
            v.querySelector('button').addEventListener('click', closeViewer);
            document.body.appendChild(v);
            history.pushState({rsPaymentViewer:true}, '');
          }
          document.addEventListener('click', function(e) {
            var link = e.target && e.target.closest ? e.target.closest('a.saved-download') : null;
            if (link) {
              e.preventDefault(); e.stopPropagation();
              openViewer(link.href);
            }
          }, true);
          window.addEventListener('popstate', function() {
            var v = document.getElementById('rs-payment-image-viewer');
            if (v) v.remove();
          });
        })();
    """.trimIndent()

    private fun renderHome() {
        val bg = 0xFF0B0820.toInt()
        val panel = 0xFF1B1640.toInt()
        val accent = 0xFF8A5CFF.toInt()
        val muted = 0xFFB8B1D7.toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(16, 14, 16, 12) }
        header.addView(TextView(this).apply { text = "◉"; textSize = 25f; setTextColor(-1); gravity = Gravity.CENTER; background = android.graphics.drawable.GradientDrawable().apply { setColor(accent); cornerRadius = 30f } }, LinearLayout.LayoutParams(42,42))
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(10,0,0,0); addView(TextView(this@MainActivity).apply { text = "RINGTONE STUDIO"; textSize = 14f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD }); addView(TextView(this@MainActivity).apply { text = "MAKE EVERY CALL YOURS"; textSize = 8f; setTextColor(muted) }) }
        header.addView(brand, LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Button(this).apply { text = "⚙"; setOnClickListener { status.text = "Settings" } })
        root.addView(header)
        val scroll = ScrollView(this)
        mainScroll = scroll
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16,10,16,18) }
        scroll.addView(page)
        page.addView(TextView(this).apply { text = "YOUR SOUND. YOUR STYLE."; textSize = 10f; setTextColor(0xFFB79CFF.toInt()); typeface = Typeface.DEFAULT_BOLD })
        val hero = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18,18,18,18); background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF33206C.toInt(),0xFF172A68.toInt())).apply { cornerRadius = 28f; setStroke(1,0xFF55408D.toInt()) } }
        hero.addView(TextView(this).apply { text = "Set the tone\nfor every moment."; textSize = 24f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD })
        hero.addView(TextView(this).apply { text = "Discover sounds, create your own ringtone, and shape the way your phone feels."; textSize = 12f; setTextColor(muted); setPadding(0,8,0,12) })
        hero.addView(Button(this).apply { text = "♫  Explore sounds  ›"; setOnClickListener { searchBox.requestFocus() } })
        hero.addView(TextView(this).apply { text = "▂▅▇▅▃▆▂"; textSize = 28f; setTextColor(0xFF9A8BFF.toInt()); gravity = Gravity.RIGHT })
        page.addView(hero, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = 12 })
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(8,14,8,14); background = android.graphics.drawable.GradientDrawable().apply { setColor(panel); cornerRadius = 20f } }
        listOf("120\nDEMO TONES","Saved\nFAVORITES","3\nSMART MODES").forEach { t -> stats.addView(TextView(this).apply { text = t; textSize = 11f; gravity = Gravity.CENTER; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0,-2,1f)) }
        page.addView(stats)
        page.addView(TextView(this).apply { text = "CREATE YOUR SOUND\nRingtone editor"; textSize = 18f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD; setPadding(0,18,0,10) })
        val editor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(18,22,18,22); background = android.graphics.drawable.GradientDrawable().apply { setColor(panel); cornerRadius = 22f } }
        editor.addView(TextView(this).apply { text = "⇧\nChoose audio from your phone\nMP3, WAV, M4A and supported audio files"; textSize = 13f; gravity = Gravity.CENTER; setTextColor(muted) })
        editor.addView(Button(this).apply { text = "Browse files"; setOnClickListener { openAudioPicker() } })
        editorFileLabel = TextView(this).apply {
            text = "No audio selected yet"
            textSize = 12f
            setTextColor(muted)
            setPadding(0, 12, 0, 8)
        }
        editor.addView(editorFileLabel)
        editorActions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        editorActions.addView(Button(this).apply {
            text = "▶  Preview selected audio"
            setOnClickListener { previewImportedAudio() }
        })
        editorActions.addView(Button(this).apply {
            text = "Ⅱ  Stop preview"
            setOnClickListener { stopImportedPreview() }
        })
        editorActions.addView(Button(this).apply {
            text = "Set as phone ringtone"
            setOnClickListener { lastSavedUri?.let { setSystemSound(it, RingtoneManager.TYPE_RINGTONE) } }
        })
        editorActions.addView(Button(this).apply {
            text = "Set as notification sound"
            setOnClickListener { lastSavedUri?.let { setSystemSound(it, RingtoneManager.TYPE_NOTIFICATION) } }
        })
        editorActions.addView(Button(this).apply {
            text = "Set as alarm sound"
            setOnClickListener { lastSavedUri?.let { setSystemSound(it, RingtoneManager.TYPE_ALARM) } }
        })
        editorActions.addView(Button(this).apply {
            text = "Set for a contact"
            setOnClickListener { startContactPicker() }
        })
        editor.addView(editorActions)
        page.addView(editor)
        page.addView(TextView(this).apply { text = "FIND YOUR FREQUENCY\nSound library"; textSize = 18f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD; setPadding(0,18,0,8) })
        searchBox = EditText(this).apply { hint = "Search sounds..."; setSingleLine(true); setTextColor(-1); setHintTextColor(muted); setBackgroundColor(panel) }
        page.addView(searchBox)
        val categoriesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 10, 0, 10) }
        listOf("All", "Classic", "Melody", "Soft", "Digital", "Nature", "Rhythm").forEach { category ->
            val chip = Button(this).apply {
                text = category
                isAllCaps = false
                textSize = 11f
                setOnClickListener { selectedCategory = category; filterTones() }
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (selectedCategory == category) 0xFF33245F.toInt() else 0xFF151329.toInt())
                    cornerRadius = 28f
                    setStroke(1, if (selectedCategory == category) 0xFF8A6BFF.toInt() else 0xFF37304F.toInt())
                }
                setTextColor(if (selectedCategory == category) 0xFFD8CCFF.toInt() else muted)
            }
            categoriesRow.addView(chip, LinearLayout.LayoutParams(-2, 38).apply { rightMargin = 6 })
        }
        page.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(categoriesRow) })
        status = TextView(this).apply { text = "FEATURED SOUNDS  •  120 TONES"; textSize = 10f; setTextColor(0xFFB79CFF.toInt()); setPadding(0,12,0,8) }
        page.addView(status)
        toneList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(toneList)
        page.addView(TextView(this).apply { text = "SET YOUR SOUND"; textSize = 16f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD; setPadding(0,18,0,8) })
        val setActions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12,10,12,10); background = android.graphics.drawable.GradientDrawable().apply { setColor(panel); cornerRadius = 18f } }
        listOf("Phone ringtone" to RingtoneManager.TYPE_RINGTONE, "Notification sound" to RingtoneManager.TYPE_NOTIFICATION, "Alarm sound" to RingtoneManager.TYPE_ALARM).forEach { (name, type) -> setActions.addView(Button(this).apply { text = "Set as $name"; setOnClickListener { selectedTone?.let { saveToneForType(it, type) } ?: run { status.text = "Select a tone from the list first." } } }) }
        setActions.addView(Button(this).apply { text = "Set for a contact"; setOnClickListener { selectedTone?.let { saveTone(it, false) }; startContactPicker() } })
        page.addView(setActions)
        page.addView(TextView(this).apply { text = "SMART RINGTONE MODES"; textSize = 16f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD; setPadding(0,18,0,8) })
        val smartModes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        smartModes.addView(Button(this).apply { text = "✦ Random mode"; setOnClickListener { chooseAndSet(tones.random()) } })
        smartModes.addView(Button(this).apply { text = "⇢ Sequential mode"; setOnClickListener { val tone = tones[sequentialIndex % tones.size]; sequentialIndex++; chooseAndSet(tone) } })
        smartModes.addView(Button(this).apply { text = "♙ Contact mode"; setOnClickListener { selectedTone?.let { saveTone(it, false) }; startContactPicker() } })
        page.addView(smartModes)
        page.addView(TextView(this).apply { text = "ALL MODES BUNDLE\n₹15 / month • 30 days\nUnlock Random, Sequential and Contact modes together."; textSize = 15f; setTextColor(-1); setPadding(16,18,16,18); background = android.graphics.drawable.GradientDrawable().apply { setColor(panel); cornerRadius = 20f } })
        page.addView(TextView(this).apply { text = "PREMIUM PAYMENT\\n₹15 / 30 DAYS"; textSize = 18f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD; setPadding(0,22,0,10) })
        page.addView(TextView(this).apply { text = "Scan any one QR code with your UPI app. Names are intentionally hidden."; textSize = 12f; setTextColor(muted); setPadding(0,0,0,10) })
        // Only the two approved payment QR images are shown. The first QR is intentionally excluded.
        val paymentAccounts = listOf(2 to "UPI Payment Option 1", 3 to "UPI Payment Option 2")
        paymentAccounts.forEach { (qrNumber, label) ->
            val paymentCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(14,14,14,14)
                background = android.graphics.drawable.GradientDrawable().apply { setColor(panel); cornerRadius = 18f }
            }
            paymentCard.addView(TextView(this).apply {
                text = label
                textSize = 15f
                setTextColor(-1)
                typeface = Typeface.DEFAULT_BOLD
            })
            val qrImage = ImageView(this).apply {
                setPadding(8,8,8,8)
                setBackgroundColor(-1)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = label
            }
            try {
                val encoded = assets.open("payment_qr_${qrNumber}.b64").bufferedReader().use { it.readText().trim() }
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                val qrBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (qrBitmap != null) qrImage.setImageBitmap(qrBitmap)
                else throw IllegalStateException("QR image could not be decoded")
            } catch (e: Exception) {
                status.text = "$label could not be loaded: ${e.message}"
            }
            paymentCard.addView(qrImage, LinearLayout.LayoutParams(240,240))
            paymentCard.addView(TextView(this).apply {
                text = "Scan with any UPI app • Premium ₹15 / 30 days"
                textSize = 12f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0,8,0,0)
            })
            page.addView(paymentCard, LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = 10 })
        }
        page.addView(TextView(this).apply { text = "PAYMENT REQUEST"; textSize = 16f; setTextColor(-1); typeface = Typeface.DEFAULT_BOLD; setPadding(0,18,0,8) })
        page.addView(TextView(this).apply { text = "After paying ₹15 using either QR above, enter the 12-digit UTR/reference number. Your request remains pending until the owner verifies the payment."; textSize = 12f; setTextColor(muted); setPadding(0,0,0,10) })
        val utrInput = EditText(this).apply {
            hint = "12-digit UTR / transaction reference"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(12))
            setTextColor(-1)
            setHintTextColor(muted)
            setBackgroundColor(panel)
        }
        page.addView(utrInput)
        var selectedQrOption = 2
        val qrChoiceRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qrChoiceRow.addView(Button(this).apply { text = "Paid using QR 1"; setOnClickListener { selectedQrOption = 2; status.text = "QR option 1 selected." } }, LinearLayout.LayoutParams(0,-2,1f))
        qrChoiceRow.addView(Button(this).apply { text = "Paid using QR 2"; setOnClickListener { selectedQrOption = 3; status.text = "QR option 2 selected." } }, LinearLayout.LayoutParams(0,-2,1f))
        page.addView(qrChoiceRow)
        page.addView(Button(this).apply {
            text = "Submit ₹15 payment request"
            setOnClickListener {
                val utr = utrInput.text.toString().trim()
                if (!utr.matches(Regex("[0-9]{12}"))) {
                    status.text = "Enter a valid 12-digit UTR number."
                } else {
                    val requestId = "RS-" + System.currentTimeMillis().toString()
                    favorites.edit()
                        .putString("premium_request_id", requestId)
                        .putString("premium_request_utr", utr)
                        .putInt("premium_request_qr", selectedQrOption)
                        .putLong("premium_request_time", System.currentTimeMillis())
                        .putString("premium_request_status", "PENDING")
                        .apply()
                    status.text = "Request $requestId saved as PENDING on this phone. Premium is not active until owner verification."
                    utrInput.setText("")
                }
            }
        })
        page.addView(TextView(this).apply {
            text = "SECURITY: This build records the request locally only. It does not collect UPI PIN/OTP and does not unlock Premium. To send requests to the Creator Panel and approve them centrally, a private HTTPS backend endpoint must be connected."
            textSize = 11f
            setTextColor(muted)
            setPadding(12,10,12,16)
        })
        showTones(tones)
        root.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(4,8,4,8); setBackgroundColor(0xFF0D0A24.toInt()) }
        val tabNames = listOf("♫\nDiscover", "✂\nEditor", "☷\nLibrary", "♡\nSaved")
        tabNames.forEachIndexed { index, item ->
            val tab = TextView(this).apply {
                text = item
                gravity = Gravity.CENTER
                textSize = 10f
                setTextColor(0xFFB79CFF.toInt())
                setOnClickListener {
                    when (index) {
                        0 -> { showingSavedOnly = false; filterTones(); mainScroll.smoothScrollTo(0, 0) }
                        1 -> { showingSavedOnly = false; filterTones(); mainScroll.smoothScrollTo(0, 450) }
                        2 -> { showingSavedOnly = false; filterTones(); mainScroll.smoothScrollTo(0, toneList.top) }
                        3 -> { showingSavedOnly = true; showTones(tones.filter { isFavorite(it) }); mainScroll.smoothScrollTo(0, toneList.top); status.text = "SAVED SOUNDS" }
                    }
                }
            }
            nav.addView(tab, LinearLayout.LayoutParams(0, 48, 1f))
        }
        root.addView(nav)
        styleNativeControls(root)
        setContentView(root)
    }
    private fun filterTones() {
        val query = searchBox.text.toString().trim().lowercase()
        val source = if (showingSavedOnly) tones.filter { isFavorite(it) } else tones
        val categoryFiltered = if (selectedCategory == "All") source else source.filter { it.category == selectedCategory }
        showTones(if (query.isEmpty()) categoryFiltered else categoryFiltered.filter {
            it.title.lowercase().contains(query) || it.category.lowercase().contains(query)
        })
    }

    private fun showTones(items: List<Tone>) {
        toneList.removeAllViews()
        items.forEach { tone ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 12, 12, 12)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFF121426.toInt())
                    cornerRadius = 20f
                    setStroke(1, 0xFF292440.toInt())
                }
            }
            card.addView(TextView(this).apply {
                text = "${tone.title}  •  ${tone.category}"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFF4F1FF.toInt())
                setPadding(2, 0, 2, 10)
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            actions.addView(Button(this).apply {
                text = "▶"
                contentDescription = "Play tone"
                setOnClickListener { selectedTone = tone; preview(tone) }
            }, LinearLayout.LayoutParams(46, 44).apply { rightMargin = 6 })
            actions.addView(TextView(this).apply {
                text = "▏▃▆▂▅▇▃▅"
                textSize = 15f
                setTextColor(0xFF9B86FF.toInt())
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(0, 44, 1f))
            actions.addView(Button(this).apply {
                text = "SAVE"
                setOnClickListener { selectedTone = tone; saveTone(tone, false) }
            }, LinearLayout.LayoutParams(62, 44).apply { rightMargin = 5 })
            actions.addView(Button(this).apply {
                text = "SET"
                setOnClickListener { selectedTone = tone; chooseAndSet(tone) }
            }, LinearLayout.LayoutParams(58, 44).apply { rightMargin = 5 })
            actions.addView(Button(this).apply {
                text = if (isFavorite(tone)) "♥" else "♡"
                setOnClickListener {
                    val nowSaved = !isFavorite(tone)
                    favorites.edit().putBoolean("favorite_" + tone.id, nowSaved).apply()
                    text = if (nowSaved) "♥" else "♡"
                    if (showingSavedOnly && !nowSaved) showTones(tones.filter { isFavorite(it) })
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f))
            card.addView(actions)
            toneList.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 })
        }
        if (items.isEmpty()) status.text = "No matching ringtones found."
    }

    private fun styleNativeControls(view: android.view.View) {
        if (view is Button) {
            view.isAllCaps = false
            view.textSize = if (view.text.toString().length > 8) 11f else 12f
            view.setTextColor(0xFFE7E0FF.toInt())
            view.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF211A3D.toInt())
                cornerRadius = 16f
                setStroke(1, 0xFF55447D.toInt())
            }
            view.elevation = 0f
            view.minimumHeight = 44
            view.setPadding(10, 8, 10, 8)
        } else if (view is EditText) {
            view.setTextColor(0xFFF5F2FF.toInt())
            view.setHintTextColor(0xFF89839F.toInt())
            view.setPadding(16, 12, 16, 12)
            view.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF111222.toInt())
                cornerRadius = 16f
                setStroke(1, 0xFF302A49.toInt())
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) styleNativeControls(view.getChildAt(i))
        }
    }

    private fun isFavorite(tone: Tone): Boolean = favorites.getBoolean("favorite_" + tone.id, false)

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

    private var setRingtoneAfterImport = false

    private fun openAudioPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, 4101)
    }

    private fun saveToneForType(tone: Tone, type: Int) {
        pendingRingtoneType = type
        saveTone(tone, false)
        lastSavedUri?.let { setSystemSound(it, type) }
    }

    private fun startContactPicker() { pendingContactGroup = null; startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI), 4102) }

    private fun startGroupContactPicker(group: String) {
        val toneUri = lastSavedUri
        if (toneUri == null) {
            showNativeMessage("Import or select the $group ringtone first, then apply it to your phone contacts.")
            return
        }
        favorites.edit().putString("group_ringtone_uri_$group", toneUri.toString()).apply()
        applyGroupRingtoneToContacts(group)
    }

    private fun applyGroupRingtoneToContacts(group: String) {
        if (group != "Family" && group != "Friends") return
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingGroupApply = group
            requestPermissions(
                arrayOf(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS),
                4105
            )
            showNativeMessage("Allow Contacts access so Ringtone Studio can find every contact in the $group group and assign its saved ringtone.")
            return
        }
        val rawUri = favorites.getString("group_ringtone_uri_$group", null)
        val toneUri = try { rawUri?.let { Uri.parse(it) } } catch (_: Exception) { null }
        if (toneUri == null) {
            showNativeMessage("No saved $group ringtone was found. Choose or import the audio again.")
            return
        }
        try {
            val groupIds = mutableListOf<Long>()
            contentResolver.query(
                ContactsContract.Groups.CONTENT_URI,
                arrayOf(ContactsContract.Groups._ID),
                "LOWER(" + ContactsContract.Groups.TITLE + ")=?",
                arrayOf(group.lowercase(java.util.Locale.ROOT)),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) groupIds.add(cursor.getLong(0))
            }
            if (groupIds.isEmpty()) {
                showNativeMessage("No phone Contacts group named $group was found. Create a $group group/label in your phone Contacts app, add the people, then tap Set $group ringtone again.")
                return
            }
            markAudioType(toneUri, RingtoneManager.TYPE_RINGTONE)
            val ringtoneValues = ContentValues().apply {
                put(ContactsContract.Contacts.CUSTOM_RINGTONE, toneUri.toString())
            }
            var updated = 0
            var matched = 0
            for (groupId in groupIds) {
                contentResolver.query(
                    ContactsContract.Data.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.GroupMembership.CONTACT_ID),
                    ContactsContract.Data.MIMETYPE + "=? AND " +
                        ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID + "=?",
                    arrayOf(ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE, groupId.toString()),
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val contactId = cursor.getLong(0)
                        matched++
                        val changed = contentResolver.update(
                            ContactsContract.Contacts.CONTENT_URI,
                            ringtoneValues,
                            ContactsContract.Contacts._ID + "=?",
                            arrayOf(contactId.toString())
                        )
                        if (changed > 0) updated++
                    }
                }
            }
            showNativeMessage(
                if (matched == 0) "The phone has a $group group, but it contains no contacts. Add contacts to that group and try again."
                else if (updated == matched) "$group ringtone applied to all $updated group contacts."
                else "$group ringtone applied to $updated of $matched contacts. Check contact permissions and try again."
            )
        } catch (e: SecurityException) {
            showNativeMessage("Contacts permission was denied. The $group ringtone was not applied.")
        } catch (e: Exception) {
            showNativeMessage("Could not apply the $group ringtone: ${e.message ?: "please try again"}")
        }
    }

    private fun reapplySavedGroupRingtones() {
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        listOf("Family", "Friends").forEach { group ->
            if (!favorites.getString("group_ringtone_uri_$group", null).isNullOrBlank()) {
                applyGroupRingtoneToContacts(group)
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == filePickerRequest) {
            val result = if (resultCode == RESULT_OK) data?.data?.let { arrayOf(it) } else null
            uploadCallback?.onReceiveValue(result)
            uploadCallback = null
            return
        }
        if (requestCode == 4101 && resultCode != RESULT_OK) { showNativeMessage("Audio selection cancelled."); return }
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            4101 -> {
                importAudio(uri)
                if (setRingtoneAfterImport && lastSavedUri != null) {
                    setRingtoneAfterImport = false
                    setSystemSound(lastSavedUri!!, RingtoneManager.TYPE_RINGTONE)
                }
            }
            4102 -> {
                pendingContactUri = uri
                if (checkSelfPermission(android.Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                    assignContactTone(uri)
                } else requestPermissions(arrayOf(android.Manifest.permission.WRITE_CONTACTS), 4103)
            }
        }
    }

    private fun importAudio(source: Uri) {
        var dest: Uri? = null
        try {
            val mimeType = contentResolver.getType(source) ?: "audio/mpeg"
            val originalName = android.provider.OpenableColumns.DISPLAY_NAME.let { column ->
                contentResolver.query(source, arrayOf(column), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Imported Audio"
            val safeName = originalName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80)
            val extension = safeName.substringAfterLast('.', "")
            val mimeExtension = android.webkit.MimeTypeMap.getSingleton()
                .getExtensionFromMimeType(mimeType)
                ?.takeIf { it.isNotBlank() }
                ?: "mp3"
            val finalName = if (extension.isNotBlank()) safeName else "${safeName}.${mimeExtension}"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${System.currentTimeMillis()}_${finalName}")
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Ringtones/Ringtone Studio")
                // Imported audio is not assigned a system role until the user chooses one.
                put(MediaStore.Audio.Media.IS_RINGTONE, 0)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, 0)
                put(MediaStore.Audio.Media.IS_ALARM, 0)
            }
            dest = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create audio file")
            val input = contentResolver.openInputStream(source)
                ?: throw IllegalStateException("Could not read selected audio")
            val output = contentResolver.openOutputStream(dest)
                ?: throw IllegalStateException("Could not write imported audio")
            input.use { sourceStream -> output.use { targetStream -> sourceStream.copyTo(targetStream) } }
            lastSavedUri = dest
            importedAudioName = originalName
            addToRotationPlaylist(dest)
            if (::editorFileLabel.isInitialized) editorFileLabel.text = "Selected: ${originalName} • Saved in Ringtones/Ringtone Studio"
            if (::editorActions.isInitialized) editorActions.visibility = android.view.View.VISIBLE
            showNativeMessage("Audio imported: ${originalName}. Preview it or choose where to set it.")
        } catch (e: Exception) {
            dest?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
            status.text = "Audio import failed: ${e.message ?: "unsupported audio file"}"
        }
    }

    private fun previewImportedAudio() {
        val uri = lastSavedUri
        if (uri == null) {
            status.text = "Choose an audio file first."
            return
        }
        try {
            stopImportedPreview()
            importedPlayer = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)
                setOnPreparedListener { player ->
                    player.start()
                    status.text = "Playing selected audio preview."
                }
                setOnCompletionListener { player ->
                    try { player.release() } catch (_: Exception) {}
                    if (importedPlayer === player) importedPlayer = null
                    status.text = "Audio preview finished."
                }
                setOnErrorListener { player, _, _ ->
                    try { player.reset(); player.release() } catch (_: Exception) {}
                    if (importedPlayer === player) importedPlayer = null
                    status.text = "Could not preview this audio format."
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            status.text = "Preview failed: ${e.message ?: "unsupported audio"}"
        }
    }

    private fun stopImportedPreview() {
        importedPlayer?.let { player ->
            try { if (player.isPlaying) player.stop() } catch (_: Exception) {}
            try { player.reset(); player.release() } catch (_: Exception) {}
        }
        importedPlayer = null
    }

    private fun assignContactTone(contactUri: Uri) {
        val toneUri = lastSavedUri
        if (toneUri == null) {
            status.text = "Choose or save an audio file before assigning a contact ringtone."
            return
        }
        try {
            val projection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME
            )
            val cursor = contentResolver.query(contactUri, projection, null, null, null)
                ?: throw IllegalStateException("Could not read the selected contact")
            cursor.use {
                if (!it.moveToFirst()) {
                    status.text = "The selected contact could not be found."
                    return
                }
                val contactId = it.getLong(it.getColumnIndexOrThrow(ContactsContract.Contacts._ID))
                val nameIndex = it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                val contactName = if (nameIndex >= 0) it.getString(nameIndex) else null
                val displayName = contactName?.takeIf { name -> name.isNotBlank() } ?: "selected contact"
                markAudioType(toneUri, RingtoneManager.TYPE_RINGTONE)
                val values = ContentValues().apply {
                    put(ContactsContract.Contacts.CUSTOM_RINGTONE, toneUri.toString())
                }
                val changed = contentResolver.update(
                    ContactsContract.Contacts.CONTENT_URI,
                    values,
                    "${ContactsContract.Contacts._ID}=?",
                    arrayOf(contactId.toString())
                )
                val group = pendingContactGroup
                if (changed > 0 && group != null) favorites.edit().putString("contact_group_${contactId}", group).apply()
                status.text = if (changed > 0) {
                    if (group == null) "Ringtone assigned to $displayName." else "$group ringtone assigned to $displayName."
                } else {
                    "Could not assign a ringtone to $displayName. Check contact permissions and try again."
                }
            }
        } catch (e: SecurityException) {
            status.text = "Contacts permission is required to assign a contact ringtone."
        } catch (e: Exception) {
            status.text = "Contact ringtone failed: ${e.message ?: "please try again"}"
        } finally {
            pendingContactUri = null
            pendingContactGroup = null
        }
    }

    private fun addToRotationPlaylist(uri: Uri) {
        val existing = favorites.getString("rotation_playlist", "").orEmpty()
            .split("\\n").filter { it.isNotBlank() }
        val updated = (existing + uri.toString()).distinct().takeLast(100)
        favorites.edit().putString("rotation_playlist", updated.joinToString("\\n")).apply()
        showNativeMessage("Added to Random / Sequential playlist (${updated.size} imported tones).")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 4104) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                continuePendingCallRotation()
            } else {
                favorites.edit().remove("pending_call_rotation_mode").apply()
                showNativeMessage("Phone state permission was denied. Automatic rotation remains off.")
            }
            return
        }
        if (requestCode == 4103) {
            val contactUri = pendingContactUri
            pendingContactUri = null
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && contactUri != null) {
                assignContactTone(contactUri)
            } else {
                status.text = "Contacts permission was denied. No contact ringtone was changed."
            }
        }
        if (requestCode == 4105) {
            val group = pendingGroupApply
            pendingGroupApply = null
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED } && group != null) {
                applyGroupRingtoneToContacts(group)
            } else {
                showNativeMessage("Contacts permission was denied. No group ringtone was changed.")
            }
        }
    }

    private fun markAudioType(uri: Uri, type: Int) {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.IS_RINGTONE, if (type == RingtoneManager.TYPE_RINGTONE) 1 else 0)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, if (type == RingtoneManager.TYPE_NOTIFICATION) 1 else 0)
            put(MediaStore.Audio.Media.IS_ALARM, if (type == RingtoneManager.TYPE_ALARM) 1 else 0)
        }
        contentResolver.update(uri, values, null, null)
    }

    private fun setSystemSound(uri: Uri, type: Int) {
        if (!Settings.System.canWrite(this)) {
            pendingSetUri = uri
            pendingRingtoneType = type
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            status.text = "Allow Modify system settings, then return to Ringtone Studio."
            return
        }
        try {
            markAudioType(uri, type)
            RingtoneManager.setActualDefaultRingtoneUri(this, type, uri)
            status.text = "System sound updated successfully."
        } catch (e: Exception) {
            status.text = "Could not set system sound: ${e.message}"
        }
    }

    private fun saveTone(tone: Tone, setAsDefault: Boolean) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "${tone.title}.wav")
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Ringtones/Ringtone Studio")
                    put(MediaStore.Audio.Media.IS_RINGTONE, if (pendingRingtoneType == RingtoneManager.TYPE_RINGTONE) 1 else 0)
                    put(MediaStore.Audio.Media.IS_NOTIFICATION, if (pendingRingtoneType == RingtoneManager.TYPE_NOTIFICATION) 1 else 0)
                    put(MediaStore.Audio.Media.IS_ALARM, if (pendingRingtoneType == RingtoneManager.TYPE_ALARM) 1 else 0)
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
            lastSavedUri = uri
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
        selectedTone = tone
        pendingRingtoneType = RingtoneManager.TYPE_RINGTONE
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
            markAudioType(uri, pendingRingtoneType)
            RingtoneManager.setActualDefaultRingtoneUri(this, pendingRingtoneType, uri)
            status.text = "System sound successfully set."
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
                    markAudioType(uri, pendingRingtoneType)
                    RingtoneManager.setActualDefaultRingtoneUri(this, pendingRingtoneType, uri)
                    status.text = "System sound successfully set."
                } catch (_: Exception) {
                    status.text = "The phone did not allow this ringtone change."
                }
            }
        }
        continuePendingCallRotation()
        reapplySavedGroupRingtones()
    }

    override fun onStop() {
        // Stop all in-app audio previews whenever the app leaves the foreground,
        // including when the user swipes Ringtone Studio away from Recents.
        stopImportedPreview()
        audioTrack?.let { player ->
            try { player.pause() } catch (_: Exception) {}
            try { player.flush() } catch (_: Exception) {}
            try { player.stop() } catch (_: Exception) {}
            try { player.release() } catch (_: Exception) {}
        }
        audioTrack = null
        super.onStop()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) webView.destroy()
        audioTrack?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        audioTrack = null
        stopImportedPreview()
        super.onDestroy()
    }
}