package com.gemini.purplereader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import kotlin.math.abs

@Composable
private fun StepDots(step: Int, total: Int = 4) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Spacer(Modifier.weight(1f))
        repeat(total) { idx ->
            val active = idx == step
            val w by animateDpAsState(
                targetValue = if (active) 20.dp else 6.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "stepDotW",
            )
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(w)
                    .clip(CircleShape)
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else if (idx < step) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else Color.White.copy(alpha = 0.2f),
                    ),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun BreathingBrandEmblem() {
    val inf = rememberInfiniteTransition(label = "brandPulse")
    val pulse by inf.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(66.dp)) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0x66CBB2FF), Color(0x00CBB2FF))
                    )
                ),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF7B4FC2), Color(0xFF9F4B86))
                    )
                )
                .border(1.5.dp, Color(0x88EBDFFF), CircleShape),
        ) {
            Icon(
                Icons.Rounded.AutoStories,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun MorphingWatchPreview(isRound: Boolean) {
    val corner by animateDpAsState(
        targetValue = if (isRound) 44.dp else 16.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "watchCorner",
    )
    val w by animateDpAsState(
        targetValue = if (isRound) 86.dp else 76.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watchW",
    )
    val h by animateDpAsState(
        targetValue = if (isRound) 86.dp else 92.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watchH",
    )
    val innerPad by animateDpAsState(
        targetValue = if (isRound) 13.dp else 6.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watchPad",
    )

    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(6.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = w, height = h)
                    .clip(RoundedCornerShape(corner))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF281940), Color(0xFF0E0916))
                        )
                    )
                    .border(2.dp, Color(0xAADFCCFF), RoundedCornerShape(corner))
                    .padding(horizontal = innerPad, vertical = 12.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.55f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color(0xAAEBDFFF)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF4B3370)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF2B213C)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.75f)
                            .height(9.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF231A31)),
                    )
                }
            }
            // Side digital crown nub
            Box(
                modifier = Modifier
                    .padding(start = 1.dp)
                    .size(width = 4.dp, height = 18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xAADFCCFF)),
            )
        }
    }
}

@Composable
private fun TipMicroCard(
    icon: ImageVector,
    tint: Color,
    badgeBg: Color,
    text: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xCC1B1526))
            .border(1.dp, Color(0x22DFCCFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(badgeBg),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = Color(0xFFEBE4F5),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun OnboardingScreen(
    ctrl: ReaderController,
    onFinish: () -> Unit,
    onDecline: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    fun goStep(next: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        step = next
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF331D54), Color(0xFF120B1C), Color.Black),
                    radius = 400f,
                )
            ),
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInHorizontally { it / 3 } + fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith
                        (slideOutHorizontally { -it / 3 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 3 } + fadeOut())
                }
            },
            label = "onboardingStep",
        ) { currentStep ->
            val listState = rememberTransformingLazyColumnState()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = ctrl.listContentPadding(contentPadding),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (currentStep) {
                        0 -> {
                            item { StepDots(0) }
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    BreathingBrandEmblem()
                                    Text(
                                        "紫阅阅读",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                    )
                                    Text(
                                        "手表上的小说 · 漫画 · 听书",
                                        color = Color(0xFFCBB2FF),
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0xCC1B1526))
                                        .border(1.dp, Color(0x28DFCCFF), RoundedCornerShape(16.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        "用户协议与免责声明",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                    )
                                    Text(
                                        "仅本地存储阅读进度与缓存，不收集隐私；书源内容归原站点所有，仅限个人学习与阅读使用。",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.5.sp,
                                    )
                                }
                            }
                            item {
                                Button(
                                    onClick = { goStep(1) },
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = { Icon(Icons.Rounded.CheckCircle, null) },
                                    label = {
                                        Text("同意并开启", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                    },
                                )
                            }
                            item {
                                OutlinedButton(
                                    onClick = onDecline,
                                    modifier = Modifier.fillMaxWidth(),
                                    label = {
                                        Text(
                                            if (ctrl.onboarded) "取消返回" else "不同意并退出",
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                            }
                        }

                        1 -> {
                            item { StepDots(1) }
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        "选择表盘形态",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                    )
                                    Text(
                                        "系统识别：${if (ctrl.detectedRoundWatch) "圆形" else "方形"} · 边距即时生效",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.5.sp,
                                    )
                                }
                            }
                            item { MorphingWatchPreview(isRound = ctrl.isRoundWatch) }
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (!ctrl.isRoundWatch) {
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                ctrl.updateWatchShape(false)
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = { Text("方形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                ctrl.updateWatchShape(true)
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = { Text("圆形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                        )
                                    } else {
                                        FilledTonalButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                ctrl.updateWatchShape(false)
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = { Text("方形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                        )
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                ctrl.updateWatchShape(true)
                                            },
                                            modifier = Modifier.weight(1f),
                                            label = { Text("圆形表盘", fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                        )
                                    }
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { goStep(0) },
                                        modifier = Modifier.weight(1f),
                                        label = { Text("上一步", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                    )
                                    Button(
                                        onClick = { goStep(2) },
                                        modifier = Modifier.weight(1f),
                                        label = { Text("下一步", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                    )
                                }
                            }
                        }

                        2 -> {
                            item { StepDots(2) }
                            item {
                                Text(
                                    "调节界面缩放",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            item {
                                // Live miniature PurpleRead book card preview
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF33204E), Color(0xFF191324))
                                            )
                                        )
                                        .border(1.dp, Color(0x38DFCCFF), RoundedCornerShape(18.dp))
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CoverAvatar("紫", null, Modifier.size(34.dp, 42.dp))
                                    Spacer(Modifier.width(9.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "紫阅阅读 · 实时预览",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "当前缩放 ${(ctrl.uiScale * 100).toInt()}% · 所见即所得",
                                            color = Color(0xFFCBB2FF),
                                            fontSize = 10.5.sp,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            item {
                                Slider(
                                    value = ctrl.uiScale,
                                    onValueChange = { ctrl.updateUiScale(it) },
                                    valueRange = 0.75f..1.35f,
                                    steps = 11,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(0.85f to "85%", 1.0f to "100%", 1.15f to "115%").forEach { (preset, label) ->
                                        val active = abs(ctrl.uiScale - preset) < 0.03f
                                        if (active) {
                                            Button(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    ctrl.updateUiScale(preset)
                                                },
                                                modifier = Modifier.weight(1f),
                                                label = { Text(label, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                            )
                                        } else {
                                            FilledTonalButton(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    ctrl.updateUiScale(preset)
                                                },
                                                modifier = Modifier.weight(1f),
                                                label = { Text(label, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                            )
                                        }
                                    }
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { goStep(1) },
                                        modifier = Modifier.weight(1f),
                                        label = { Text("上一步", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                    )
                                    Button(
                                        onClick = { goStep(3) },
                                        modifier = Modifier.weight(1f),
                                        label = { Text("下一步", maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                    )
                                }
                            }
                        }

                        else -> {
                            item { StepDots(3) }
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        "准备就绪",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                    )
                                    Text(
                                        "${if (ctrl.isRoundWatch) "圆形" else "方形"}表盘 · 缩放 ${(ctrl.uiScale * 100).toInt()}%",
                                        color = Color(0xFFCBB2FF),
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                            item {
                                TipMicroCard(
                                    icon = Icons.Rounded.TouchApp,
                                    tint = Color(0xFFCBB2FF),
                                    badgeBg = Color(0xFF352452),
                                    text = "正文轻点翻页 · 长按调字号/主题",
                                )
                            }
                            item {
                                TipMicroCard(
                                    icon = Icons.Rounded.Headphones,
                                    tint = Color(0xFF9CE2FF),
                                    badgeBg = Color(0xFF1A3647),
                                    text = "息屏后台听书 · 睡前定时关闭",
                                )
                            }
                            item {
                                TipMicroCard(
                                    icon = Icons.Rounded.ZoomIn,
                                    tint = Color(0xFFFFB2C8),
                                    badgeBg = Color(0xFF4A2033),
                                    text = "漫画双指缩放 · 双端断点记忆",
                                )
                            }
                            item {
                                TipMicroCard(
                                    icon = Icons.Rounded.ChevronRight,
                                    tint = Color(0xFFFFD89C),
                                    badgeBg = Color(0xFF42311A),
                                    text = "右滑边缘返回 · 表冠顺滑滚动",
                                )
                            }
                            item {
                                TipMicroCard(
                                    icon = Icons.Rounded.Feedback,
                                    tint = Color(0xFF9EE7C2),
                                    badgeBg = Color(0xFF1D3A2F),
                                    text = "遇到问题？设置 → 问题反馈免登录直达",
                                )
                            }
                            item {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onFinish()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = { Icon(Icons.Rounded.AutoAwesome, null) },
                                    label = {
                                        Text("开启阅读之旅", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                    },
                                )
                            }
                            item {
                                OutlinedButton(
                                    onClick = { goStep(2) },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("上一步", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
