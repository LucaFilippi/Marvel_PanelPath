package com.lucafilippi.panelpath

import android.content.res.Resources
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*

internal fun RatingCategory.label(strings: Resources) = strings.getString(when (this) {
    RatingCategory.OVERALL -> R.string.ratings_overall
    RatingCategory.STORY -> R.string.ratings_story
    RatingCategory.INTERIOR -> R.string.ratings_interior
    RatingCategory.COVER -> R.string.ratings_cover
})

@Composable internal fun DetailedRatingCard(
    saved: SavedIssue?, remote: CatalogIssue? = null, shared: coil.compose.AsyncImagePainter? = null,
    onRate: (RatingCategory, Int?) -> Unit
) {
    val strings = LocalContext.current.resources
    val title = saved?.title ?: remote?.officialTitle().orEmpty()
    val cover = saved.displayedCover(remote)
    val variant = saved?.coverVariant ?: remote?.variant
    val count = RatingCategory.entries.count { saved?.score(it) != null }
    Card(shape = PanelShape.card, border = BorderStroke(1.dp, PanelPalette.border),
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(PanelPalette.editorial, PanelPalette.surface)))
            .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!cover.isNullOrBlank()) CoverArt(cover, title, Modifier.size(50.dp, 74.dp), ContentScale.Fit, shared = shared)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(strings.getString(R.string.ratings_your), style = MaterialTheme.typography.labelLarge,
                    color = PanelPalette.accent, fontWeight = FontWeight.Bold)
                if (!variant.isNullOrBlank()) Text(variant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (count == 0) strings.getString(R.string.ratings_empty)
                    else strings.getString(R.string.ratings_progress, count),
                    style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            RatingRows(saved, if (saved == null) remote?.credits else saved.mergeCredits(remote?.credits, remote?.variant), onRate)
        }
    }
}

@Composable internal fun RatingRows(issue: SavedIssue?, credits: List<CreatorCredit>?, onRate: (RatingCategory, Int?) -> Unit) {
    val strings = LocalContext.current.resources
    RatingCategory.entries.forEach { category ->
        val score = issue?.score(category)
        val label = category.label(strings)
        val names = credits.orEmpty().filter { it.category() == category }.map { it.name }.distinct().joinToString(", ")
        if (category != RatingCategory.OVERALL) HorizontalDivider(color = PanelPalette.border)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(names, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
            Text(score?.let { "$it / 5" } ?: "—", style = MaterialTheme.typography.labelLarge,
                color = if (score == null) PanelPalette.muted else PanelPalette.gold)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for (value in 1..5) {
                val filled = score != null && value <= score
                val tint by animateColorAsState(if (filled) PanelPalette.gold else PanelPalette.muted, label = label)
                IconButton(onClick = { onRate(category, value) },
                    modifier = Modifier.weight(1f).semantics { selected = score == value }) {
                    Icon(if (filled) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        "$label · ${strings.getString(R.string.ui_stars, value)}", Modifier.size(28.dp), tint = tint)
                }
            }
            IconButton(onClick = { onRate(category, 0) }, modifier = Modifier.weight(1f).semantics {
                contentDescription = "$label · ${strings.getString(R.string.ui_0_stars)}"
                selected = score == 0
            }) {
                Text("0", color = if (score == 0) PanelPalette.gold else PanelPalette.muted, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { onRate(category, null) }, enabled = score != null, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Close, "$label · ${strings.getString(R.string.ui_clear_rating)}", Modifier.size(18.dp))
            }
        }
    }
}
