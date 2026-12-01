package com.lucafilippi.panelpath

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

object PanelPalette {
    val background = Color(0xFF0B0B0F)
    val surface = Color(0xFF141419)
    val raised = Color(0xFF1C1C23)
    val brand = Color(0xFFED1D24)
    val action = Color(0xFFB8141A)
    val accent = Color(0xFFFF7278)
    val ink = Color(0xFFF5F5F7)
    val muted = Color(0xFFA1A1AA)
    val track = Color(0xFF373741)
    val border = Color(0xFF2B2B35)
    val success = Color(0xFF34D399)
    val gold = Color(0xFFD4AF37)
    val editorial = Color(0xFF2D151C)
    val scrim = Color(0xE60B0B0F)
}

internal object PanelShape {
    val control = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(16.dp)
    val feature = RoundedCornerShape(22.dp)
}

private fun editorialType(size: Int, line: Int) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    textGeometricTransform = androidx.compose.ui.text.style.TextGeometricTransform(scaleX = .95f),
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = line.sp
)

internal val metricType = editorialType(38, 42).copy(fontFeatureSettings = "tnum")

private val panelTypography = Typography(
    displaySmall = editorialType(46, 49),
    headlineLarge = editorialType(38, 42),
    headlineMedium = editorialType(32, 37),
    headlineSmall = editorialType(26, 31),
    titleLarge = editorialType(22, 27)
)

@Composable internal fun panelActionColors() = ButtonDefaults.buttonColors(
    containerColor = PanelPalette.action,
    contentColor = Color.White
)

@Composable internal fun PanelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = PanelPalette.accent,
            onPrimary = PanelPalette.background,
            primaryContainer = PanelPalette.action,
            onPrimaryContainer = Color.White,
            secondary = PanelPalette.gold,
            onSecondary = PanelPalette.background,
            secondaryContainer = PanelPalette.editorial,
            onSecondaryContainer = PanelPalette.ink,
            tertiary = PanelPalette.success,
            background = PanelPalette.background,
            onBackground = PanelPalette.ink,
            surface = PanelPalette.surface,
            onSurface = PanelPalette.ink,
            surfaceVariant = PanelPalette.raised,
            onSurfaceVariant = PanelPalette.muted,
            surfaceContainer = PanelPalette.surface,
            surfaceContainerHigh = PanelPalette.raised,
            surfaceContainerHighest = PanelPalette.raised,
            outline = PanelPalette.muted,
            outlineVariant = PanelPalette.border,
            surfaceTint = PanelPalette.accent
        ),
        typography = panelTypography,
        shapes = Shapes(
            extraSmall = PanelShape.control,
            small = PanelShape.control,
            medium = PanelShape.card,
            large = PanelShape.feature,
            extraLarge = PanelShape.feature
        ),
        content = content
    )
}

@Composable fun PanelHeader(title: String, subtitle: String, onSettings: () -> Unit) {
    val strings = LocalContext.current.resources
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = PanelPalette.muted)
            }
        }
        FilledTonalIconButton(
            onClick = onSettings,
            modifier = Modifier.size(48.dp),
            shape = PanelShape.control
        ) {
            Icon(Icons.Outlined.Settings, contentDescription = strings.getString(R.string.ui_settings))
        }
    }
}

@Composable fun CoverArt(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val strings = LocalContext.current.resources
    val context = LocalContext.current
    val request = remember(context, url) {
        ImageRequest.Builder(context).data(url).crossfade(180).build()
    }
    var loaded by remember(request) { mutableStateOf(false) }
    Box(
        modifier.clip(PanelShape.control).background(
            Brush.linearGradient(listOf(PanelPalette.editorial, PanelPalette.raised, PanelPalette.background))
        ),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded) {
            Text(title.trim().take(1).uppercase(), style = MaterialTheme.typography.headlineLarge,
                color = PanelPalette.accent)
        }
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = request,
                contentDescription = strings.getString(R.string.ui_cover_324e9, title),
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
                onSuccess = { loaded = true },
                onError = { loaded = false }
            )
        }
    }
}

@Composable fun PanelProgress(value: Float, modifier: Modifier = Modifier, tint: Color = PanelPalette.brand) {
    val strings = LocalContext.current.resources
    val progress by animateFloatAsState(value.coerceIn(0f, 1f), tween(360), label = strings.getString(R.string.ui_reading_progress))
    LinearProgressIndicator(
        progress = { progress },
        modifier = modifier.height(6.dp),
        color = tint,
        trackColor = PanelPalette.track,
        gapSize = 0.dp,
        drawStopIndicator = {}
    )
}

@Composable fun SectionHeading(title: String, detail: String? = null) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        detail?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted,
                modifier = Modifier.widthIn(max = 144.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable internal fun EditorialPanel(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.fillMaxWidth().clip(PanelShape.feature)
            .background(Brush.horizontalGradient(listOf(PanelPalette.raised, PanelPalette.editorial)))
    ) {
        Canvas(Modifier.matchParentSize()) {
            val step = 8.dp.toPx()
            var x = size.width * .62f
            while (x < size.width) {
                var y = step / 2
                while (y < size.height) {
                    drawCircle(PanelPalette.brand.copy(alpha = .14f * x / size.width),
                        radius = 1.dp.toPx(), center = Offset(x, y))
                    y += step
                }
                x += step
            }
        }
        content()
    }
}

@Composable internal fun PanelLoading(label: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = PanelPalette.muted, style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = PanelPalette.accent, trackColor = PanelPalette.track)
        Spacer(Modifier.fillMaxWidth().height(80.dp).background(PanelPalette.raised, PanelShape.card))
    }
}

@Composable internal fun PanelNotice(message: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = PanelShape.card, color = PanelPalette.surface) {
        Text(message, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = PanelPalette.muted)
    }
}

@Composable internal fun ComicHero(title: String, image: String?, metadata: String) {
    EditorialPanel {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverArt(image, title, Modifier.widthIn(max = 190.dp).fillMaxWidth().aspectRatio(0.68f), ContentScale.Fit)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.headlineMedium)
                if (metadata.isNotBlank()) Text(metadata, color = PanelPalette.muted, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
