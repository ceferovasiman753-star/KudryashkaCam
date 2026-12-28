package com.asiman.kudryashkacam

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.asiman.kudryashkacam.camera.CameraEngine
import com.asiman.kudryashkacam.data.GalleryItem
import com.asiman.kudryashkacam.gl.GlCameraPreview
import com.asiman.kudryashkacam.ui.CameraScreen
import com.asiman.kudryashkacam.ui.GalleryScreen
import com.asiman.kudryashkacam.ui.ViewerScreen
import com.asiman.kudryashkacam.ui.components.AccentButton
import com.asiman.kudryashkacam.ui.components.GhostButton
import com.asiman.kudryashkacam.ui.components.GlassPanel
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.ProvideGlass
import com.asiman.kudryashkacam.ui.theme.KudBlack
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudText
import com.asiman.kudryashkacam.ui.theme.KudryashkaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KudryashkaTheme {
                KudryashkaRoot()
            }
        }
    }
}

private const val SCREEN_CAMERA = "camera"
private const val SCREEN_GALLERY = "gallery"
private const val SCREEN_VIEWER = "viewer"

@Composable
private fun KudryashkaRoot() {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val vm: AppViewModel = viewModel()

    val settings by vm.settings.collectAsStateWithLifecycle()
    val gallery by vm.gallery.collectAsStateWithLifecycle()

    var screen by rememberSaveable { mutableStateOf(SCREEN_CAMERA) }
    var viewerUri by rememberSaveable { mutableStateOf<String?>(null) }

    // Toast collector for ViewModel messages.
    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    // Permissions: camera is required for the camera screen; audio and media are requested together.
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var askedOnce by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        askedOnce = true
        hasCamera = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    val mediaPermissions: Array<String> = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val allPermissions = remember {
        arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            *mediaPermissions
        )
    }

    // Refresh gallery and presets on first composition.
    LaunchedEffect(Unit) {
        vm.refreshGallery()
        vm.refreshLuts()
    }

    // The engine lives while the camera screen is on screen.
    if (!hasCamera) {
        PermissionGate(
            askedOnce = askedOnce,
            onRequest = { permissionLauncher.launch(allPermissions) },
            onOpenGallery = {
                screen = SCREEN_GALLERY
            },
            onOpenSettings = {
                runCatching {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(intent)
                }
            }
        )
        // The gallery is still reachable without the camera permission.
        if (screen == SCREEN_GALLERY || (screen == SCREEN_VIEWER && viewerUri != null)) {
            ProvideGlass(settings.glassStyle) {
                Box(Modifier.fillMaxSize().background(KudBlack)) {
                    if (screen == SCREEN_GALLERY) {
                        GalleryScreen(
                            vm = vm,
                            onBack = { screen = SCREEN_CAMERA },
                            onOpenItem = { item ->
                                viewerUri = item.uri.toString()
                                screen = SCREEN_VIEWER
                            }
                        )
                    } else {
                        val item = gallery.firstOrNull { it.uri.toString() == viewerUri }
                        if (item == null) {
                            LaunchedEffect(Unit) { screen = SCREEN_GALLERY }
                        } else {
                            ViewerScreen(
                                vm = vm,
                                item = item,
                                onBack = {
                                    viewerUri = null
                                    screen = SCREEN_GALLERY
                                }
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // Camera engine: create once per composition; release on dispose.
    val engine = remember {
        CameraEngine(
            context = activity.applicationContext,
            lifecycleOwner = lifecycleOwner,
            glPreview = GlCameraPreview(activity.applicationContext)
        )
    }
    DisposableEffect(engine) {
        onDispose { engine.release() }
    }

    val currentViewerItem: GalleryItem? = remember(viewerUri, gallery) {
        viewerUri?.let { uri -> gallery.firstOrNull { it.uri.toString() == uri } }
    }

    // System back navigation.
    BackHandler(enabled = screen == SCREEN_GALLERY || screen == SCREEN_VIEWER) {
        when (screen) {
            SCREEN_VIEWER -> {
                viewerUri = null
                screen = SCREEN_GALLERY
            }
            SCREEN_GALLERY -> {
                screen = SCREEN_CAMERA
                vm.refreshGallery()
            }
        }
    }

    when (screen) {
        SCREEN_CAMERA -> {
            val requestedOnce = rememberSaveable { mutableStateOf(false) }
            // Ask for the full permission set on first launch (camera + mic + media).
            LaunchedEffect(Unit) {
                if (!requestedOnce.value) {
                    requestedOnce.value = true
                    val audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (!audioGranted) {
                        permissionLauncher.launch(allPermissions)
                    }
                }
            }
            CameraScreen(
                vm = vm,
                engine = engine,
                onOpenGallery = {
                    screen = SCREEN_GALLERY
                    vm.refreshGallery()
                },
                onOpenItem = { item ->
                    viewerUri = item.uri.toString()
                    screen = SCREEN_VIEWER
                }
            )
        }
        SCREEN_GALLERY -> {
            ProvideGlass(settings.glassStyle) {
                Box(Modifier.fillMaxSize().background(KudBlack)) {
                    GalleryScreen(
                        vm = vm,
                        onBack = {
                            screen = SCREEN_CAMERA
                            vm.refreshGallery()
                        },
                        onOpenItem = { item ->
                            viewerUri = item.uri.toString()
                            screen = SCREEN_VIEWER
                        }
                    )
                }
            }
        }
        SCREEN_VIEWER -> {
            val item = currentViewerItem
            if (item == null) {
                LaunchedEffect(viewerUri) {
                    // Gallery may still be loading; try a refresh once, then return.
                    vm.refreshGallery()
                }
                Box(Modifier.fillMaxSize().background(KudBlack), contentAlignment = Alignment.Center) {
                    Text("Загрузка…", color = KudMuted, fontSize = 13.sp)
                }
            } else {
                ViewerScreen(
                    vm = vm,
                    item = item,
                    onBack = {
                        viewerUri = null
                        screen = SCREEN_GALLERY
                        vm.refreshGallery()
                    }
                )
            }
        }
    }
}

@Composable
private fun PermissionGate(
    askedOnce: Boolean,
    onRequest: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    ProvideGlass(com.asiman.kudryashkacam.data.GlassStyle.SOFT) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KudBlack)
                .statusBarsPadding()
                .padding(22.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassPanel(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Rounded.PhotoCamera,
                        contentDescription = null,
                        tint = KudGold,
                        modifier = Modifier.size(46.dp)
                    )
                    Text(
                        "KudryashkaCam",
                        color = KudText,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Для съёмки нужен доступ к камере. Микрофон нужен для звука в LIVE и видео, доступ к медиа — для галереи.",
                        color = KudMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                    AccentButton(
                        text = "Разрешить камеру и микрофон",
                        icon = Icons.Rounded.PhotoCamera,
                        onClick = onRequest,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (askedOnce) {
                        InfoNote(
                            "Если система больше не показывает окно разрешения, откройте настройки приложения и включите «Камера» вручную.",
                            color = KudMuted
                        )
                        GhostButton(
                            text = "Открыть настройки приложения",
                            icon = Icons.Rounded.Settings,
                            onClick = onOpenSettings,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    GhostButton(
                        text = "Открыть галерею",
                        icon = Icons.Rounded.PhotoLibrary,
                        onClick = onOpenGallery,
                        modifier = Modifier.fillMaxWidth()
                    )
                    InfoNote("Приложение не содержит рекламы и аналитики. Все снимки сохраняются локально на устройстве.")
                }
            }
        }
    }
}
