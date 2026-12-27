package dev.asiman.cam

import android.Manifest
import android.app.AlertDialog
import android.content.ContentValues
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var view: ImageView
    private val io = Executors.newSingleThreadExecutor()
    private val saver = Executors.newSingleThreadExecutor()
    private var capture: ImageCapture? = null
    private var camera: Camera? = null
    @Volatile private var lut: Lut? = null
    @Volatile private var strength = 1f
    @Volatile private var compare = false
    @Volatile private var aspect = 0
    private var front = false
    private var flash = false
    private val ratios = listOf("3:4" to 3f / 4f, "1:1" to 1f, "16:9" to 9f / 16f)
    private val dir by lazy { File(filesDir, "luts").apply { mkdirs() } }
    private val prefs by lazy { getPreferences(MODE_PRIVATE) }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() else toast("Нужен доступ к камере") }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::import) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        view = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); fitsSystemWindows = true }
        root.addView(row(
            button("Flash off") { b -> flash = !flash; capture?.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF; b.text = if (flash) "Flash on" else "Flash off" },
            button("3:4") { b -> aspect = (aspect + 1) % 3; b.text = ratios[aspect].first },
            button("EV") { exposure() },
            button("ABOUT") { about() }))
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(SeekBar(this).apply {
            max = 100; progress = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { strength = p / 100f }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        val hold = button("До/После") {}
        hold.setOnTouchListener { _, e -> compare = e.action != MotionEvent.ACTION_UP && e.action != MotionEvent.ACTION_CANCEL; true }
        root.addView(row(button("LUT") { menu() }, button("◉") { shoot() }, button("⟲") { front = !front; start() }, hold))
        setContentView(root)
        select(prefs.getString("lut", "") ?: "")
        permission.launch(Manifest.permission.CAMERA)
    }

    private fun row(vararg v: Button) = LinearLayout(this).apply {
        setPadding(12, 12, 12, 12)
        v.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(6, 0, 6, 0) }) }
    }

    private fun button(t: String, onClick: (Button) -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setTextColor(Color.WHITE); stateListAnimator = null
        background = GradientDrawable().apply { setColor(0x26FFFFFF); setStroke(2, 0x55FFFFFF); cornerRadius = 60f }
        setOnClickListener { onClick(this) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun start() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val analysis = ImageAnalysis.Builder().setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
            analysis.setAnalyzer(io) { img ->
                val b = process(img, preview = true)
                runOnUiThread { view.setImageBitmap(b) }
            }
            capture = ImageCapture.Builder().setFlashMode(if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF).build()
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, analysis, capture)
            } catch (e: Exception) { toast("Камера недоступна: ${e.message}") }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun process(img: ImageProxy, preview: Boolean): Bitmap {
        val rot = img.imageInfo.rotationDegrees.toFloat()
        val src = img.toBitmap(); img.close()
        val m = Matrix().apply { postRotate(rot); if (front) postScale(-1f, 1f) }
        var b = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        val r = ratios[aspect].second
        val w = minOf(b.width, (b.height * r).toInt()); val h = minOf(b.height, (w / r).toInt())
        b = Bitmap.createBitmap(b, (b.width - w) / 2, (b.height - h) / 2, w, h)
        val l = lut
        return if (l == null || (preview && compare)) b else l.apply(b, strength)
    }

    private fun shoot() {
        capture?.takePicture(saver, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val msg = try { save(process(image, preview = false)); "Сохранено" } catch (e: Throwable) { "Ошибка: ${e.message}" }
                runOnUiThread { toast(msg) }
            }
            override fun onError(e: ImageCaptureException) { runOnUiThread { toast("Ошибка съёмки: ${e.message}") } }
        })
    }

    private fun save(b: Bitmap) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "AC_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/KudryashkaCam")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("нет доступа к галерее")
        contentResolver.openOutputStream(uri)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 97, it) }
    }

    private fun exposure() {
        val c = camera ?: return
        val range = c.cameraInfo.exposureState.exposureCompensationRange
        if (range.upper == range.lower) return toast("EV не поддерживается")
        val values = (range.lower..range.upper).toList()
        AlertDialog.Builder(this).setTitle("Экспозиция (шаги)")
            .setItems(values.map { it.toString() }.toTypedArray()) { _, i -> c.cameraControl.setExposureCompensationIndex(values[i]) }.show()
    }

    private fun load(f: File) = if (f.name.endsWith(".png", true))
        Lut.hald(BitmapFactory.decodeFile(f.path) ?: error("PNG повреждён")) else Lut.cube(f.readText())

    private fun select(name: String) {
        lut = try { Lut.builtIn[name] ?: File(dir, name).takeIf { name.isNotEmpty() && it.isFile }?.let(::load) } catch (e: Exception) { toast("${e.message}"); null }
        prefs.edit().putString("lut", name).apply()
    }

    private fun menu() {
        val own = dir.list()?.sorted() ?: emptyList()
        val names = listOf("Без LUT") + Lut.builtIn.keys + own
        val d = AlertDialog.Builder(this).setTitle("LUT (долгое нажатие: удалить свой)")
            .setItems(names.toTypedArray()) { _, i -> select(if (i == 0) "" else names[i]) }
            .setPositiveButton("Импорт") { _, _ -> picker.launch(arrayOf("*/*")) }.create()
        d.show()
        d.listView.setOnItemLongClickListener { _, _, i, _ ->
            if (names[i] in own) { File(dir, names[i]).delete(); select(""); d.dismiss(); toast("Удалено") }
            true
        }
    }

    private fun import(uri: Uri) {
        try {
            var name = "lut"
            contentResolver.query(uri, null, null, null, null)?.use { if (it.moveToFirst()) name = it.getString(it.getColumnIndexOrThrow("_display_name")) }
            require(name.endsWith(".cube", true) || name.endsWith(".png", true)) { "Нужен файл .cube или .png" }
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
