package theeclecticdomain.lvarchiveplayer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogComponentReadiness
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadinessPhase
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadinessState

@Composable
internal fun CatalogReadinessBanner(
    state: CatalogReadinessState,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    if (state.isReady) return

    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!state.isFailed) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (state.phase) {
                            CatalogReadinessPhase.Idle -> "Catalogs starting"
                            CatalogReadinessPhase.Preparing -> "Catalogs preparing"
                            CatalogReadinessPhase.Ready -> "Catalogs ready"
                            CatalogReadinessPhase.Failed -> "Catalog preparation failed"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!state.isFailed) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CatalogStatusChip(label = "Audiobooks", status = state.audiobooks)
                CatalogStatusChip(label = "Books", status = state.books)
            }

            if (state.isFailed) {
                state.error?.takeIf { it.isNotBlank() }?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "Search and browse may be incomplete until the bundled database files are readable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onRetry != null) {
                    Spacer(Modifier.height(2.dp))
                    TextButton(onClick = onRetry) {
                        Text("Retry catalog prep")
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogStatusChip(label: String, status: CatalogComponentReadiness) {
    AssistChip(
        onClick = {},
        label = {
            Text(
                text = "$label: ${statusLabel(status)}",
                style = MaterialTheme.typography.labelSmall
            )
        }
    )
}

private fun statusLabel(status: CatalogComponentReadiness): String = when (status) {
    CatalogComponentReadiness.Waiting -> "waiting"
    CatalogComponentReadiness.Preparing -> "preparing"
    CatalogComponentReadiness.Ready -> "ready"
    CatalogComponentReadiness.Failed -> "failed"
}
