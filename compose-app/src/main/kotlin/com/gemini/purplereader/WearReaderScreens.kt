package com.gemini.purplereader

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun ResourcesScreen(
    ctrl: ReaderController,
    onOpenBook: (Models.BookItem) -> Unit,
    onDownloads: () -> Unit,
    onSources: () -> Unit,
    onImportTxt: () -> Unit,
    onBookmarks: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val shelf = ctrl.store.shelf()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("资源", fontWeight = FontWeight.Bold) }
            }
            item {
                FilledTonalButton(
                    onClick = onDownloads,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.DownloadDone, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("下载管理") },
                    secondaryLabel = { Text("音频与章节离线缓存") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onSources,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.Extension, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("书源管理") },
                    secondaryLabel = { Text("${ctrl.sourceManager.allSources().size} 个书源") },
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().wearItemTransform(this, spec),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalButton(
                        onClick = onImportTxt,
                        modifier = Modifier.weight(1f),
                        label = { Text("导入TXT", maxLines = 1) },
                    )
                    FilledTonalButton(
                        onClick = onBookmarks,
                        modifier = Modifier.weight(1f),
                        label = { Text("书签", maxLines = 1) },
                    )
                }
            }
            item {
                ListSubHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("我的书架 · ${shelf.size}") }
            }
            if (shelf.isEmpty()) {
                item {
                    Text(
                        "书架还是空的，去「发现」或「搜索」添加书籍",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().wearItemTransform(this, spec).padding(8.dp),
                    )
                }
            } else {
                shelf.forEach { bk ->
                    item {
                        FilledTonalButton(
                            onClick = { onOpenBook(bk) },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            icon = { CoverAvatar(bk.title, ctrl.coverBitmaps[bk.coverUrl], Modifier.size(32.dp)) },
                            label = { Text(bk.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            secondaryLabel = { Text(if (bk.isComic) "漫画" else "小说") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BookDetailScreen(
    ctrl: ReaderController,
    onRead: (Int) -> Unit,
    onCatalog: () -> Unit,
    onAudio: () -> Unit,
    onPickDownload: () -> Unit,
    onDownloads: () -> Unit,
) {
    val bk = ctrl.currentBook ?: return
    var inShelf by remember(bk) { mutableStateOf(ctrl.store.isOnShelf(bk)) }
    val cached = if (bk.isComic) ctrl.store.cachedComicChapterCount(bk.sourceId, bk.id)
    else ctrl.store.cachedChapterCount(bk.sourceId, bk.id)
    val unit = if (bk.isComic) "话" else "章"
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF261640), Color.Black),
                        radius = 360f,
                    )
                ),
        ) {
            item {
                Card(
                    onClick = { onRead(ctrl.chapterIdx) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF26193B)),
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverAvatar(
                            bk.title,
                            ctrl.coverBitmaps[bk.coverUrl],
                            Modifier
                                .size(46.dp, 60.dp)
                                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(10.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(bk.title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    Modifier
                                        .weight(1f, fill = false)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF422C63))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        ctrl.sourceName(bk.sourceId),
                                        fontSize = 9.5.sp,
                                        color = Color(0xFFEADFFF),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF282036))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("${ctrl.catalog.size}$unit", fontSize = 9.5.sp, color = Color(0xFFC9C0D8), maxLines = 1)
                                }
                            }
                            if (cached > 0) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xFF1D3A2F))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("已缓存 $cached $unit", fontSize = 9.5.sp, color = Color(0xFF9EE7C2), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = { onRead(ctrl.chapterIdx) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.MenuBook, null) },
                    label = {
                        Text(if (ctrl.chapterIdx > 0) "继续 · 第${ctrl.chapterIdx + 1}$unit" else "开始阅读")
                    },
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().wearItemTransform(this, spec),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            ctrl.store.toggleShelf(bk)
                            inShelf = ctrl.store.isOnShelf(bk)
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text(if (inShelf) "移出书架" else "加书架", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                    FilledTonalButton(
                        onClick = onCatalog,
                        modifier = Modifier.weight(1f),
                        label = { Text("目录", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                }
            }
            if (!bk.isComic) {
                item {
                    Row(
                        Modifier.fillMaxWidth().wearItemTransform(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onAudio,
                            modifier = Modifier.weight(1f),
                            label = { Text("听书", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        FilledTonalButton(
                            onClick = onPickDownload,
                            modifier = Modifier.weight(1f),
                            label = { Text("自选下载", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                }
            } else {
                item {
                    FilledTonalButton(
                        onClick = onPickDownload,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Download, null) },
                        label = { Text("自选话数下载") },
                    )
                }
            }
            item {
                OutlinedButton(
                    onClick = onDownloads,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = { Text("下载管理") },
                )
            }
            if (ctrl.currentIntro.isNotBlank()) {
                item {
                    TitleCard(
                        onClick = {},
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        title = { Text("简介", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary) },
                    ) {
                        Text(
                            ctrl.currentIntro,
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CatalogScreen(
    ctrl: ReaderController,
    onPickChapter: (Int) -> Unit,
) {
    val pageSize = 40
    val totalPages = ((ctrl.catalog.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    var page by remember { mutableIntStateOf((ctrl.chapterIdx / pageSize).coerceIn(0, totalPages - 1)) }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("目录 · ${page + 1}/$totalPages", fontWeight = FontWeight.Bold) }
            }
            val from = page * pageSize
            val to = (from + pageSize).coerceAtMost(ctrl.catalog.size)
            for (i in from until to) {
                val ch = ctrl.catalog[i]
                val current = i == ctrl.chapterIdx
                val bk = ctrl.currentBook
                val badge = ctrl.chapterProgressBadge(bk, ch)
                item {
                    if (current) {
                        Button(
                            onClick = { onPickChapter(i) },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            label = { Text(ch.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            secondaryLabel = badge?.let { { Text(it, maxLines = 1) } },
                        )
                    } else {
                        FilledTonalButton(
                            onClick = { onPickChapter(i) },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            label = { Text(ch.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            secondaryLabel = badge?.let { { Text(it, maxLines = 1) } },
                        )
                    }
                }
            }
            if (totalPages > 1) {
                item {
                    Row(
                        Modifier.fillMaxWidth().wearItemTransform(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(
                            onClick = { if (page > 0) page-- },
                            modifier = Modifier.weight(1f),
                            label = { Text("上一页", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        OutlinedButton(
                            onClick = { if (page + 1 < totalPages) page++ },
                            modifier = Modifier.weight(1f),
                            label = { Text("下一页", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun NovelReaderScreen(
    ctrl: ReaderController,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onCatalog: () -> Unit,
    onAudio: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var viewHeight by remember { mutableIntStateOf(0) }
    val bg = when (ctrl.themeIdx) {
        1 -> Color(0xFF141218)
        2 -> Color(0xFFF4EFE4)
        else -> Color.Black
    }
    val fg = if (ctrl.themeIdx == 2) Color(0xFF2B241D) else Color(0xFFEBE6F2)
    val muted = if (ctrl.themeIdx == 2) Color(0xFF6B5D4D) else Color(0xFF9F96AA)
    val bk = ctrl.currentBook
    val ch = ctrl.catalog.getOrNull(ctrl.chapterIdx)
    val chTitle = ch?.title ?: ""
    val hPad = if (ctrl.isRoundWatch) 22.dp else 14.dp
    val vTop = if (ctrl.isRoundWatch) 32.dp else 22.dp
    val vBot = if (ctrl.isRoundWatch) 40.dp else 22.dp
    val themes = listOf("纯黑", "暗灰", "护眼")

    LaunchedEffect(bk?.id, ch?.id, ctrl.chapterText) {
        if (ctrl.chapterText.isNotBlank()) {
            val saved = ctrl.getChapterScroll(bk, ch)
            if (saved > 0) {
                kotlinx.coroutines.delay(40)
                scrollState.scrollTo(saved.coerceIn(0, scrollState.maxValue))
            } else {
                scrollState.scrollTo(0)
            }
        } else {
            scrollState.scrollTo(0)
        }
    }

    LaunchedEffect(scrollState, bk?.id, ch?.id) {
        snapshotFlow { scrollState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && ctrl.chapterText.isNotBlank()) {
                ctrl.saveChapterReadProgress(bk, ch, scrollState.value, scrollState.maxValue)
            }
        }
    }

    DisposableEffect(bk?.id, ch?.id) {
        onDispose {
            if (ctrl.chapterText.isNotBlank()) {
                ctrl.saveChapterReadProgress(bk, ch, scrollState.value, scrollState.maxValue)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .onSizeChanged { viewHeight = it.height }
            .pointerInput(ctrl.tapToTurn, viewHeight, menuOpen) {
                detectTapGestures(
                    onLongPress = { menuOpen = !menuOpen },
                    onTap = { pos ->
                        if (ctrl.tapToTurn && !menuOpen && viewHeight > 0) {
                            val delta = (viewHeight * 0.82f).toInt()
                            val target = if (pos.y >= viewHeight * 0.45f) {
                                (scrollState.value + delta).coerceAtMost(scrollState.maxValue)
                            } else {
                                (scrollState.value - delta).coerceAtLeast(0)
                            }
                            scope.launch { scrollState.animateScrollTo(target) }
                        }
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = hPad, end = hPad, top = vTop, bottom = vBot),
        ) {
            Text(
                chTitle,
                color = fg,
                fontSize = (ctrl.fontSizeSp + 1).sp,
                fontWeight = FontWeight.Bold,
                lineHeight = ((ctrl.fontSizeSp + 1) * 1.3f).sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                ctrl.chapterText,
                color = fg,
                fontSize = ctrl.fontSizeSp.sp,
                lineHeight = (ctrl.fontSizeSp * ctrl.lineMult).sp,
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { if (ctrl.chapterIdx > 0) ctrl.openChapter(ctrl.chapterIdx - 1) {} },
                    modifier = Modifier.weight(1f),
                    label = { Text("上一章", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                )
                Button(
                    onClick = {
                        if (ctrl.chapterIdx + 1 < ctrl.catalog.size) {
                            ctrl.markChapterReadDone(bk, ch)
                            ctrl.openChapter(ctrl.chapterIdx + 1) {}
                        }
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("下一章", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                )
            }
            Text(
                "长按屏幕打开菜单 · ${ctrl.chapterIdx + 1}/${ctrl.catalog.size}",
                color = muted,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp),
            )
        }

        // Top fading edge so scrolled text softens cleanly beneath TimeText
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (ctrl.isRoundWatch) 36.dp else 28.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(bg, bg.copy(alpha = 0.85f), Color.Transparent),
                    )
                ),
        )

        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .pointerInput(Unit) { detectTapGestures(onTap = { menuOpen = false }) }
                    .padding(if (ctrl.isRoundWatch) 24.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(chTitle, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { ctrl.updateFontSize(ctrl.fontSizeSp - 1) },
                            modifier = Modifier.weight(1f),
                            label = { Text("A-", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        Text(
                            "${ctrl.fontSizeSp}sp",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        FilledTonalButton(
                            onClick = { ctrl.updateFontSize(ctrl.fontSizeSp + 1) },
                            modifier = Modifier.weight(1f),
                            label = { Text("A+", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                    SegmentedToggleGroup(
                        options = themes,
                        selectedIndex = ctrl.themeIdx.coerceIn(0, themes.lastIndex),
                        onSelect = { ctrl.updateTheme(it) },
                        height = 38.dp,
                    )
                    OutlinedButton(
                        onClick = { ctrl.toggleTapToTurn(!ctrl.tapToTurn) },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                "轻点翻页：${if (ctrl.tapToTurn) "开" else "关"}",
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = onBack, modifier = Modifier.weight(1f), label = { Text("返回", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) })
                        FilledTonalButton(onClick = onHome, modifier = Modifier.weight(1f), label = { Text("首页", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { menuOpen = false; onCatalog() }, modifier = Modifier.weight(1f), label = { Text("目录", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) })
                        Button(onClick = { menuOpen = false; onAudio() }, modifier = Modifier.weight(1f), label = { Text("听书", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) })
                    }
                    OutlinedButton(
                        onClick = {
                            ctrl.currentBook?.let { ctrl.store.addBookmark(it, ctrl.chapterIdx, chTitle) }
                            ctrl.toast("已加书签")
                            menuOpen = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("添加书签") },
                    )
                }
            }
        }
    }
}

@Composable
fun ComicReaderScreen(
    ctrl: ReaderController,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onCatalog: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val scrollState = rememberScrollState()
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        if (nextScale > 1.01f) {
            val maxX = (boxSize.width * (nextScale - 1f)) / 2f
            val maxY = (boxSize.height * (nextScale - 1f)) / 2f
            val nextX = (offset.x + panChange.x).coerceIn(-maxX, maxX)
            var nextY = offset.y
            var remY = panChange.y
            if (remY != 0f) {
                // First pull any edge overhang back toward center
                if (remY < 0f && nextY > 0f) {
                    val used = maxOf(remY, -nextY)
                    nextY += used
                    remY -= used
                } else if (remY > 0f && nextY < 0f) {
                    val used = minOf(remY, -nextY)
                    nextY += used
                    remY -= used
                }
                // Then scroll the real chapter list smoothly from top to bottom
                if (remY != 0f) {
                    val wantScroll = -remY / nextScale
                    val consumedScroll = scrollState.dispatchRawDelta(wantScroll)
                    val unconsumedPan = -(wantScroll - consumedScroll) * nextScale
                    nextY = (nextY + unconsumedPan).coerceIn(-maxY, maxY)
                }
            } else {
                nextY = nextY.coerceIn(-maxY, maxY)
            }
            offset = Offset(nextX, nextY)
        } else {
            offset = Offset.Zero
        }
    }
    val bk = ctrl.currentBook
    val ch = ctrl.catalog.getOrNull(ctrl.chapterIdx)
    var pendingRestoreY by remember(bk?.id, ch?.id) { mutableIntStateOf(ctrl.getChapterScroll(bk, ch)) }
    var userScrolled by remember(bk?.id, ch?.id) { mutableStateOf(false) }

    LaunchedEffect(scrollState, bk?.id, ch?.id) {
        snapshotFlow { scrollState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) {
                userScrolled = true
                pendingRestoreY = 0
            } else if (pendingRestoreY == 0) {
                ctrl.saveChapterReadProgress(bk, ch, scrollState.value, scrollState.maxValue)
            }
        }
    }

    LaunchedEffect(bk?.id, ch?.id) {
        snapshotFlow { scrollState.maxValue }.collect { maxVal ->
            if (!userScrolled && pendingRestoreY > 0 && maxVal > 0) {
                scrollState.scrollTo(pendingRestoreY.coerceAtMost(maxVal))
                if (maxVal >= pendingRestoreY) {
                    pendingRestoreY = 0
                }
            }
        }
    }

    DisposableEffect(bk?.id, ch?.id) {
        onDispose {
            if (pendingRestoreY == 0) {
                ctrl.saveChapterReadProgress(bk, ch, scrollState.value, scrollState.maxValue)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { boxSize = it }
            .transformable(state = transformState, canPan = { scale > 1.05f })
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { menuOpen = !menuOpen },
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.2f
                        }
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
                .verticalScroll(scrollState, enabled = scale <= 1.05f),
        ) {
            ctrl.comicPages.forEachIndexed { idx, pg ->
                val localFile = if (bk != null && ch != null) {
                    ctrl.store.comicPageFile(bk.sourceId, bk.id, ch.id, idx)
                } else null
                ComicPageImage(pg.url, localFile)
            }
            val comicHPad = if (ctrl.isRoundWatch) 22.dp else 12.dp
            Row(
                Modifier.fillMaxWidth().padding(horizontal = comicHPad, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { if (ctrl.chapterIdx > 0) ctrl.openChapter(ctrl.chapterIdx - 1) {} },
                    modifier = Modifier.weight(1f),
                    label = { Text("上一话", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                )
                Button(
                    onClick = {
                        if (ctrl.chapterIdx + 1 < ctrl.catalog.size) {
                            ctrl.markChapterReadDone(bk, ch)
                            ctrl.openChapter(ctrl.chapterIdx + 1) {}
                        }
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("下一话", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                )
            }
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().padding(horizontal = comicHPad, vertical = 4.dp),
                label = { Text("返回详情") },
            )
            Spacer(Modifier.height(if (ctrl.isRoundWatch) 36.dp else 16.dp))
        }
        if (scale > 1.05f && !menuOpen) {
            OutlinedButton(
                onClick = {
                    scale = 1f
                    offset = Offset.Zero
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (ctrl.isRoundWatch) 30.dp else 24.dp),
                label = { Text("重置 1.0x", fontSize = 11.sp) },
            )
        }
        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 },
        ) {
            val chTitle = ch?.title ?: "漫画阅读"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .pointerInput(Unit) { detectTapGestures(onTap = { menuOpen = false }) }
                    .padding(if (ctrl.isRoundWatch) 24.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "$chTitle · ${ctrl.chapterIdx + 1}/${ctrl.catalog.size}",
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = onBack,
                            modifier = Modifier.weight(1f),
                            label = { Text("返回", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        FilledTonalButton(
                            onClick = onHome,
                            modifier = Modifier.weight(1f),
                            label = { Text("首页", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = {
                                menuOpen = false
                                if (ctrl.chapterIdx > 0) ctrl.openChapter(ctrl.chapterIdx - 1) {}
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("上一话", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        Button(
                            onClick = {
                                menuOpen = false
                                if (ctrl.chapterIdx + 1 < ctrl.catalog.size) {
                                    ctrl.markChapterReadDone(bk, ch)
                                    ctrl.openChapter(ctrl.chapterIdx + 1) {}
                                }
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("下一话", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = {
                                menuOpen = false
                                onCatalog()
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("目录", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        OutlinedButton(
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                                menuOpen = false
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("重置 1.0x", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                }
            }
        }
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, maxWidth: Int = 720): android.graphics.Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    var sample = 1
    while (opts.outWidth / sample > maxWidth) sample *= 2
    opts.inJustDecodeBounds = false
    opts.inSampleSize = sample
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

private fun decodeSampledFile(file: File, maxWidth: Int = 720): android.graphics.Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    var sample = 1
    while (opts.outWidth / sample > maxWidth) sample *= 2
    opts.inJustDecodeBounds = false
    opts.inSampleSize = sample
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}

@Composable
private fun ComicPageImage(url: String, localFile: File? = null) {
    var bmp by remember(url, localFile?.absolutePath) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(url, localFile?.absolutePath) { mutableStateOf(false) }

    LaunchedEffect(url, localFile?.absolutePath) {
        withContext(Dispatchers.IO) {
            try {
                val diskFile = when {
                    url.startsWith("file://") -> File(url.removePrefix("file://"))
                    localFile != null && localFile.exists() && localFile.length() > 512 -> localFile
                    else -> null
                }
                if (diskFile != null && diskFile.exists() && diskFile.length() > 512) {
                    bmp = decodeSampledFile(diskFile, 720)
                }
                if (bmp == null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10000
                    conn.readTimeout = 18000
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                    val bytes = conn.inputStream.use { it.readBytes() }
                    bmp = decodeSampledBitmap(bytes, 720)
                }
                if (bmp == null) failed = true
            } catch (_: Throwable) {
                failed = true
            }
        }
    }

    val b = bmp
    if (b != null) {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxWidth(),
            contentScale = ContentScale.FillWidth,
        )
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().height(120.dp).background(Color(0xFF15121A)),
            contentAlignment = Alignment.Center,
        ) {
            if (failed) Text("图片加载失败", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            else CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
fun HistoryScreen(
    ctrl: ReaderController,
    onOpenBook: (Models.BookItem, Int) -> Unit,
) {
    val items = ctrl.historyList()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("阅读历史", fontWeight = FontWeight.Bold) }
            }
            if (items.isEmpty()) {
                item {
                    Text(
                        "暂无记录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().wearItemTransform(this, spec),
                    )
                }
            }
            items.forEach { h ->
                item {
                    FilledTonalButton(
                        onClick = { onOpenBook(h.book, h.idx) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { CoverAvatar(h.book.title, ctrl.coverBitmaps[h.book.coverUrl], Modifier.size(30.dp)) },
                        label = { Text(h.book.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(h.chTitle.ifBlank { "第${h.idx + 1}章" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

@Composable
fun BookmarksScreen(
    ctrl: ReaderController,
    onJump: (Models.BookItem, Int) -> Unit,
) {
    val bms = ctrl.store.bookmarks(null)
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("书签", fontWeight = FontWeight.Bold) }
            }
            if (bms.isEmpty()) {
                item {
                    Text(
                        "暂无书签",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().wearItemTransform(this, spec),
                    )
                }
            }
            bms.forEach { bm ->
                item {
                    FilledTonalButton(
                        onClick = {
                            onJump(Models.BookItem(bm.sourceId, bm.bookId, bm.bookTitle, "", false), bm.chapterIdx)
                        },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(bm.bookTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(bm.chapterTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

@Composable
fun ImportTxtScreen(
    ctrl: ReaderController,
    onImported: (Models.BookItem) -> Unit,
) {
    val files = remember { ctrl.scanLocalTxtFiles() }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("导入 TXT", fontWeight = FontWeight.Bold) }
            }
            if (files.isEmpty()) {
                item {
                    Text(
                        "未在 Download/Documents 找到 .txt 文件",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().wearItemTransform(this, spec).padding(8.dp),
                    )
                }
            }
            files.forEach { f ->
                item {
                    FilledTonalButton(
                        onClick = { ctrl.importTxt(f, onImported) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("${f.length() / 1024} KB · 点击自动分章") },
                    )
                }
            }
        }
    }
}
