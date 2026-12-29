package com.gemini.purplereader

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController

internal fun ReaderController.listContentPadding(
    base: PaddingValues,
    hasEdgeButton: Boolean = false,
): PaddingValues =
    PaddingValues(
        top = base.calculateTopPadding() + verticalExtraTopDp().dp,
        bottom = if (hasEdgeButton) base.calculateBottomPadding() else base.calculateBottomPadding() + verticalExtraBottomDp().dp,
        start = horizontalInsetDp().dp,
        end = horizontalInsetDp().dp,
    )

@Composable
fun PurpleReadWearApp(ctrl: ReaderController) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val navController = rememberSwipeDismissableNavController()

    AppScaffold(
        modifier = Modifier.background(Color.Black),
        timeText = { TimeText() },
    ) {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = if (ctrl.onboarded) "home" else "onboarding",
        ) {
            composable("onboarding") {
                OnboardingScreen(
                    ctrl = ctrl,
                    onFinish = {
                        ctrl.completeOnboarding()
                        navController.navigate("home") {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    },
                    onDecline = {
                        if (ctrl.onboarded) {
                            navController.popBackStack()
                        } else {
                            (ctx as? android.app.Activity)?.finish()
                        }
                    },
                )
            }
            composable("home") {
                HomeScreen(
                    ctrl = ctrl,
                    onOpenBook = { book, idx, toAudio ->
                        ctrl.openBook(book, idx) {
                            navController.navigate(if (toAudio) "audio" else "detail")
                        }
                    },
                    onResources = { navController.navigate("resources") },
                    onDiscover = {
                        ctrl.loadDiscover()
                        navController.navigate("discover")
                    },
                    onComics = {
                        ctrl.selectedSourceId = Models.SRC_FQ_MANGA
                        navController.navigate("search")
                    },
                    onSearch = {
                        ctrl.selectedSourceId = Models.SRC_FQ_NOVEL
                        navController.navigate("search")
                    },
                    onHistory = { navController.navigate("history") },
                    onSettings = { navController.navigate("settings") },
                    onAbout = { navController.navigate("about") },
                )
            }
            composable("resources") {
                ResourcesScreen(
                    ctrl = ctrl,
                    onOpenBook = { book ->
                        ctrl.openBook(book) { navController.navigate("detail") }
                    },
                    onDownloads = { navController.navigate("downloads") },
                    onSources = { navController.navigate("sources") },
                    onImportTxt = { navController.navigate("import_txt") },
                    onBookmarks = { navController.navigate("bookmarks") },
                )
            }
            composable("discover") {
                DiscoverScreen(
                    ctrl = ctrl,
                    onOpenBook = { book ->
                        ctrl.openBook(book) { navController.navigate("detail") }
                    },
                )
            }
            composable("search") {
                SearchScreen(
                    ctrl = ctrl,
                    onPickSource = { navController.navigate("pick_source") },
                    onOpenBook = { book ->
                        ctrl.openBook(book) { navController.navigate("detail") }
                    },
                )
            }
            composable("history") {
                HistoryScreen(
                    ctrl = ctrl,
                    onOpenBook = { book, idx ->
                        ctrl.openBook(book, idx) { navController.navigate("detail") }
                    },
                )
            }
            composable("sources") {
                SourcesScreen(
                    ctrl = ctrl,
                    pickMode = false,
                    onSelected = { navController.popBackStack() },
                )
            }
            composable("pick_source") {
                SourcesScreen(
                    ctrl = ctrl,
                    pickMode = true,
                    onSelected = { navController.popBackStack() },
                )
            }
            composable("import_txt") {
                ImportTxtScreen(
                    ctrl = ctrl,
                    onImported = { book ->
                        ctrl.openBook(book) { navController.navigate("detail") }
                    },
                )
            }
            composable("bookmarks") {
                BookmarksScreen(
                    ctrl = ctrl,
                    onJump = { book, idx ->
                        ctrl.openBook(book, idx) {
                            ctrl.openChapter(idx) {
                                navController.navigate(if (book.isComic) "comic" else "reader")
                            }
                        }
                    },
                )
            }
            composable("detail") {
                BookDetailScreen(
                    ctrl = ctrl,
                    onRead = { idx ->
                        ctrl.openChapter(idx) {
                            val comic = ctrl.currentBook?.isComic == true
                            navController.navigate(if (comic) "comic" else "reader")
                        }
                    },
                    onCatalog = { navController.navigate("catalog") },
                    onAudio = { navController.navigate("audio") },
                    onPickDownload = { navController.navigate("picker/false") },
                    onDownloads = { navController.navigate("downloads") },
                )
            }
            composable("catalog") {
                CatalogScreen(
                    ctrl = ctrl,
                    onPickChapter = { idx ->
                        ctrl.openChapter(idx) {
                            val comic = ctrl.currentBook?.isComic == true
                            navController.navigate(if (comic) "comic" else "reader")
                        }
                    },
                )
            }
            composable("reader") {
                NovelReaderScreen(
                    ctrl = ctrl,
                    onBack = { navController.popBackStack() },
                    onHome = { navController.popBackStack("home", inclusive = false) },
                    onCatalog = { navController.navigate("catalog") },
                    onAudio = { navController.navigate("audio") },
                )
            }
            composable("comic") {
                ComicReaderScreen(
                    ctrl = ctrl,
                    onBack = { navController.popBackStack() },
                    onHome = { navController.popBackStack("home", inclusive = false) },
                    onCatalog = { navController.navigate("catalog") },
                )
            }
            composable("audio") {
                AudioPlayerScreen(
                    ctrl = ctrl,
                    onPickTones = {
                        ctrl.loadTones()
                        navController.navigate("tones")
                    },
                    onPickChapters = { navController.navigate("picker/true") },
                    onCatalog = { navController.navigate("catalog") },
                    onDownloads = { navController.navigate("downloads") },
                )
            }
            composable("tones") {
                TonesScreen(
                    ctrl = ctrl,
                    onPicked = { navController.popBackStack() },
                )
            }
            composable("picker/{isAudio}") { backStackEntry ->
                val isAudio = backStackEntry.arguments?.getString("isAudio") == "true"
                ChapterDownloadPickerScreen(
                    ctrl = ctrl,
                    isAudio = isAudio,
                    onInputRange = { navController.navigate("range/$isAudio") },
                    onDone = { navController.popBackStack() },
                )
            }
            composable("range/{isAudio}") { backStackEntry ->
                val isAudio = backStackEntry.arguments?.getString("isAudio") == "true"
                RangeInputScreen(
                    ctrl = ctrl,
                    isAudio = isAudio,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("downloads") {
                DownloadManagerScreen(
                    ctrl = ctrl,
                    onOpenBook = { book ->
                        ctrl.openBook(book) { navController.navigate("detail") }
                    },
                )
            }
            composable("settings") {
                SettingsScreen(
                    ctrl = ctrl,
                    onDownloads = { navController.navigate("downloads") },
                    onSources = { navController.navigate("sources") },
                    onFeedback = {
                        ctrl.loadFeedbackList()
                        navController.navigate("feedback")
                    },
                    onDonate = { navController.navigate("donate") },
                    onOnboarding = { navController.navigate("onboarding") },
                    onAbout = { navController.navigate("about") },
                )
            }
            composable("feedback") {
                FeedbackScreen(ctrl = ctrl)
            }
            composable("donate") {
                DonateScreen(ctrl = ctrl)
            }
            composable("about") {
                AboutScreen(ctrl = ctrl)
            }
        }

        // Official Wear M3 AlertDialog for errors
        AlertDialog(
            visible = ctrl.errorMessage != null,
            onDismissRequest = { ctrl.errorMessage = null },
            icon = {
                Icon(
                    Icons.Rounded.WifiOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("提示", textAlign = TextAlign.Center) },
            text = { Text(ctrl.errorMessage ?: "", textAlign = TextAlign.Center) },
            edgeButton = {
                AlertDialogDefaults.EdgeButton(
                    onClick = { ctrl.errorMessage = null },
                ) {
                    Text("知道了")
                }
            },
        )

        // Global animated loading overlay
        AnimatedVisibility(
            visible = ctrl.loadingMessage != null && ctrl.errorMessage == null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.95f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable(enabled = true) {}
                    .padding(if (ctrl.isRoundWatch) 24.dp else 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        ctrl.loadingMessage ?: "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CoverAvatar(
    title: String,
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF5D3A8C), Color(0xFF8C366C))
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = title.take(1).ifBlank { "书" },
                color = Color(0xFFF3E9FF),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )
        }
    }
}

@Composable
private fun HomeTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    badgeBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1522)),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
            ) {
                Icon(icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(15.dp))
            }
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HomeScreen(
    ctrl: ReaderController,
    onOpenBook: (Models.BookItem, Int, Boolean) -> Unit,
    onResources: () -> Unit,
    onDiscover: () -> Unit,
    onComics: () -> Unit,
    onSearch: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val lastRead = remember(ctrl.currentBook, ctrl.chapterIdx) { ctrl.lastReadingBook() }
    val lastAudio = remember(ctrl.currentBook, ctrl.chapterIdx, ctrl.audioPlaying) { ctrl.lastAudioBook() }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF281642), Color.Black),
                        radius = 380f,
                    )
                ),
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text("紫阅阅读", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            }
            if (ctrl.availableUpdate != null) {
                val upd = ctrl.availableUpdate!!
                item {
                    Button(
                        onClick = onAbout,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
                        label = { Text("发现新版本 v${upd.versionName}") },
                        secondaryLabel = { Text("点击前往关于页更新") },
                    )
                }
            }
            if (lastRead != null) {
                item {
                    Card(
                        onClick = { onOpenBook(lastRead.first, lastRead.second, false) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF281B3D)),
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                CoverAvatar(
                                    lastRead.first.title,
                                    ctrl.coverBitmaps[lastRead.first.coverUrl],
                                    Modifier.size(38.dp, 48.dp),
                                )
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        lastRead.first.title,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        lastRead.third.ifBlank { "第${lastRead.second + 1}章" },
                                        color = Color(0xFFCBB2FF),
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { onOpenBook(lastRead.first, lastRead.second, false) },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            "继续阅读",
                                            maxLines = 1,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                                if (!lastRead.first.isComic) {
                                    FilledTonalIconButton(
                                        onClick = { onOpenBook(lastRead.first, lastRead.second, true) },
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Headphones,
                                            contentDescription = "听书",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Card(
                        onClick = onDiscover,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF281B3D)),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("开启你的第一本书", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Button(
                                onClick = onDiscover,
                                modifier = Modifier.fillMaxWidth(),
                                icon = { Icon(Icons.Rounded.Explore, null) },
                                label = { Text("去发现找书") },
                            )
                        }
                    }
                }
            }
            if (lastAudio != null && lastAudio.first.id != lastRead?.first?.id) {
                item {
                    FilledTonalButton(
                        onClick = { onOpenBook(lastAudio.first, lastAudio.second, true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary) },
                        label = { Text("继续听书 · ${lastAudio.first.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(lastAudio.third.ifBlank { "第${lastAudio.second + 1}章" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            // 2x2 Tinted Bento Grid using Wear M3 Card
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .wearItemTransform(this, spec),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HomeTile(
                        title = "发现",
                        subtitle = "书源推荐",
                        icon = Icons.Rounded.Explore,
                        iconTint = Color(0xFFCBB2FF),
                        badgeBg = Color(0xFF352452),
                        onClick = onDiscover,
                        modifier = Modifier.weight(1f),
                    )
                    HomeTile(
                        title = "漫画",
                        subtitle = "高清连看",
                        icon = Icons.Rounded.AutoStories,
                        iconTint = Color(0xFFFFB2C8),
                        badgeBg = Color(0xFF4A2033),
                        onClick = onComics,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .wearItemTransform(this, spec),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HomeTile(
                        title = "搜索",
                        subtitle = "全源搜书",
                        icon = Icons.Rounded.Search,
                        iconTint = Color(0xFF9CE2FF),
                        badgeBg = Color(0xFF1A3647),
                        onClick = onSearch,
                        modifier = Modifier.weight(1f),
                    )
                    HomeTile(
                        title = "资源",
                        subtitle = "书架/下载",
                        icon = Icons.Rounded.LibraryBooks,
                        iconTint = Color(0xFFFFD89C),
                        badgeBg = Color(0xFF42311A),
                        onClick = onResources,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            // Bottom ButtonGroup utility row
            item {
                ButtonGroup(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wearItemTransform(this, spec),
                    spacing = 6.dp,
                ) {
                    FilledTonalButton(
                        onClick = onHistory,
                        modifier = Modifier.weight(1f),
                        icon = { Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) },
                        label = { Text("历史", maxLines = 1) },
                    )
                    FilledTonalButton(
                        onClick = onSettings,
                        modifier = Modifier.weight(1f),
                        icon = { Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) },
                        label = { Text("设置", maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverScreen(
    ctrl: ReaderController,
    onOpenBook: (Models.BookItem) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val cats = if (ctrl.discoverComic) {
        listOf("全部推荐", "热血", "玄幻", "冒险", "恋爱", "校园", "悬疑", "搞笑")
    } else {
        listOf("全部推荐", "玄幻", "都市", "仙侠", "悬疑", "科幻", "历史", "言情")
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("发现", fontWeight = FontWeight.Bold) }
            }
            item {
                SegmentedToggleGroup(
                    options = listOf("小说", "漫画"),
                    selectedIndex = if (ctrl.discoverComic) 1 else 0,
                    onSelect = { idx ->
                        val wantComic = idx == 1
                        if (wantComic != ctrl.discoverComic) {
                            ctrl.discoverComic = wantComic
                            ctrl.discoverCategory = "全部推荐"
                            ctrl.loadDiscover(force = true)
                        }
                    },
                    modifier = Modifier.wearItemTransform(this, spec),
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wearItemTransform(this, spec)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    cats.forEach { cat ->
                        val active = cat == ctrl.discoverCategory
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                .clickable {
                                    ctrl.discoverCategory = cat
                                    ctrl.loadDiscover(force = true)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                cat,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
                            )
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wearItemTransform(this, spec),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (ctrl.discoverLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        ctrl.discoverStatus,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (ctrl.discoverOffline) {
                item {
                    FilledTonalButton(
                        onClick = { ctrl.loadDiscover(force = true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Refresh, null) },
                        label = { Text("重试加载") },
                        secondaryLabel = { Text("请先开启手表 Wi-Fi") },
                    )
                }
            }
            ctrl.discoverGroups.forEach { (sourceName, books) ->
                item {
                    ListSubHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text("$sourceName · ${books.size}", color = MaterialTheme.colorScheme.primary)
                    }
                }
                books.forEach { bk ->
                    item {
                        FilledTonalButton(
                            onClick = { onOpenBook(bk) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            icon = {
                                CoverAvatar(
                                    bk.title,
                                    ctrl.coverBitmaps[bk.coverUrl],
                                    Modifier.size(34.dp),
                                )
                            },
                            label = {
                                Text(bk.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            secondaryLabel = if (bk.subtitle.isNotBlank()) {
                                { Text(bk.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchScreen(
    ctrl: ReaderController,
    onPickSource: () -> Unit,
    onOpenBook: (Models.BookItem) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var input by remember { mutableStateOf(ctrl.searchQuery) }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) { Text("搜索", fontWeight = FontWeight.Bold) }
            }
            item {
                FilledTonalButton(
                    onClick = onPickSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.Tune, null) },
                    label = { Text("书源：${ctrl.sourceName(ctrl.selectedSourceId)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wearItemTransform(this, spec)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (input.isEmpty()) {
                        Text("输入书名 / 作者…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { ctrl.performSearch(input, 0) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Button(
                    onClick = { ctrl.performSearch(input, 0) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text(if (ctrl.searchLoading) "搜索中…" else "开始搜索") },
                )
            }
            ctrl.searchError?.let { err ->
                item {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wearItemTransform(this, spec),
                    )
                }
            }
            ctrl.searchResults.forEach { bk ->
                item {
                    FilledTonalButton(
                        onClick = { onOpenBook(bk) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        icon = { CoverAvatar(bk.title, ctrl.coverBitmaps[bk.coverUrl], Modifier.size(34.dp)) },
                        label = { Text(bk.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = if (bk.subtitle.isNotBlank()) {
                            { Text(bk.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        } else null,
                    )
                }
            }
            if (ctrl.searchNextOffset > 0 && !ctrl.searchLoading) {
                item {
                    OutlinedButton(
                        onClick = { ctrl.performSearch(ctrl.searchQuery, ctrl.searchNextOffset) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = { Text("加载更多") },
                    )
                }
            }
        }
    }
}
