package com.gemini.purplereader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import kotlin.math.abs

@Composable
fun OnboardingScreen(
    ctrl: ReaderController,
    onFinish: () -> Unit,
    onDecline: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            if (targetState > initialState) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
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
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    "紫阅阅读",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                )
                                Text(
                                    "新手引导 · 1/4",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    "《用户协议与免责声明》",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    "• 仅本地存储阅读进度与缓存，不收集个人隐私数据。",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                )
                                Text(
                                    "• 书源内容归原站点与作者所有，仅限个人学习与阅读使用。",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                )
                                Text(
                                    "• 点击「同意并继续」即表示已阅读并接受上述条款。",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                )
                            }
                        }
                        item {
                            Button(
                                onClick = { step = 1 },
                                modifier = Modifier.fillMaxWidth(),
                                icon = { Icon(Icons.Rounded.CheckCircle, null) },
                                label = {
                                    Text(
                                        "同意并继续",
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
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
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    "表盘形态 · 2/4",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    "系统识别：${if (ctrl.detectedRoundWatch) "圆形表盘" else "方形表盘"}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        item {
                            val active = !ctrl.isRoundWatch
                            if (active) {
                                Button(
                                    onClick = { ctrl.updateWatchShape(false) },
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = { Icon(Icons.Rounded.CropSquare, null) },
                                    label = { Text("方形表盘", maxLines = 1) },
                                    secondaryLabel = { Text("OPPO Watch 等 · 充分利用全屏宽度", maxLines = 1) },
                                )
                            } else {
                                FilledTonalButton(
                                    onClick = { ctrl.updateWatchShape(false) },
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = { Icon(Icons.Rounded.CropSquare, null) },
                                    label = { Text("方形表盘", maxLines = 1) },
                                    secondaryLabel = { Text("OPPO Watch 等 · 充分利用全屏宽度", maxLines = 1) },
                                )
                            }
                        }
                        item {
                            val active = ctrl.isRoundWatch
                            if (active) {
                                Button(
                                    onClick = { ctrl.updateWatchShape(true) },
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = { Icon(Icons.Rounded.Watch, null) },
                                    label = { Text("圆形表盘", maxLines = 1) },
                                    secondaryLabel = { Text("圆表设备 · 增大边缘防裁切留白", maxLines = 1) },
                                )
                            } else {
                                FilledTonalButton(
                                    onClick = { ctrl.updateWatchShape(true) },
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = { Icon(Icons.Rounded.Watch, null) },
                                    label = { Text("圆形表盘", maxLines = 1) },
                                    secondaryLabel = { Text("圆表设备 · 增大边缘防裁切留白", maxLines = 1) },
                                )
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .border(
                                            width = 2.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = if (ctrl.isRoundWatch) CircleShape else RoundedCornerShape(6.dp),
                                        ),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (ctrl.isRoundWatch) "已应用圆表边距（左右 18dp）"
                                    else "已应用方表边距（左右 8dp）",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.5.sp,
                                )
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { step = 0 },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            "上一步",
                                            maxLines = 1,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                                Button(
                                    onClick = { step = 2 },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            "下一步",
                                            maxLines = 1,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    2 -> {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "界面缩放 · 3/4",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                )
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    "当前缩放 ${(ctrl.uiScale * 100).toInt()}%",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                )
                                Text(
                                    "天地玄黄，宇宙洪荒。拖动下方滑块可实时预览按钮与文字大小。",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                )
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                listOf(0.85f to "85%", 1.0f to "100%", 1.15f to "115%").forEach { (preset, label) ->
                                    val active = abs(ctrl.uiScale - preset) < 0.03f
                                    if (active) {
                                        Button(
                                            onClick = { ctrl.updateUiScale(preset) },
                                            modifier = Modifier.weight(1f),
                                            label = {
                                                Text(
                                                    label,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            },
                                        )
                                    } else {
                                        FilledTonalButton(
                                            onClick = { ctrl.updateUiScale(preset) },
                                            modifier = Modifier.weight(1f),
                                            label = {
                                                Text(
                                                    label,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { step = 1 },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            "上一步",
                                            maxLines = 1,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                                Button(
                                    onClick = { step = 3 },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            "下一步",
                                            maxLines = 1,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    else -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    "准备就绪 · 4/4",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    "表盘：${if (ctrl.isRoundWatch) "圆形" else "方形"} · 缩放：${(ctrl.uiScale * 100).toInt()}%",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("操作小贴士", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("• 右滑返回，表冠或滑动浏览列表", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Text("• 阅读正文长按呼出菜单与听书", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Text("• 漫画支持双指缩放与单指拖拽", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Text("• 选章下载长按首尾可快速连选", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                        item {
                            Button(
                                onClick = onFinish,
                                modifier = Modifier.fillMaxWidth(),
                                icon = { Icon(Icons.Rounded.AutoAwesome, null) },
                                label = {
                                    Text(
                                        "开始使用",
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                },
                            )
                        }
                        item {
                            OutlinedButton(
                                onClick = { step = 2 },
                                modifier = Modifier.fillMaxWidth(),
                                label = {
                                    Text(
                                        "上一步",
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
