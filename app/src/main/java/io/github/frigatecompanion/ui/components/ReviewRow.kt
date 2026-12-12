package io.github.frigatecompanion.ui.components

import io.github.frigatecompanion.plural
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import io.github.frigatecompanion.str
import io.github.frigatecompanion.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.frigatecompanion.data.ReviewSegment
import io.github.frigatecompanion.data.Severity
import io.github.frigatecompanion.data.prettyCameraName

/** "Pessoa e carro" / "João (Pessoa)"; vazio vira "Alerta"/"Detecção". */
fun reviewSubject(item: ReviewSegment): String {
    val labels = item.labels.map(Labels::name)
    val what = when {
        labels.isEmpty() -> str(if (item.severity == Severity.ALERT) R.string.alert else R.string.detection)
        labels.size == 1 -> labels[0]
        else -> labels.mapIndexed { i, l -> if (i == 0) l else l.lowercase() }
            .let { str(R.string.list_and, it.dropLast(1).joinToString(", "), it.last()) }
    }
    val who = item.subLabels.takeIf { it.isNotEmpty() }?.joinToString(", ")
    return if (who != null) "$who ($what)" else what
}

/** Linha da lista de revisão. Itens já revistos ficam esmaecidos. */
@Composable
fun ReviewRow(
    item: ReviewSegment,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onToggleReviewed: () -> Unit,
) {
    val dim = if (item.reviewed) 0.6f else 1f
    val reviewedState = stringResource(if (item.reviewed) R.string.reviewed else R.string.not_reviewed)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = reviewedState }
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 120.dp, height = 68.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .alpha(dim),
        ) {
            if (thumbnailUrl != null) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            Modifier.weight(1f).alpha(dim),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!item.reviewed) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                item.labels.take(3).forEach { label ->
                    Icon(
                        Labels.icon(label),
                        contentDescription = null,
                        tint = Labels.color(label),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    reviewSubject(item),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (item.reviewed) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(prettyCameraName(item.camera), style = MaterialTheme.typography.bodySmall)
            Text(
                "${formatTime(item.startTime)} · ${formatDuration(item.startTime, item.endTime)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.zones.isNotEmpty()) {
                Text(
                    item.zones.joinToString { prettyCameraName(it) },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onToggleReviewed) {
            Icon(
                if (item.reviewed) Icons.Filled.RemoveDone else Icons.Filled.Done,
                contentDescription = stringResource(if (item.reviewed) R.string.mark_unreviewed else R.string.mark_reviewed),
            )
        }
    }
}
