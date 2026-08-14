package theeclecticdomain.lvarchiveplayer.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * Optional list-item animation hook.
 *
 * Some Compose versions/Gradle plugin combos used on low-end machines ship with
 * an older foundation API surface that does not expose `animateItemPlacement`.
 *
 * We keep the call-site API stable, but make the implementation a no-op for
 * maximum compatibility.
 */
fun Modifier.listItemAnim(): Modifier = this

@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Unified cover thumbnail used across the entire app.
 *
 * - Uses the provided coverUrl when available
 * - Falls back to archive.org services/img/<identifier>
 */
@Composable
fun CoverThumb(
    coverUrl: String?,
    fallbackIdentifier: String,
    sizeDp: Int,
    modifier: Modifier = Modifier
) {
    val primaryUrl = coverUrl?.takeIf { it.isNotBlank() }
    val fallbackUrl = if (fallbackIdentifier.startsWith("local_")) null else "https://archive.org/services/img/${fallbackIdentifier}"

    var attempt by remember(primaryUrl, fallbackIdentifier) { mutableIntStateOf(0) }
    var failedPrimary by remember(primaryUrl) { mutableStateOf(false) }
    var isLoading by remember(primaryUrl, fallbackIdentifier, attempt) { mutableStateOf(primaryUrl != null || fallbackUrl != null) }

    val activeUrl = when {
        primaryUrl == null -> fallbackUrl
        failedPrimary -> fallbackUrl
        else -> primaryUrl
    }

    val bustUrl = when {
        activeUrl == null -> null
        attempt == 0 -> activeUrl
        else -> "$activeUrl?retry=$attempt"
    }

    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(Color(0xFF111111))
    ) {
        if (bustUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(bustUrl)
                    .crossfade(true)
                    .listener(
                        onStart = { isLoading = true },
                        onSuccess = { _, _ -> isLoading = false },
                        onError = { _, _ ->
                            isLoading = false
                            if (primaryUrl != null && !failedPrimary) {
                                failedPrimary = true
                                attempt = 0
                            } else if (attempt < 3 && fallbackUrl != null) {
                                attempt += 1
                            }
                        }
                    )
                    .build(),
                contentDescription = "Cover",
                modifier = Modifier.matchParentSize()
            )
        }

        if (isLoading) {
            val t = rememberInfiniteTransition(label = "thumbPulse")
            val a by t.animateFloat(
                initialValue = 0.35f,
                targetValue = 0.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(900),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alpha"
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = a))
            )
        }

        if ((primaryUrl == null && fallbackUrl == null) || (primaryUrl != null && failedPrimary && attempt >= 3)) {
            Text(
                "No cover",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

/**
 * Unified list-row card for a book. Use everywhere a vertical list shows books.
 */
@Composable
fun BookRowCard(
    title: String,
    subtitle: String?,
    meta: String?,
    coverUrl: String?,
    fallbackIdentifier: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverThumb(
                coverUrl = coverUrl,
                fallbackIdentifier = fallbackIdentifier,
                sizeDp = 56
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
                if (!meta.isNullOrBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
    }
}

/**
 * Unified horizontal "thumbnail tile" for book strips (Authors preview rows, etc.).
 */
@Composable
fun BookThumbTile(
    title: String,
    coverUrl: String?,
    fallbackIdentifier: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(112.dp)
            .clickable { onClick() }
    ) {
        CoverThumb(
            coverUrl = coverUrl,
            fallbackIdentifier = fallbackIdentifier,
            sizeDp = 112,
            modifier = Modifier.clip(MaterialTheme.shapes.large)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Standard "View all" tile shown at the start of author horizontal strips.
 */
@Composable
fun ViewAllTile(
    label: String = "View all",
    onClick: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .width(112.dp)
            .height(152.dp)
            .clickable { onClick() },
        shape = MaterialTheme.shapes.large
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Simple section header used across screens for consistency.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(vertical = 4.dp)
    )
}


@Composable
fun ErrorState(
    title: String,
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onRetry) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Retry")
            }
        }
    }
}

@Composable
fun SkeletonBookRow(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "rowPulse")
    val a by t.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "alpha"
    )
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = a))
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth(0.85f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = a))
                )
                Box(
                    Modifier
                        .fillMaxWidth(0.55f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = a))
                )
                Box(
                    Modifier
                        .fillMaxWidth(0.35f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = a))
                )
            }
        }
    }
}

@Composable
fun SkeletonBookRowList(count: Int = 8) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) { SkeletonBookRow() }
    }
}
