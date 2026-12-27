package dev.asiman.cam

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.media3.effect.Media3Effect
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.media3.effect.SingleColorLut
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val yellow = 0xFFFFD60A.toInt()
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val main by lazy { ContextCompat.getMainExecutor(this) }
    private val dir by lazy { File(filesDir, "luts").apply { mkdirs() } }
    private val prefs by lazy { getPreferences(MODE_PRIVATE) }
    private lateinit var preview: PreviewView
    private lateinit var shutter: View
    private lateinit var thumb: ImageView
    private lateinit var panel: LinearLayout
    private lateinit var grid: View
    private var camera: Camera? = null
    private var capture: ImageCapture? = null
    private var video: VideoCapture<Recorder>? = null
    private var effect: Media3Effect? = null
    private var rec: Recording? = null
    private var liveName: String? = null
    private var generation = 0
    private var lut: Lut? = null
    private var strength = 0.5f
    private var videoMode = false
    private var live = false
    private var front = false
    private var flash = false
    private var max = true
    private var aspect = 0
    private var timer = 0
    private var vq = 0
    private var last: Uri? = null
    private val qualities = listOf("FHD" to Quality.FHD, "4K" to Quality.UHD, "HD" to Quality.HD)

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { bind() }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::import) }
    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FIT_CENTER }
        root.addView(preview)
        grid = object : View(this) {
            override fun onDraw(c: Canvas) {
                val p = Paint().apply { color = 0x66FFFFFF; strokeWidth = 2f }
                for (i in 1..2) { c.drawLine(width * i / 3f, 0f, width * i / 3f, height.toFloat(), p); c.drawLine(0f, height * i / 3f, width.toFloat(), height * i / 3f, p) }
            }
        }.apply { visibility = View.GONE }
        root.addView(grid)

        val top = row(pill("⚙ Настройки") { panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE }, pill("LUT") { menu() })
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(36) })
        panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; background = glass(0xCC111111.toInt()); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        fillPanel()
        root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(92); leftMargin = dp(10); rightMargin = dp(10) })

        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bottom.addView(SeekBar(this).apply {
            max = 100; progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) { strength = s.progress / 100f; applyLut() }
            })
        })
        val photoTab = pill("ФОТО") {}
        val videoTab = pill("ВИДЕО") {}
        fun tabs() { photoTab.setTextColor(if (videoMode) Color.WHITE else yellow); videoTab.setTextColor(if (videoMode) yellow else Color.WHITE) }
        photoTab.setOnClickListener { if (videoMode && rec == null) { videoMode = false; tabs(); bind() } }
        videoTab.setOnClickListener { if (!videoMode) { videoMode = true; tabs(); bind() } }
        tabs()
        bottom.addView(row(photoTab, videoTab))
        thumb = ImageView(this).apply {
            background = glass(0x33FFFFFF); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
            setOnClickListener { last?.let { startActivity(Intent(Intent.ACTION_VIEW, it).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }
        }
        shutter = View(this).apply { setOnClickListener { onShutter() } }
        paintShutter(false)
        val flip = pill("⟲") { if (!videoMode || rec == null) { front = !front; bind() } }
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(24)) }
        controls.addView(thumb, LinearLayout.LayoutParams(dp(56), dp(56)))
        controls.addView(shutter, LinearLayout.LayoutParams(dp(78), dp(78)).apply { marginStart = dp(56); marginEnd = dp(56) })
        controls.addView(flip, LinearLayout.LayoutParams(dp(56), dp(56)))
        bottom.addView(controls)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        select(prefs.getString("lut", "") ?: "")
        permission.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun glass(fill: Int) = GradientDrawable().apply { setColor(fill); setStroke(dp(1), 0x55FFFFFF); cornerRadius = dp(22).toFloat() }
    private fun pill(t: String, f: (Button) -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setTextColor(Color.WHITE); stateListAnimator = null; background = glass(0x33FFFFFF)
        setOnClickListener { f(this) }
    }
    private fun row(vararg v: View) = LinearLayout(this).apply {
        v.forEach { addView(it, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) }) }
    }
    private fun paintShutter(recording: Boolean) {
        shutter.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(if (videoMode) 0xFFFF3B30.toInt() else Color.WHITE)
            setStroke(dp(if (recording) 20 else 5), 0x99888888.toInt())
        }
    }

    private fun fillPanel() {
        fun on(b: Boolean) = if (b) "вкл" else "выкл"
        panel.removeAllViews()
        fun tile(t: String, active: Boolean, f: () -> Unit) = pill(t) { f(); fillPanel() }.apply { if (active) setTextColor(yellow) }
        panel.addView(row(
            tile("Вспышка ${on(flash)}", flash) { flash = !flash; capture?.flashMode = if (flash) 1 else 2 },
            tile("LIVE ${on(live)}", live) { if (rec == null || !videoMode) { live = !live; bind() } }))
        panel.addView(row(
            tile("Кадр ${listOf("3:4", "1:1", "16:9")[aspect]}", false) { if (rec == null || !videoMode) { aspect = (aspect + 1) % 3; bind() } },
            tile("Фото: ${if (max) "макс." else "быстро"}", max) { max = !max; bind() }))
        panel.addView(row(
            tile("Видео ${qualities[vq].first}", false) { if (rec == null || !videoMode) { vq = (vq + 1) % 3; bind() } },
            tile("Таймер $timer с", timer > 0) { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } }))
        panel.addView(row(
            tile("Сетка ${on(grid.visibility == View.VISIBLE)}", grid.visibility == View.VISIBLE) { grid.visibility = if (grid.visibility == View.VISIBLE) View.GONE else View.VISIBLE },
            pill("Экспозиция") { exposure() }))
        val hold = pill("До/После (держи)") {}
        hold.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) effect?.setEffects(emptyList())
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) applyLut()
            true
        }
        panel.addView(row(hold, pill("ABOUT") { about() }))
    }

    private fun bind() {
        if (!granted(Manifest.permission.CAMERA)) return toast("Нужен доступ к камере")
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            generation++
            rec?.stop(); rec = null; liveName = null
            provider.unbindAll()
            effect?.close(); effect = null
            val ratio = if (aspect == 2) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            val p = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build()).build()
            p.setSurfaceProvider(preview.surfaceProvider)
            val size = ResolutionSelector.Builder().setAspectRatioStrategy(ratio)
            if (max) size.setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            val group = UseCaseGroup.Builder().addUseCase(p)
                .setViewPort(ViewPort.Builder(listOf(Rational(3, 4), Rational(1, 1), Rational(9, 16))[aspect], Surface.ROTATION_0).build())
            capture = null; video = null
            if (!videoMode) capture = ImageCapture.Builder().setResolutionSelector(size.build()).setJpegQuality(100)
                .setCaptureMode(if (max) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY else ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setFlashMode(if (flash) 1 else 2).build().also { group.addUseCase(it) }
            if (videoMode || live) {
                val q = qualities[vq].second
                val recorder = Recorder.Builder().setQualitySelector(QualitySelector.from(q, FallbackStrategy.higherQualityOrLowerThan(q))).build()
                video = VideoCapture.withOutput(recorder).also { group.addUseCase(it) }
            }
            val targets = if (video != null) CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE else CameraEffect.PREVIEW
            effect = Media3Effect(this, targets, main) { toast("Ошибка LUT: ${it.message}") }.also { group.addEffect(it) }
            applyLut()
            try {
                camera = provider.bindToLifecycle(this, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, group.build())
                paintShutter(false)
                if (live && !videoMode) ui.postDelayed({ startLive() }, 700)
            } catch (e: Exception) { toast("Режим не поддерживается: ${e.message}") }
        }, main)
    }

    private fun applyLut() {
        val l = lut
        if (l == null || strength == 0f) { effect?.setEffects(emptyList()); return }
        val n = 33
        val px = IntArray(n * n * n) { Color.rgb(it % n * 255 / 32, it / n % n * 255 / 32, it / n / n * 255 / 32) }
        l.apply(Bitmap.createBitmap(px, n, n * n, Bitmap.Config.ARGB_8888), strength).getPixels(px, 0, n, 0, 0, n, n * n)
        val cube = Array(n) { r -> Array(n) { g -> IntArray(n) { b -> px[r + g * n + b * n * n] } } }
        effect?.setEffects(listOf(SingleColorLut.createFromCube(cube)))
    }

    private fun values(name: String, mime: String) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/KudryashkaCam")
    }

    private fun onShutter() {
        if (videoMode) { if (rec != null) { rec?.stop() } else startVideo(); return }
        if (timer > 0) toast("$timer с…")
        ui.postDelayed({ shoot() }, timer * 1000L)
    }

    private fun shoot() {
        val c = capture ?: return
        val name = "KC_${System.currentTimeMillis()}"
        if (live && rec != null && liveName == null) { liveName = name; val g = generation; ui.postDelayed({ if (g == generation) rec?.stop() }, 1500) }
        val options = ImageCapture.OutputFileOptions.Builder(contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values("$name.jpg", "image/jpeg")).build()
        val l = lut; val s = strength
        shutter.alpha = 0.4f
        c.takePicture(options, worker, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                val uri = r.savedUri ?: return
                var msg = "Сохранено"
                if (l != null && s > 0f) try {
                    val src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
                    val out = l.apply(src, s)
                    contentResolver.openOutputStream(uri, "wt")!!.use { out.compress(Bitmap.CompressFormat.JPEG, 98, it) }
                } catch (e: Throwable) { msg = "Сохранено без LUT: ${e.message}" }
                ui.post { done(uri, msg) }
            }
            override fun onError(e: ImageCaptureException) { ui.post { shutter.alpha = 1f; toast("Ошибка: ${e.message}") } }
        })
    }

    private fun done(uri: Uri, msg: String) {
        shutter.alpha = 1f; last = uri; toast(msg)
        try { thumb.setImageBitmap(contentResolver.loadThumbnail(uri, android.util.Size(200, 200), null)) } catch (e: Exception) {}
    }

    private fun startVideo() {
        val v = video ?: return
        val out = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values("KC_${System.currentTimeMillis()}.mp4", "video/mp4")).build()
        var pending = v.output.prepareRecording(this, out)
        if (granted(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        rec = pending.start(main) { e ->
            if (e is VideoRecordEvent.Finalize) {
                rec = null; paintShutter(false)
                if (e.outputResults.outputUri != Uri.EMPTY) done(e.outputResults.outputUri, "Видео сохранено")
            }
        }
        paintShutter(true)
    }

    private fun startLive() {
        val v = video ?: return
        if (!live || videoMode || rec != null || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val g = generation
        val file = File(cacheDir, "live_${System.currentTimeMillis()}.mp4")
        var pending = v.output.prepareRecording(this, FileOutputOptions.Builder(file).build())
        if (granted(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        val started = pending.start(main) { e ->
            if (e is VideoRecordEvent.Finalize) {
                val name = if (g == generation) liveName else null
                if (g == generation) { rec = null; liveName = null }
                if (name != null && file.length() > 0) worker.execute {
                    contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values("${name}_LIVE.mp4", "video/mp4"))?.let { u ->
                        contentResolver.openOutputStream(u)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
                    }
                    file.delete()
                } else file.delete()
                if (g == generation) startLive()
            }
        }
        rec = started
        ui.postDelayed({ if (rec === started && liveName == null) started.stop() }, 6000)
    }

    override fun onResume() { super.onResume(); ui.postDelayed({ startLive() }, 1000) }

    private fun exposure() {
        val c = camera ?: return
        val r = c.cameraInfo.exposureState.exposureCompensationRange
        val list = (r.lower..r.upper).toList()
        AlertDialog.Builder(this).setTitle("Экспозиция").setItems(list.map { it.toString() }.toTypedArray()) { _, i -> c.cameraControl.setExposureCompensationIndex(list[i]) }.show()
    }

    private fun load(f: File) = if (f.name.endsWith(".png", true))
        Lut.hald(BitmapFactory.decodeFile(f.path) ?: error("PNG повреждён")) else Lut.cube(f.readText())

    private fun select(name: String) {
        lut = try { Lut.builtIn[name] ?: File(dir, name).takeIf { name.isNotEmpty() && it.isFile }?.let { load(it) } } catch (e: Exception) { toast("${e.message}"); null }
        prefs.edit().putString("lut", name).apply()
        applyLut()
    }

    private fun menu() {
        val own = dir.list()?.sorted() ?: emptyList()
        val names = listOf("Без LUT") + Lut.builtIn.keys + own
        val d = AlertDialog.Builder(this).setTitle("LUT (долгое нажатие: удалить свой)")
            .setItems(names.toTypedArray()) { _, i -> select(if (i == 0) "" else names[i]) }
            .setPositiveButton("Импорт") { _, _ -> picker.launch(arrayOf("*/*")) }.create()
        d.show()
        d.listView.setOnItemLongClickListener { _, _, i, _ ->
            if (names[i] in own) { File(dir, names[i]).delete(); select(""); d.dismiss() }
            true
        }
    }

    private fun import(uri: Uri) {
        try {
            var name = "lut"
            contentResolver.query(uri, null, null, null, null)?.use { if (it.moveToFirst()) name = it.getString(it.getColumnIndexOrThrow("_display_name")) }
            require(name.endsWith(".cube", true) || name.endsWith(".png", true)) { "Нужен .cube или .png" }
            val tmp = File(cacheDir, name.substringAfterLast('/'))
            contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            load(tmp)
            tmp.copyTo(File(dir, tmp.name), overwrite = true); tmp.delete()
            select(tmp.name)
        } catch (e: Exception) { toast("Не удалось импортировать: ${e.message}") }
    }

    private fun about() {
        val input = EditText(this).apply { hint = "Код" }
        AlertDialog.Builder(this).setTitle("ABOUT")
            .setMessage("Telegram: @asiman_dev\nКанал: @asiman_developer\nTikTok: @asiman.dev\nInstagram: @asiman.dev")
            .setView(input)
            .setPositiveButton("Открыть") { _, _ ->
                if (input.text.toString().trim().equals("for my girl", ignoreCase = true)) secret() else toast("Неверный код")
            }.setNegativeButton("Закрыть", null).show()
    }

    private fun secret() {
        val photo = ImageView(this).apply { adjustViewBounds = true; setImageBitmap(assets.open("girl.jpg").use { BitmapFactory.decodeStream(it) }) }
        AlertDialog.Builder(this).setTitle("For my girl ❤").setView(photo).show()
    }
}
