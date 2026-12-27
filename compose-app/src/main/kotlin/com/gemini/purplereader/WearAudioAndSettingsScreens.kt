package com.gemini.purplereader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import java.io.File

private fun fmtMs(ms: Int): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun AudioPlayerScreen(
    ctrl: ReaderController,
    onPickTones: () -> Unit,
    onPickChapters: () -> Unit,
    onDownloads: () -> Unit,
) {
    val bk = ctrl.currentBook
    val isFq = bk != null && (bk.sourceId == Models.SRC_FQ_NOVEL || bk.sourceId == Models.SRC_FQ_MANGA)
    val ch = ctrl.catalog.getOrNull(ctrl.chapterIdx)
    val listState = rememberTransformingLazyColumnState()
    val speeds = listOf(0.8f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
    val isDownloaded = bk != null && ch != null && ctrl.isToneDownloaded(bk, ch, ctrl.selectedToneId)
    val pct = if (ctrl.audioDurMs > 0) (ctrl.audioPosMs.toFloat() / ctrl.audioDurMs).coerceIn(0f, 1f) else 0f
    val animPct by animateFloatAsState(pct, label = "audioRing")

    fun cycleSpeed() {
        val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - ctrl.audioSpeed) < 0.02f }
        val next = speeds[(curIdx + 1) % speeds.size]
        ctrl.setSpeed(next)
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF2B1A44), Color.Black),
                        radius = 360f,
                    )
                ),
        ) {
            // === First screen: Flagship Wear OS Media Player ===
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        bk?.title ?: "听书朗读",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        ch?.title ?: "未选择章节",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        run {
                            val base = when {
                                ctrl.singleAudioDownloading -> "正在下载并解密…"
                                ctrl.audioDurMs > 0 -> "${fmtMs(ctrl.audioPosMs)} / ${fmtMs(ctrl.audioDurMs)}"
                                else -> ctrl.audioStatus
                            }
                            if (ctrl.sleepMode != 0) "$base · 定时 ${ctrl.sleepTimerLabel()}" else base
                        },
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Center Transport: Prev  [Ring + Play/Pause]  Next
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            if (ctrl.chapterIdx > 0) {
                                ctrl.chapterIdx--
                                if (isFq) ctrl.playOfficialAudio(downloadOnly = false)
                                else ctrl.openChapter(ctrl.chapterIdx, autoTts = true) {}
                            }
                        },
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一章", modifier = Modifier.size(22.dp))
                    }

                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(72.dp)) {
                        CircularProgressIndicator(
                            progress = { if (ctrl.audioDurMs > 0) animPct else 0f },
                            modifier = Modifier.fillMaxSize(),
                            strokeWidth = 4.dp,
                        )
                        IconButton(
                            onClick = {
                                if (isFq && ch != null) ctrl.toggleAudioPlayPause()
                                else {
                                    ctrl.audio.stop()
                                    if (ctrl.chapterText.isBlank()) ctrl.openChapter(ctrl.chapterIdx, autoTts = true) {}
                                    else ctrl.speech.toggle()
                                }
                            },
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(
                                imageVector = if (ctrl.audioPlaying || ctrl.ttsPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "播放/暂停",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    FilledTonalIconButton(
                        onClick = {
                            if (ctrl.chapterIdx + 1 < ctrl.catalog.size) {
                                ctrl.chapterIdx++
                                if (isFq) ctrl.playOfficialAudio(downloadOnly = false)
                                else ctrl.openChapter(ctrl.chapterIdx, autoTts = true) {}
                            }
                        },
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一章", modifier = Modifier.size(22.dp))
                    }
                }
            }

            // Compact Quick Actions Row: [音色] [倍速] [下载]
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isFq) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            FilledTonalIconButton(
                                onClick = onPickTones,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "音色", modifier = Modifier.size(18.dp))
                            }
                            Text("音色", fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalIconButton(
                            onClick = { cycleSpeed() },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Text(
                                ctrl.fmtSpeed(ctrl.audioSpeed).removeSuffix("x"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text("倍速", fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    if (isFq && ch != null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            FilledTonalIconButton(
                                onClick = { ctrl.playOfficialAudio(downloadOnly = true) },
                                modifier = Modifier.size(40.dp),
                            ) {
                                if (ctrl.singleAudioDownloading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        contentDescription = "下载",
                                        tint = if (isDownloaded) MaterialTheme.colorScheme.primary else Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Text(if (isDownloaded) "已下载" else "下载", fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }

            // === Below the fold: Seeking, Batch Download, Speed Grid, TTS ===
            if (ctrl.audioDurMs > 0) {
                item { ListSubHeader { Text("进度拖动 · ${fmtMs(ctrl.audioPosMs)} / ${fmtMs(ctrl.audioDurMs)}") } }
                item {
                    val dur = ctrl.audioDurMs.toFloat().coerceAtLeast(1f)
                    Slider(
                        value = ctrl.audioPosMs.toFloat().coerceIn(0f, dur),
                        onValueChange = { ctrl.audio.seekTo(it.toInt()) },
                        valueRange = 0f..dur,
                        steps = 20,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { ctrl.audio.seekTo((ctrl.audioPosMs - 15000).coerceAtLeast(0)) },
                            modifier = Modifier.weight(1f),
                            label = { Text("-15 秒", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        OutlinedButton(
                            onClick = { ctrl.audio.seekTo((ctrl.audioPosMs + 15000).coerceAtMost(ctrl.audioDurMs)) },
                            modifier = Modifier.weight(1f),
                            label = { Text("+15 秒", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                }
            }

            if (isFq && ch != null) {
                item { ListSubHeader { Text("音色：${ctrl.selectedToneName}") } }
                item {
                    FilledTonalButton(
                        onClick = onPickChapters,
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.PlaylistAddCheck, null) },
                        label = { Text("自选章节下载音频") },
                    )
                }
            }

            item {
                ListSubHeader { Text("定时关闭 · ${ctrl.sleepTimerLabel()}", color = MaterialTheme.colorScheme.primary) }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SleepChip(ctrl, 0, "关闭", Modifier.weight(1f))
                    SleepChip(ctrl, -1, "播完本章", Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    SleepChip(ctrl, 15, "15分", Modifier.weight(1f))
                    SleepChip(ctrl, 30, "30分", Modifier.weight(1f))
                    SleepChip(ctrl, 60, "60分", Modifier.weight(1f))
                }
            }

            item {
                ListSubHeader { Text("倍速 · ${ctrl.fmtSpeed(ctrl.audioSpeed)}", color = MaterialTheme.colorScheme.primary) }
            }
            for (rowIdx in speeds.indices step 2) {
                val s1 = speeds[rowIdx]
                val s2 = speeds[rowIdx + 1]
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpeedChip(ctrl, s1, Modifier.weight(1f))
                        SpeedChip(ctrl, s2, Modifier.weight(1f))
                    }
                }
            }

            item { ListSubHeader { Text("系统 TTS（离线通用）") } }
            item {
                FilledTonalButton(
                    onClick = {
                        ctrl.audio.stop()
                        if (ctrl.chapterText.isBlank()) {
                            ctrl.openChapter(ctrl.chapterIdx, autoTts = true) {}
                        } else {
                            ctrl.speech.toggle()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(if (ctrl.ttsPlaying) Icons.Rounded.Pause else Icons.Rounded.RecordVoiceOver, null) },
                    label = { Text(if (ctrl.ttsPlaying) "暂停系统朗读" else "系统 TTS 朗读") },
                    secondaryLabel = { Text(ctrl.ttsStatus, maxLines = 1) },
                )
            }
            item {
                OutlinedButton(
                    onClick = onDownloads,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("已下载音频管理") },
                )
            }
        }
    }
}

@Composable
private fun SleepChip(ctrl: ReaderController, mode: Int, label: String, modifier: Modifier) {
    val active = ctrl.sleepMode == mode
    if (active) {
        Button(
            onClick = { ctrl.setSleepTimer(mode) },
            modifier = modifier,
            label = { Text(label, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        )
    } else {
        FilledTonalButton(
            onClick = { ctrl.setSleepTimer(mode) },
            modifier = modifier,
            label = { Text(label, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        )
    }
}

@Composable
private fun SpeedChip(ctrl: ReaderController, speed: Float, modifier: Modifier) {
    val active = kotlin.math.abs(ctrl.audioSpeed - speed) < 0.01f
    if (active) {
        Button(
            onClick = { ctrl.setSpeed(speed) },
            modifier = modifier,
            label = { Text(ctrl.fmtSpeed(speed), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        )
    } else {
        FilledTonalButton(
            onClick = { ctrl.setSpeed(speed) },
            modifier = modifier,
            label = { Text(ctrl.fmtSpeed(speed), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        )
    }
}

@Composable
fun TonesScreen(
    ctrl: ReaderController,
    onPicked: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val human = ctrl.tones.filter { it.tag.contains("真人") }
    val ai = ctrl.tones.filter { !it.tag.contains("真人") }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { ListHeader { Text("切换音色", fontWeight = FontWeight.Bold) } }
            if (ctrl.tones.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
            }
            if (human.isNotEmpty()) {
                item { ListSubHeader { Text("真人讲书", color = MaterialTheme.colorScheme.primary) } }
                human.forEach { t ->
                    item {
                        ToneItem(t, t.id == ctrl.selectedToneId) {
                            ctrl.pickTone(t)
                            onPicked()
                        }
                    }
                }
            }
            if (ai.isNotEmpty()) {
                item { ListSubHeader { Text("智能朗读", color = MaterialTheme.colorScheme.primary) } }
                ai.forEach { t ->
                    item {
                        ToneItem(t, t.id == ctrl.selectedToneId) {
                            ctrl.pickTone(t)
                            onPicked()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToneItem(t: AudioEngine.VoiceTone, active: Boolean, onClick: () -> Unit) {
    if (active) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            secondaryLabel = { Text(t.tag, maxLines = 1) },
        )
    } else {
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            secondaryLabel = { Text(t.tag, maxLines = 1) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChapterDownloadPickerScreen(
    ctrl: ReaderController,
    isAudio: Boolean,
    onInputRange: () -> Unit,
    onDone: () -> Unit,
) {
    val bk = ctrl.currentBook ?: return
    val unit = if (!isAudio && bk.isComic) "话" else "章"
    val pageSize = 25
    val totalPages = ((ctrl.catalog.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    val safePage = ctrl.dlPickerPage.coerceIn(0, totalPages - 1)
    val selectedCount = ctrl.dlSelected.values.count { it }
    val listState = rememberTransformingLazyColumnState()

    val dlProg = ctrl.dlProgress
    if (dlProg != null) {
        val animPct by animateFloatAsState(
            targetValue = ctrl.dlPercent.coerceIn(0f, 1f),
            label = "dlPct",
        )
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black).padding(if (ctrl.isRoundWatch) 24.dp else 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(64.dp)) {
                    CircularProgressIndicator(
                        progress = { animPct },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 6.dp,
                    )
                    Text(
                        "${(animPct * 100).toInt()}%",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
                Text(
                    "已下载 ${ctrl.dlDoneCount} / ${ctrl.dlTotalCount} $unit",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animPct.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Text(
                    dlProg,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedButton(
                    onClick = { ctrl.cancelDownload() },
                    modifier = Modifier.fillMaxWidth(0.8f),
                    label = { Text("取消下载", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                )
            }
        }
        return
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            item {
                ListHeader { Text(if (isAudio) "选章下载音频" else "自选下载$unit", fontWeight = FontWeight.Bold) }
            }
            item {
                Button(
                    onClick = { ctrl.startSelectedDownload(isAudio, onDone) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Download, null) },
                    label = { Text("开始下载 ($selectedCount $unit)") },
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onInputRange,
                        modifier = Modifier.weight(1f),
                        label = { Text("输入范围", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                    FilledTonalButton(
                        onClick = {
                            val from = safePage * pageSize
                            val to = (from + pageSize).coerceAtMost(ctrl.catalog.size)
                            for (i in from until to) ctrl.dlSelected[i] = true
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("选本页", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                }
            }
            val n1 = if (isAudio) 3 else if (bk.isComic) 5 else 10
            val n2 = if (isAudio) 10 else if (bk.isComic) 20 else 50
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val s = ctrl.chapterIdx.coerceAtLeast(0)
                            for (i in s until (s + n1).coerceAtMost(ctrl.catalog.size)) {
                                if (!ctrl.isItemDownloaded(bk, ctrl.catalog[i], isAudio)) ctrl.dlSelected[i] = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("后$n1$unit", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                    FilledTonalButton(
                        onClick = {
                            val s = ctrl.chapterIdx.coerceAtLeast(0)
                            for (i in s until (s + n2).coerceAtMost(ctrl.catalog.size)) {
                                if (!ctrl.isItemDownloaded(bk, ctrl.catalog[i], isAudio)) ctrl.dlSelected[i] = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("后$n2$unit", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            ctrl.dlSelected.clear()
                            ctrl.catalog.forEachIndexed { i, ch ->
                                if (!ctrl.isItemDownloaded(bk, ch, isAudio)) ctrl.dlSelected[i] = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("全选未下", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                    OutlinedButton(
                        onClick = { ctrl.dlSelected.clear(); ctrl.dlRangeStart = -1 },
                        modifier = Modifier.weight(1f),
                        label = { Text("清空", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                }
            }
            item {
                Text(
                    if (ctrl.dlRangeStart >= 0) "起点第 ${ctrl.dlRangeStart + 1} $unit · 再长按终点连选"
                    else "第 ${safePage + 1}/$totalPages 页 · 长按首尾可连选",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
            }
            val from = safePage * pageSize
            val to = (from + pageSize).coerceAtMost(ctrl.catalog.size)
            for (i in from until to) {
                val ch = ctrl.catalog[i]
                val checked = ctrl.dlSelected[i] == true
                val done = ctrl.isItemDownloaded(bk, ch, isAudio)
                item {
                    CheckboxButton(
                        checked = checked,
                        onCheckedChange = { ctrl.dlSelected[i] = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { ctrl.dlSelected[i] = !checked },
                                onLongClick = {
                                    if (ctrl.dlRangeStart < 0) {
                                        ctrl.dlRangeStart = i
                                        ctrl.dlSelected[i] = true
                                        ctrl.toast("起点：第 ${i + 1} $unit")
                                    } else {
                                        val a = minOf(ctrl.dlRangeStart, i)
                                        val b = maxOf(ctrl.dlRangeStart, i)
                                        for (k in a..b) ctrl.dlSelected[k] = true
                                        ctrl.dlRangeStart = -1
                                        ctrl.toast("已连选 ${a + 1}～${b + 1} $unit")
                                    }
                                },
                            ),
                        label = { Text(ch.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(if (done) "已下载" else "未下载") },
                    )
                }
            }
            if (totalPages > 1) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { if (safePage > 0) ctrl.dlPickerPage = safePage - 1 },
                            modifier = Modifier.weight(1f),
                            label = { Text("上一页", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        OutlinedButton(
                            onClick = { if (safePage + 1 < totalPages) ctrl.dlPickerPage = safePage + 1 },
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
fun RangeInputScreen(
    ctrl: ReaderController,
    isAudio: Boolean,
    onBack: () -> Unit,
) {
    val bk = ctrl.currentBook ?: return
    val total = ctrl.catalog.size
    val unit = if (!isAudio && bk.isComic) "话" else "章"
    var startText by remember { mutableStateOf("${(ctrl.chapterIdx + 1).coerceIn(1, total)}") }
    var endText by remember { mutableStateOf("${(ctrl.chapterIdx + (if (isAudio) 10 else 20)).coerceIn(1, total)}") }
    val listState = rememberTransformingLazyColumnState()

    fun parseRange(): IntRange? {
        val s = startText.trim().toIntOrNull()?.coerceIn(1, total) ?: return null
        val e = endText.trim().toIntOrNull()?.coerceIn(1, total) ?: return null
        return minOf(s, e)..maxOf(s, e)
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { ListHeader { Text("输入范围 ($total $unit)", fontWeight = FontWeight.Bold) } }
            item {
                Column(Modifier.fillMaxWidth()) {
                    Text("起始${unit}号", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        BasicTextField(
                            value = startText,
                            onValueChange = { startText = it.filter(Char::isDigit) },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth()) {
                    Text("结束${unit}号", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        BasicTextField(
                            value = endText,
                            onValueChange = { endText = it.filter(Char::isDigit) },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                Button(
                    onClick = {
                        val r = parseRange()
                        if (r == null) {
                            ctrl.toast("请输入有效编号")
                        } else {
                            ctrl.dlSelected.clear()
                            for (i in (r.first - 1)..(r.last - 1)) {
                                if (!ctrl.isItemDownloaded(bk, ctrl.catalog[i], isAudio)) ctrl.dlSelected[i] = true
                            }
                            onBack()
                            ctrl.startSelectedDownload(isAudio) {}
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("直接下载该范围") },
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        val r = parseRange()
                        if (r != null) {
                            for (i in (r.first - 1)..(r.last - 1)) {
                                if (!ctrl.isItemDownloaded(bk, ctrl.catalog[i], isAudio)) ctrl.dlSelected[i] = true
                            }
                            ctrl.dlPickerPage = (r.first - 1) / 25
                            onBack()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("加入选区返回") },
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { startText = "1"; endText = "${10.coerceAtMost(total)}" },
                        modifier = Modifier.weight(1f),
                        label = { Text("1～10", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                    OutlinedButton(
                        onClick = { startText = "1"; endText = "${50.coerceAtMost(total)}" },
                        modifier = Modifier.weight(1f),
                        label = { Text("1～50", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadManagerScreen(ctrl: ReaderController) {
    var refresh by remember { mutableIntStateOf(0) }
    val audioFiles = remember(refresh) { ctrl.store.listAllDownloadedAudio() }
    val caches = remember(refresh) { ctrl.store.listAllCaches() }
    val listState = rememberTransformingLazyColumnState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { ListHeader { Text("下载管理", fontWeight = FontWeight.Bold) } }
            if (ctrl.audioPlaying || ctrl.audioPaused) {
                item {
                    Button(
                        onClick = { ctrl.toggleAudioPlayPause() },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(if (ctrl.audioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null) },
                        label = { Text(if (ctrl.audioPlaying) "暂停播放" else "继续播放") },
                        secondaryLabel = { Text(ctrl.audioStatus, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            item { ListSubHeader { Text("离线音频 · ${audioFiles.size} 个") } }
            if (audioFiles.isEmpty()) {
                item { Text("暂无离线音频", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
            }
            audioFiles.forEach { f ->
                val (chTitle, bkTitle, toneName) = ctrl.audioDisplayMeta(f)
                val metaParts = buildList {
                    if (toneName.isNotBlank()) add(toneName)
                    add("${f.length() / 1024} KB")
                    add(bkTitle)
                }.joinToString(" · ")
                item {
                    FilledTonalButton(
                        onClick = {
                            ctrl.speech.stop()
                            ctrl.audio.playSource(f.absolutePath, true)
                            ctrl.toast("正在播放 $chTitle")
                        },
                        onLongClick = {
                            f.delete()
                            refresh++
                            ctrl.toast("已删除音频：$chTitle")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.PlayArrow, null) },
                        label = { Text(chTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(metaParts, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            item { ListSubHeader { Text("离线章节缓存 · ${caches.size} 本") } }
            if (caches.isEmpty()) {
                item { Text("暂无章节缓存", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
            }
            caches.forEach { cs ->
                val title = ctrl.store.cacheDisplayTitle(cs.key)
                item {
                    FilledTonalButton(
                        onClick = { ctrl.toast("长按可删除《$title》缓存") },
                        onLongClick = {
                            ctrl.store.deleteRecursive(cs.dir)
                            refresh++
                            ctrl.toast("已删除缓存：$title")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("${if (cs.isComic) "漫画" else "小说"} · ${cs.count} 项 · ${cs.bytes / 1024} KB · 长按删") },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SourcesScreen(
    ctrl: ReaderController,
    onSelected: () -> Unit,
) {
    var refresh by remember { mutableIntStateOf(0) }
    var legadoUrl by remember { mutableStateOf("") }
    val all = remember(refresh) { ctrl.sourceManager.allSources() }
    val listState = rememberTransformingLazyColumnState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            item { ListHeader { Text("书源管理", fontWeight = FontWeight.Bold) } }
            all.forEach { s ->
                val enabled = ctrl.sourceManager.isEnabled(s.id)
                val isLegado = s.kind == BookSourceManager.KIND_LEGADO
                item {
                    SwitchButton(
                        checked = enabled,
                        onCheckedChange = {
                            ctrl.sourceManager.setEnabled(s.id, it)
                            if (it) {
                                ctrl.selectedSourceId = s.id
                            }
                            refresh++
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    val next = !enabled
                                    ctrl.sourceManager.setEnabled(s.id, next)
                                    if (next) ctrl.selectedSourceId = s.id
                                    refresh++
                                },
                                onLongClick = {
                                    if (isLegado) {
                                        ctrl.sourceManager.deleteLegado(s.id)
                                        refresh++
                                        ctrl.toast("已删除书源：${s.name}")
                                    }
                                },
                            ),
                        label = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = {
                            Text(
                                if (isLegado) "Legado · 长按删除"
                                else if (s.isComic) "漫画源" else "小说源"
                            )
                        },
                    )
                }
            }
            item { ListSubHeader { Text("导入 Legado JSON 订阅") } }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (legadoUrl.isEmpty()) {
                        Text(
                            "粘贴书源 JSON 链接…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                        )
                    }
                    BasicTextField(
                        value = legadoUrl,
                        onValueChange = { legadoUrl = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = {
                        val u = legadoUrl.trim()
                        if (u.startsWith("http://") || u.startsWith("https://")) {
                            ctrl.importLegadoUrl(u) {
                                legadoUrl = ""
                                refresh++
                            }
                        } else {
                            ctrl.toast("请输入有效的 http(s) 链接")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.AddLink, null) },
                    label = { Text("导入订阅") },
                )
            }
            item {
                OutlinedButton(onClick = onSelected, modifier = Modifier.fillMaxWidth()) { Text("完成") }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    ctrl: ReaderController,
    onDownloads: () -> Unit,
    onSources: () -> Unit,
    onOnboarding: () -> Unit,
    onAbout: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val themes = listOf("纯黑", "暗灰", "护眼纸")

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { ListHeader { Text("设置", fontWeight = FontWeight.Bold) } }
            item { ListSubHeader { Text("整体缩放 · ${(ctrl.uiScale * 100).toInt()}%") } }
            item {
                Slider(
                    value = ctrl.uiScale,
                    onValueChange = { ctrl.updateUiScale(it) },
                    valueRange = 0.75f..1.35f,
                    steps = 11,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { ListSubHeader { Text("表盘形态") } }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!ctrl.isRoundWatch) {
                        Button(
                            onClick = { ctrl.updateWatchShape(false) },
                            modifier = Modifier.weight(1f),
                            label = { Text("方形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        FilledTonalButton(
                            onClick = { ctrl.updateWatchShape(true) },
                            modifier = Modifier.weight(1f),
                            label = { Text("圆形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    } else {
                        FilledTonalButton(
                            onClick = { ctrl.updateWatchShape(false) },
                            modifier = Modifier.weight(1f),
                            label = { Text("方形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                        Button(
                            onClick = { ctrl.updateWatchShape(true) },
                            modifier = Modifier.weight(1f),
                            label = { Text("圆形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        )
                    }
                }
            }
            item { ListSubHeader { Text("阅读字号 · ${ctrl.fontSizeSp}sp") } }
            item {
                Slider(
                    value = ctrl.fontSizeSp.toFloat(),
                    onValueChange = { ctrl.updateFontSize(it.toInt()) },
                    valueRange = 12f..28f,
                    steps = 15,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { ListSubHeader { Text("行距 · ${"%.2f".format(ctrl.lineMult)}") } }
            item {
                Slider(
                    value = ctrl.lineMult,
                    onValueChange = { ctrl.updateLineMult(it) },
                    valueRange = 1.2f..2.0f,
                    steps = 7,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { ListSubHeader { Text("阅读主题") } }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    themes.forEachIndexed { idx, name ->
                        val active = ctrl.themeIdx == idx
                        if (active) {
                            Button(
                                onClick = { ctrl.updateTheme(idx) },
                                modifier = Modifier.weight(1f),
                                label = { Text(name, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                            )
                        } else {
                            FilledTonalButton(
                                onClick = { ctrl.updateTheme(idx) },
                                modifier = Modifier.weight(1f),
                                label = { Text(name, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                            )
                        }
                    }
                }
            }
            item {
                SwitchButton(
                    checked = ctrl.tapToTurn,
                    onCheckedChange = { ctrl.toggleTapToTurn(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("正文轻点翻页", maxLines = 1) },
                    secondaryLabel = { Text("点下半屏下翻，点上半屏上翻", maxLines = 1) },
                )
            }
            item {
                FilledTonalButton(onClick = onDownloads, modifier = Modifier.fillMaxWidth(), label = { Text("下载管理") })
            }
            item {
                FilledTonalButton(onClick = onSources, modifier = Modifier.fillMaxWidth(), label = { Text("书源管理") })
            }
            item {
                val upd = ctrl.availableUpdate
                FilledTonalButton(
                    onClick = {
                        if (upd != null) onAbout()
                        else if (ctrl.updateUrl.isBlank()) onAbout()
                        else ctrl.checkForUpdate(silent = false)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text(if (upd != null) "更新至 v${upd.versionName}" else if (ctrl.updateChecking) "检查中…" else "检查更新") },
                    secondaryLabel = { Text(ctrl.updateStatus, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                SwitchButton(
                    checked = ctrl.autoCheckUpdate,
                    onCheckedChange = { ctrl.toggleAutoCheckUpdate(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("启动自动检查更新", maxLines = 1) },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onOnboarding,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("新手引导") },
                    secondaryLabel = { Text("重新查看协议、表盘与缩放设置", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onAbout,
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("关于紫阅阅读") },
                )
            }
        }
    }
}

@Composable
fun AboutScreen(ctrl: ReaderController) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val vName = remember { AppUpdater.currentVersionName(ctx) }
    val vCode = remember { AppUpdater.currentVersionCode(ctx) }
    var urlInput by remember { mutableStateOf(ctrl.updateUrl) }
    val listState = rememberTransformingLazyColumnState()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = ctrl.listContentPadding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { ListHeader { Text("关于", fontWeight = FontWeight.Bold) } }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "紫阅阅读",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                    Text(
                        "v$vName (Build $vCode)",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                    )
                    Text(
                        "Wear OS Compose · Material 3",
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                        fontSize = 10.5.sp,
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = {
                        try {
                            ctx.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(AppUpdater.AUTHOR_SITE),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } catch (_: Throwable) {
                            ctrl.toast(AppUpdater.AUTHOR_SITE)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Public, null, tint = MaterialTheme.colorScheme.primary) },
                    label = { Text("寒彻歌未竟", maxLines = 1) },
                    secondaryLabel = { Text("114514hi-joy.github.io ↗", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("包名：${ctx.packageName}", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("系统：Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "armv7"})", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("引擎：FqCore + QuickJS + CENC", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("书源：${ctrl.sourceManager.allSources().size} 个可用源", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { ListSubHeader { Text("应用更新", color = MaterialTheme.colorScheme.primary) } }
            val upd = ctrl.availableUpdate
            if (ctrl.updateDownloading) {
                item {
                    val animPct by animateFloatAsState(ctrl.updateDownloadPct.coerceIn(0f, 1f), label = "updPct")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
                            CircularProgressIndicator(
                                progress = { animPct },
                                modifier = Modifier.fillMaxSize(),
                                strokeWidth = 5.dp,
                            )
                            Text("${(animPct * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(ctrl.updateStatus, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            } else if (upd != null) {
                item {
                    Button(
                        onClick = { ctrl.downloadAndInstallUpdate() },
                        modifier = Modifier.fillMaxWidth(),
                        icon = { Icon(Icons.Rounded.Download, null) },
                        label = { Text("立即下载安装 v${upd.versionName}") },
                    )
                }
                if (upd.changelog.isNotBlank()) {
                    item {
                        Text(
                            upd.changelog,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(10.dp),
                        )
                    }
                }
            }
            item {
                FilledTonalButton(
                    onClick = {
                        ctrl.saveUpdateUrl(urlInput)
                        ctrl.checkForUpdate(silent = false)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = { Icon(Icons.Rounded.Refresh, null) },
                    label = { Text(if (ctrl.updateChecking) "检查中…" else "检查更新") },
                    secondaryLabel = { Text(ctrl.updateStatus, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item { ListSubHeader { Text("更新源 JSON / GitHub API") } }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (urlInput.isEmpty()) {
                        Text(
                            "粘贴 version.json 或 GitHub Releases API",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                        )
                    }
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                OutlinedButton(
                    onClick = {
                        ctrl.saveUpdateUrl(urlInput)
                        ctrl.toast("已保存更新源")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("保存更新源") },
                )
            }
        }
    }
}
