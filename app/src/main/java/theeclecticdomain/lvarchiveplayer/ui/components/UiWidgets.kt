package theeclecticdomain.lvarchiveplayer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.ui.theme.BookmarkIconShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressShape
import theeclecticdomain.lvarchiveplayer.ui.theme.ProgressStyle
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun BookmarkShapedIconButton(
    shape: BookmarkIconShape,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val s = when (shape) {
        BookmarkIconShape.NONE -> null
        BookmarkIconShape.CIRCLE -> CircleShape
        BookmarkIconShape.ROUNDED -> RoundedCornerShape(14.dp)
        BookmarkIconShape.PILL -> RoundedCornerShape(50)
    }

    if (s == null) {
        IconButton(onClick = onClick) { icon() }
    } else {
        Box(
            modifier = Modifier
                .clip(s)
                .background(containerColor)
        ) {
            IconButton(onClick = onClick) {
                // Enforce icon tint via LocalContentColor by wrapping in Icon, but we already pass it
                icon()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)?,
    style: ProgressStyle,
    shape: ProgressShape,
    color: Color,
    modifier: Modifier = Modifier
) {
    val inactive = color.copy(alpha = 0.25f)
    val colors = SliderDefaults.colors(

            activeTrackColor = color,
            inactiveTrackColor = inactive,
            thumbColor = color,
            activeTickColor = color,
            inactiveTickColor = inactive
    )

    val cornerDp = when (shape) {
        ProgressShape.SQUARE -> 0.dp
        ProgressShape.ROUNDED -> 10.dp
        ProgressShape.PILL -> 999.dp
    }

    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        modifier = modifier,
        colors = colors,
        track = { sliderState ->
            when (style) {
                ProgressStyle.RECT -> RectTrack(
                    fraction = fraction(sliderState.value, sliderState.valueRange.start, sliderState.valueRange.endInclusive),
                    active = color,
                    inactive = inactive,
                    height = 10.dp,
                    corner = cornerDp
                )
                ProgressStyle.WAVY -> WavyTrack(
                    fraction = fraction(sliderState.value, sliderState.valueRange.start, sliderState.valueRange.endInclusive),
                    active = color,
                    inactive = inactive,
                    height = 16.dp,
                    amplitude = 5.dp,
                    wavelengthPx = 36f
                )
            }
        }
    )
}

private fun fraction(v: Float, a: Float, b: Float): Float {
    val denom = (b - a)
    if (denom == 0f) return 0f
    return ((v - a) / denom).coerceIn(0f, 1f)
}

@Composable
private fun RectTrack(
    fraction: Float,
    active: Color,
    inactive: Color,
    height: Dp,
    corner: Dp,
) {
    val h = height
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(h)
    ) {
        val radius = CornerRadius(corner.toPx(), corner.toPx())
        // inactive background
        drawRoundRect(
            color = inactive,
            topLeft = Offset.Zero,
            size = Size(size.width, size.height),
            cornerRadius = radius
        )
        // active portion
        drawRoundRect(
            color = active,
            topLeft = Offset.Zero,
            size = Size(size.width * fraction, size.height),
            cornerRadius = radius
        )
    }
}

@Composable
private fun WavyTrack(
    fraction: Float,
    active: Color,
    inactive: Color,
    height: Dp,
    amplitude: Dp,
    wavelengthPx: Float
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val midY = size.height / 2f
        val amp = amplitude.toPx().coerceAtLeast(1f)
        val wave = Path()
        val step = 4f
        var x = 0f
        wave.moveTo(0f, midY)
        while (x <= size.width + step) {
            val y = midY + (sin((2.0 * PI * x / wavelengthPx)).toFloat() * amp)
            wave.lineTo(x, y)
            x += step
        }

        // draw inactive wave (full)
        drawPath(
            path = wave,
            color = inactive,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6f)
        )

        // draw active wave (clipped to fraction)
        clipRect(right = size.width * fraction) {
            drawPath(
                path = wave,
                color = active,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6f)
            )
        }
    }
}
