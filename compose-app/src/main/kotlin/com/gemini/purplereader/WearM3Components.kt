package com.gemini.purplereader

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.ButtonGroup
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextToggleButton
import androidx.wear.compose.material3.TextToggleButtonDefaults
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

internal fun Modifier.wearItemTransform(
    scope: TransformingLazyColumnItemScope,
    spec: TransformationSpec,
): Modifier {
    val surfaceTransformation = scope.SurfaceTransformation(spec)
    return this
        .transformedHeight(scope, spec)
        .graphicsLayer {
            with(surfaceTransformation) {
                applyContainerTransformation()
            }
        }
}

@Composable
internal fun SegmentedToggleGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
) {
    ButtonGroup(
        modifier = modifier.fillMaxWidth(),
        spacing = 4.dp,
    ) {
        options.forEachIndexed { idx, label ->
            val interactionSource = remember { MutableInteractionSource() }
            TextToggleButton(
                checked = idx == selectedIndex,
                onCheckedChange = { onSelect(idx) },
                modifier = Modifier
                    .height(height)
                    .weight(1f)
                    .animateWidth(interactionSource),
                interactionSource = interactionSource,
                shapes = TextToggleButtonDefaults.animatedShapes(),
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
