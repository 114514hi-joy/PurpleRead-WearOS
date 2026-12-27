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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController

internal fun ReaderController.listContentPadding(base: PaddingValues): PaddingValues =
    PaddingValues(
        top = base.calculateTopPadding() + verticalExtraTopDp().dp,
        bottom = base.calculateBottomPadding() + verticalExtraBottomDp().dp,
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
                    onPickSource = { navController.navigate("sources") },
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
                DownloadManagerScreen(ctrl = ctrl)
            }
            composable("settings") {
                SettingsScreen(
                    ctrl = ctrl,
                    onDownloads = { navController.navigate("downloads") },
                    onSources = { navController.navigate("sources") },
                    onOnboarding = { navController.navigate("onboarding") },
                    onAbout = { navController.navigate("about") },
                )
            }
            composable("about") {
                AboutScreen(ctrl = ctrl)
            }
        }

        // Global animated loading / error overlay
        AnimatedVisibility(
            visible = ctrl.loadingMessage != null || ctrl.errorMessage != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.95f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .clickable(enabled = true) {}
                    .padding(if (ctrl.isRoundWatch) 24.dp else 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                val err = ctrl.errorMessage
                if (err != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 16.dp),
                    ) {
                        Icon(
                            Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            err,
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Button(
                            onClick = { ctrl.errorMessage = null },
                            modifier = Modifier.fillMaxWidth(0.85f),
                            label = {
                                Text(
                                    "知道了",
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                        )
                    }
                } else {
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
    val lastRead = ctrl.lastReadingBook()
    val lastAudio = ctrl.lastAudioBook()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth()) {
                    Text("紫阅阅读", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                }
            }
            if (ctrl.availableUpdate != null) {
                val upd = ctrl.availableUpdate!!
                item {
                    Button(
                        onClick = onAbout,
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
                        label = { Text("发现新版本 v${upd.versionName}") },
                        secondaryLabel = { Text("点击前往关于页更新") },
                    )
                }
            }
            if (lastRead != null) {
                item {
                    FilledTonalButton(
                        onClick = { onOpenBook(lastRead.first, lastRead.second, false) },
                        modifier = Modifier.fillMaxWidth(),
                        icon = {
                            CoverAvatar(
                                lastRead.first.title,
                                ctrl.coverBitmaps[lastRead.first.coverUrl],
                                Modifier.size(34.dp),
                            )
                        },
                        label = {
                            Text("继续阅读 · ${lastRead.first.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        secondaryLabel = {
                            Text(lastRead.third.ifBlank { "第${lastRead.second + 1}章" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                    )
                }
            } else {
                item {
                    Button(
                        onClick = onDiscover,
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.Explore, null) },
                        label = { Text("去发现找书") },
                        secondaryLabel = { Text("按书源独立推荐与搜索") },
                    )
                }
            }
            if (lastAudio != null) {
                item {
                    FilledTonalButton(
                        onClick = { onOpenBook(lastAudio.first, lastAudio.second, true) },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary) },
                        label = {
                            Text("继续听书 · ${lastAudio.first.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        secondaryLabel = {
                            Text(lastAudio.third.ifBlank { "第${lastAudio.second + 1}章" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = onResources,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.LibraryBooks, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("资源") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onDiscover,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Explore, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("发现") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onComics,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.AutoStories, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("漫画") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onSearch,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("搜索小说") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onHistory,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("阅读历史") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onSettings,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("设置") },
                )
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
                ListHeader { Text("发现", fontWeight = FontWeight.Bold) }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!ctrl.discoverComic) {
                        Button(
                            onClick = {},
                            modifier = Modifier.weight(1f),
                            label = { Text("小说", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        FilledTonalButton(
                            onClick = {
                                ctrl.discoverComic = true
                                ctrl.discoverCategory = "全部推荐"
                                ctrl.loadDiscover(force = true)
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("漫画", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    } else {
                        FilledTonalButton(
                            onClick = {
                                ctrl.discoverComic = false
                                ctrl.discoverCategory = "全部推荐"
                                ctrl.loadDiscover(force = true)
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text("小说", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        Button(
                            onClick = {},
                            modifier = Modifier.weight(1f),
                            label = { Text("漫画", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                    modifier = Modifier.fillMaxWidth(),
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
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.Refresh, null) },
                        label = { Text("重试加载") },
                        secondaryLabel = { Text("请先开启手表 Wi-Fi") },
                    )
                }
            }
            ctrl.discoverGroups.forEach { (sourceName, books) ->
                item {
                    ListSubHeader {
                        Text("$sourceName · ${books.size}", color = MaterialTheme.colorScheme.primary)
                    }
                }
                books.forEach { bk ->
                    item {
                        FilledTonalButton(
                            onClick = { onOpenBook(bk) },
                            modifier = Modifier.fillMaxWidth(),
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
    var input by remember { mutableStateOf(ctrl.searchQuery) }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader { Text("搜索", fontWeight = FontWeight.Bold) }
            }
            item {
                FilledTonalButton(
                    onClick = onPickSource,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Tune, null) },
                    label = { Text("书源：${ctrl.sourceName(ctrl.selectedSourceId)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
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
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text(if (ctrl.searchLoading) "搜索中…" else "开始搜索") },
                )
            }
            ctrl.searchError?.let { err ->
                item {
                    Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
            ctrl.searchResults.forEach { bk ->
                item {
                    FilledTonalButton(
                        onClick = { onOpenBook(bk) },
                        modifier = Modifier.fillMaxWidth(),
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
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("加载更多") },
                    )
                }
            }
        }
    }
}
