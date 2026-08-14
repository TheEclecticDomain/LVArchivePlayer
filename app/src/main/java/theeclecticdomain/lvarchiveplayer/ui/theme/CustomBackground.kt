package theeclecticdomain.lvarchiveplayer.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun CustomImageBackground(
    uriString: String?,
    modifier: Modifier = Modifier,
    blurDp: androidx.compose.ui.unit.Dp = 8.dp,
    scrimColor: Color
) {
    if (uriString.isNullOrBlank()) return

    Box(modifier.then(Modifier.fillMaxSize())) {
        AsyncImage(
            model = uriString,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(blurDp)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
        )
    }
}
