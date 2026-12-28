package com.asiman.kudryashkacam.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.asiman.kudryashkacam.AppViewModel
import com.asiman.kudryashkacam.data.GalleryItem
import com.asiman.kudryashkacam.data.GalleryType
import com.asiman.kudryashkacam.ui.components.GlassIconButton
import com.asiman.kudryashkacam.ui.components.InfoNote
import com.asiman.kudryashkacam.ui.components.ProvideGlass
import com.asiman.kudryashkacam.ui.theme.KudBlack
import com.asiman.kudryashkacam.ui.theme.KudDanger
import com.asiman.kudryashkacam.ui.theme.KudGold
import com.asiman.kudryashkacam.ui.theme.KudMuted
import com.asiman.kudryashkacam.ui.theme.KudPanel
import com.asiman.kudryashkacam.ui.theme.KudText
import java.util.Locale

@Composable
fun GalleryScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenItem: (GalleryItem) -> Unit
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val gallery by vm.gallery.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<GalleryItem?>(null) }

    LaunchedEffect(Unit) { vm.refreshGallery() }
    BackHandler(onBack = onBack)

    ProvideGlass(settings.glassStyle) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KudBlack)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassIconButton(
                        icon = Icons.Rounded.ArrowBack,
                        contentDescription = "Назад",
                        onClick = onBack,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Галерея", color = KudText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "KudryashkaCam · ${gallery.size} ${pluralItems(gallery.size)}",
                            color = KudMuted,
                            fontSize = 11.sp
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Обновить",
                        onClick = { vm.refreshGallery() },
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                }

                if (gallery.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = KudGold.copy(alpha = 0.8f),
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(Modifier.size(14.dp))
                        Text("Пока пусто", color = KudText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Снимки, LIVE-фото и видео появятся здесь после съёмки. Файлы лежат в Pictures/KudryashkaCam и Movies/KudryashkaCam.",
                            color = KudMuted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(gallery, key = { it.uri.toString() + it.id }) { item ->
                            GalleryCell(
                                item = item,
                                onClick = { onOpenItem(item) },
                                onLongClick = { deleteTarget = item }
                            )
                        }
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp).navigationBarsPadding())
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InfoNote("Долгое нажатие по кадру — удалить. Нажмите на кадр, чтобы открыть просмотр, AI-улучшение и «До/После».")
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = KudPanel,
            title = { Text("Удалить файл?", color = KudText) },
            text = {
                Text(
                    "Будет удалён «${target.displayName}»${if (target.isLive) " вместе со скрытым motion-фрагментом LIVE" else ""}. Это действие нельзя отменить.",
                    color = KudMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteGalleryItem(target)
                    if (vm.lastShot.value?.uri == target.uri) {
                        // ViewModel refreshes lastShot after deletion.
                    }
                    deleteTarget = null
                }) {
                    Text("Удалить", color = KudDanger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Отмена", color = KudText)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryCell(
    item: GalleryItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF14151A))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        if (item.type == GalleryType.IMAGE) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AsyncImage(
                model = item.uri,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(Color.Black.copy(alpha = 0.48f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Movie, contentDescription = "Видео", tint = KudText, modifier = Modifier.size(20.dp))
            }
        }

        if (item.type == GalleryType.VIDEO) {
            Text(
                text = formatDuration(item.durationMs),
                color = KudText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        if (item.isLive) {
            Text(
                text = "LIVE",
                color = KudGold,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        if (item.displayName.contains("_AI_")) {
            Text(
                text = "AI",
                color = Color.Black,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(KudGold, RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
        if (item.width <= 0 && item.height <= 0 && item.type == GalleryType.IMAGE) {
            Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = KudMuted, modifier = Modifier.size(18.dp).align(Alignment.BottomStart).padding(3.dp))
        }
    }
}

private fun pluralItems(n: Int): String {
    val mod10 = n % 10
    val mod100 = n % 100
    return when {
        mod10 == 1 && mod100 != 11 -> "файл"
        mod10 in 2..4 && mod100 !in 12..14 -> "файла"
        else -> "файлов"
    }
}

internal fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
}
