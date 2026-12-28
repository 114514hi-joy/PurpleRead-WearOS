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
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlin.math.abs

@Composable
private fun BreathingBrandEmblem(compact: Boolean = true) {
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
    val outer = if (compact) 36.dp else 52.dp
    val inner = if (compact) 30.dp else 42.dp
    val iconSz = if (compact) 16.dp else 21.dp
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(outer)) {
        Box(
            modifier = Modifier
                .size(outer)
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
                .size(inner)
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
                modifier = Modifier.size(iconSz),
            )
        }
    }
}

@Composable
private fun MorphingWatchPreview(isRound: Boolean) {
    val corner by animateDpAsState(
        targetValue = if (isRound) 26.dp else 11.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "watchCorner",
    )
    val w by animateDpAsState(
        targetValue = if (isRound) 50.dp else 44.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watchW",
    )
    val h by animateDpAsState(
        targetValue = if (isRound) 50.dp else 52.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watchH",
    )
    val innerPad by animateDpAsState(
        targetValue = if (isRound) 8.dp else 4.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "watchPad",
    )

    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(3.dp))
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
                    .border(1.6.dp, Color(0xAADFCCFF), RoundedCornerShape(corner))
                    .padding(horizontal = innerPad, vertical = 7.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.5.dp),
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.55f)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(Color(0xAAEBDFFF)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF4B3370)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF2B213C)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.75f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF231A31)),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .padding(start = 1.dp)
                    .size(width = 3.dp, height = 11.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xAADFCCFF)),
            )
        }
    }
}

@Composable
private fun OnboardingTipRow(
    icon: ImageVector,
    tint: Color,
    badgeBg: Color,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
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
            text = text,
            color = Color(0xFFEBE4F5),
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            maxLines = 2,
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
            val spec = rememberTransformationSpec()

            ScreenScaffold(
                scrollState = listState,
                edgeButton = {
                    when (currentStep) {
                        0 -> EdgeButton(
                            onClick = { goStep(1) },
                            buttonSize = EdgeButtonSize.Small,
                        ) {
                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("同意并开启", fontSize = 12.sp, maxLines = 1)
                        }
                        1 -> EdgeButton(
                            onClick = { goStep(2) },
                            buttonSize = EdgeButtonSize.Small,
                        ) {
                            Text("下一步", fontSize = 12.sp, maxLines = 1)
                            Spacer(Modifier.width(3.dp))
                            Icon(Icons.Rounded.ArrowForward, null, modifier = Modifier.size(15.dp))
                        }
                        2 -> EdgeButton(
                            onClick = { goStep(3) },
                            buttonSize = EdgeButtonSize.Small,
                        ) {
                            Text("下一步", fontSize = 12.sp, maxLines = 1)
                            Spacer(Modifier.width(3.dp))
                            Icon(Icons.Rounded.ArrowForward, null, modifier = Modifier.size(15.dp))
                        }
                        else -> EdgeButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFinish()
                            },
                            buttonSize = EdgeButtonSize.Medium,
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("开启阅读", maxLines = 1)
                        }
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = if (currentStep in 0..2) {
                        PaddingValues(
                            top = contentPadding.calculateTopPadding(),
                            bottom = contentPadding.calculateBottomPadding(),
                            start = ctrl.horizontalInsetDp().dp,
                            end = ctrl.horizontalInsetDp().dp,
                        )
                    } else {
                        ctrl.listContentPadding(contentPadding, hasEdgeButton = true)
                    },
                    verticalArrangement = Arrangement.spacedBy(if (currentStep in 0..2) 3.dp else 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .wearItemTransform(this, spec)
                                .padding(vertical = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LinearProgressIndicator(
                                progress = { (currentStep + 1) / 4f },
                                modifier = Modifier
                                    .fillMaxWidth(0.42f)
                                    .height(3.5.dp),
                            )
                        }
                    }

                    when (currentStep) {
                        0 -> {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wearItemTransform(this, spec)
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    BreathingBrandEmblem(compact = true)
                                    Spacer(Modifier.width(7.dp))
                                    Column {
                                        Text(
                                            "紫阅阅读",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                        )
                                        Text(
                                            "小说 · 漫画 · 听书",
                                            color = Color(0xFFCBB2FF),
                                            fontSize = 10.sp,
                                        )
                                    }
                                }
                            }
                            item {
                                TitleCard(
                                    onClick = {},
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .transformedHeight(this, spec),
                                    transformation = SurfaceTransformation(spec),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xCC1F172D)),
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                                    title = {
                                        Text(
                                            "用户协议与免责声明",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                    },
                                ) {
                                    Text(
                                        "仅本地存储缓存，不收集隐私；书源归原站所有，限个人学习阅读。",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp,
                                    )
                                }
                            }
                            item {
                                TextButton(
                                    onClick = onDecline,
                                    modifier = Modifier
                                        .height(26.dp)
                                        .wearItemTransform(this, spec),
                                ) {
                                    Text(
                                        if (ctrl.onboarded) "取消返回" else "暂不开启",
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        1 -> {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wearItemTransform(this, spec),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        "表盘形态 · 识别为${if (ctrl.detectedRoundWatch) "圆形" else "方形"}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                            item {
                                Box(modifier = Modifier.wearItemTransform(this, spec)) {
                                    MorphingWatchPreview(isRound = ctrl.isRoundWatch)
                                }
                            }
                            item {
                                SegmentedToggleGroup(
                                    options = listOf("方形", "圆形"),
                                    selectedIndex = if (ctrl.isRoundWatch) 1 else 0,
                                    onSelect = { idx ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        ctrl.updateWatchShape(idx == 1)
                                    },
                                    modifier = Modifier.wearItemTransform(this, spec),
                                    height = 36.dp,
                                )
                            }
                            item {
                                TextButton(
                                    onClick = { goStep(0) },
                                    modifier = Modifier
                                        .height(24.dp)
                                        .wearItemTransform(this, spec),
                                ) {
                                    Text(
                                        "‹ 上一步",
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        2 -> {
                            item {
                                Text(
                                    "界面缩放 · ${(ctrl.uiScale * 100).toInt()}%",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wearItemTransform(this, spec),
                                )
                            }
                            item {
                                Slider(
                                    value = ctrl.uiScale,
                                    onValueChange = { ctrl.updateUiScale(it) },
                                    valueRange = 0.75f..1.35f,
                                    steps = 11,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .wearItemTransform(this, spec),
                                )
                            }
                            item {
                                val presets = listOf(0.85f, 1.0f, 1.15f)
                                val activeIdx = presets.indexOfFirst { abs(ctrl.uiScale - it) < 0.03f }
                                SegmentedToggleGroup(
                                    options = listOf("85%", "100%", "115%"),
                                    selectedIndex = activeIdx,
                                    onSelect = { idx ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        ctrl.updateUiScale(presets[idx])
                                    },
                                    modifier = Modifier.wearItemTransform(this, spec),
                                    height = 36.dp,
                                )
                            }
                            item {
                                TextButton(
                                    onClick = { goStep(1) },
                                    modifier = Modifier
                                        .height(24.dp)
                                        .wearItemTransform(this, spec),
                                ) {
                                    Text(
                                        "‹ 上一步",
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        else -> {
                            item {
                                ListHeader(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .transformedHeight(this, spec),
                                    transformation = SurfaceTransformation(spec),
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            "准备就绪",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                        )
                                        Text(
                                            "${if (ctrl.isRoundWatch) "圆形" else "方形"}表盘 · ${(ctrl.uiScale * 100).toInt()}%",
                                            color = Color(0xFFCBB2FF),
                                            fontSize = 10.5.sp,
                                        )
                                    }
                                }
                            }
                            val tips = listOf(
                                Triple(Icons.Rounded.TouchApp, Color(0xFFCBB2FF) to Color(0xFF352452), "正文轻点翻页 · 长按调字号与主题"),
                                Triple(Icons.Rounded.Headphones, Color(0xFF9CE2FF) to Color(0xFF1A3647), "息屏后台听书 · 睡前定时关闭"),
                                Triple(Icons.Rounded.ZoomIn, Color(0xFFFFB2C8) to Color(0xFF4A2033), "漫画双指缩放 · 双端断点记忆"),
                                Triple(Icons.Rounded.ChevronRight, Color(0xFFFFD89C) to Color(0xFF42311A), "右滑边缘返回 · 表冠顺滑滚动"),
                                Triple(Icons.Rounded.Feedback, Color(0xFF9EE7C2) to Color(0xFF1D3A2F), "设置 → 问题反馈，免登录直达官网"),
                            )
                            tips.forEach { (icon, colors, desc) ->
                                item {
                                    Card(
                                        onClick = {},
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .transformedHeight(this, spec),
                                        transformation = SurfaceTransformation(spec),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xCC1B1526)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        OnboardingTipRow(
                                            icon = icon,
                                            tint = colors.first,
                                            badgeBg = colors.second,
                                            text = desc,
                                        )
                                    }
                                }
                            }
                            item {
                                OutlinedButton(
                                    onClick = { goStep(2) },
                                    modifier = Modifier
                                        .fillMaxWidth(0.65f)
                                        .transformedHeight(this, spec),
                                    transformation = SurfaceTransformation(spec),
                                    label = {
                                        Text(
                                            "上一步",
                                            fontSize = 11.sp,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
