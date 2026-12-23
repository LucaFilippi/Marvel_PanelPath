package com.lucafilippi.panelpath

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lucafilippi.panelpath.data.Universe
import coil.compose.AsyncImage
import coil.request.ImageRequest

internal data class PanelColors(
    val background: Color,
    val surface: Color,
    val raised: Color,
    val brand: Color,
    val action: Color,
    val accent: Color,
    val ink: Color,
    val muted: Color,
    val track: Color,
    val border: Color,
    val success: Color,
    val gold: Color,
    val editorial: Color,
    val scrim: Color
)

private val marvelColors = PanelColors(
    background = Color(0xFF0B0B0F),
    surface = Color(0xFF16161C),
    raised = Color(0xFF202028),
    brand = Color(0xFFED1D24),
    action = Color(0xFFB8141A),
    accent = Color(0xFFFF7278),
    ink = Color(0xFFF5F5F7),
    muted = Color(0xFFB3B3BF),
    track = Color(0xFF373741),
    border = Color(0xFF32323D),
    success = Color(0xFF34D399),
    gold = Color(0xFFD4AF37),
    editorial = Color(0xFF3C1921),
    scrim = Color(0xE60B0B0F)
)

private val dcColors = PanelColors(
    background = Color(0xFF090D16),
    surface = Color(0xFF131D2D),
    raised = Color(0xFF1C2A40),
    brand = Color(0xFF0065E0),
    action = Color(0xFF0065E0),
    accent = Color(0xFF69ADFF),
    ink = Color(0xFFF1F5FC),
    muted = Color(0xFFB6C5DC),
    track = Color(0xFF263750),
    border = Color(0xFF30425B),
    success = Color(0xFF34D399),
    gold = Color(0xFFA7CDFF),
    editorial = Color(0xFF12345E),
    scrim = Color(0xE6090D16)
)

private val LocalPanelColors = staticCompositionLocalOf { marvelColors }
internal val PanelPalette: PanelColors
    @Composable get() = LocalPanelColors.current

internal fun colorsFor(universe: Universe) = when (universe) {
    Universe.MARVEL -> marvelColors
    Universe.DC -> dcColors
}

private val neutralLogo = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
private val dcLogo = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    0f, 0f, 1f, 0f, 0f,
    0.45f, 0.55f, 0f, 0f, 0f,
    1f, 0f, 0f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f
)))

@Composable internal fun PanelLogo(modifier: Modifier, universe: Universe? = null) {
    Image(painterResource(R.drawable.panelpath_logo), contentDescription = null, modifier = modifier,
        colorFilter = when (universe) {
            Universe.MARVEL -> null
            Universe.DC -> dcLogo
            null -> neutralLogo
        })
}

internal object PanelShape {
    val cover = RoundedCornerShape(6.dp)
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

internal val metricType = editorialType(34, 38).copy(fontFeatureSettings = "tnum")
internal val compactMetricType = editorialType(26, 30).copy(fontFeatureSettings = "tnum")

private fun panelText(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily.SansSerif, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight
)

private val panelTypography = Typography(
    displaySmall = editorialType(44, 48).copy(fontFeatureSettings = "tnum"),
    headlineLarge = editorialType(34, 39),
    headlineMedium = editorialType(30, 35),
    headlineSmall = editorialType(24, 29),
    titleLarge = editorialType(21, 26),
    titleMedium = panelText(16, 21, FontWeight.SemiBold),
    titleSmall = panelText(14, 19, FontWeight.SemiBold),
    bodyMedium = panelText(14, 20),
    bodySmall = panelText(13, 18),
    labelLarge = panelText(14, 19, FontWeight.Medium),
    labelMedium = panelText(13, 17, FontWeight.Medium),
    labelSmall = panelText(11, 15, FontWeight.Medium)
)

@Composable internal fun panelSearchColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = PanelPalette.surface,
    unfocusedContainerColor = PanelPalette.surface,
    focusedLeadingIconColor = PanelPalette.accent,
    unfocusedPlaceholderColor = PanelPalette.muted
)

@Composable internal fun panelActionColors() = ButtonDefaults.buttonColors(
    containerColor = PanelPalette.action,
    contentColor = Color.White
)

@Composable internal fun PanelTheme(universe: Universe? = null, content: @Composable () -> Unit) {
    val colors = universe?.let(::colorsFor) ?: marvelColors.copy(
        brand = dcColors.ink, accent = dcColors.ink, action = Color(0xFF374151), editorial = marvelColors.raised
    )
    CompositionLocalProvider(LocalPanelColors provides colors) {
        PanelMaterialTheme(content)
    }
}

@Composable private fun PanelMaterialTheme(content: @Composable () -> Unit) {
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
            outline = androidx.compose.ui.graphics.lerp(PanelPalette.raised, PanelPalette.muted, .61f),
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
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = if (LocalDensity.current.fontScale >= 1.3f)
                MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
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
    contentScale: ContentScale = ContentScale.Fit,
    cacheOnly: Boolean = false,
    shared: coil.compose.AsyncImagePainter? = null
) {
    val strings = LocalContext.current.resources
    val context = LocalContext.current
    val request = remember(context, url, cacheOnly) {
        ImageRequest.Builder(context).data(url).crossfade(180).apply {
            if (cacheOnly) networkCachePolicy(coil.request.CachePolicy.DISABLED)
        }.build()
    }
    var loaded by remember(request) { mutableStateOf(false) }
    val colors = PanelPalette
    val hasArt = loaded || shared?.state is coil.compose.AsyncImagePainter.State.Success
    Box(
        modifier.clip(PanelShape.cover).then(
            if (hasArt) Modifier.background(colors.background)
            else Modifier.background(remember(colors) {
                Brush.linearGradient(listOf(colors.editorial, colors.raised, colors.background))
            })
        ),
        contentAlignment = Alignment.Center
    ) {
        if (!hasArt) {
            Text(title.trim().take(1).uppercase(), style = MaterialTheme.typography.headlineSmall,
                maxLines = 1, color = colors.accent)
        }
        if (shared != null) {
            Image(shared, strings.getString(R.string.ui_cover_324e9, title), Modifier.matchParentSize(), contentScale = contentScale)
        } else if (!url.isNullOrBlank()) {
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
    val progress by animateFloatAsState(value.coerceIn(0f, 1f), tween(240), label = strings.getString(R.string.ui_reading_progress))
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
    val heading = MaterialTheme.typography.headlineSmall
    if (detail == null) {
        Text(title, Modifier.fillMaxWidth(), style = heading)
    } else if (LocalDensity.current.fontScale >= 1.2f ||
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 380) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = heading)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f), style = heading)
            Text(detail, Modifier.widthIn(max = 144.dp), style = MaterialTheme.typography.bodySmall,
                color = PanelPalette.muted, textAlign = TextAlign.End)
        }
    }
}

@Composable internal fun EditorialPanel(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val brand = PanelPalette.brand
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
                    drawCircle(brand.copy(alpha = .14f * x / size.width),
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
    Surface(modifier.fillMaxWidth(), shape = PanelShape.card, color = PanelPalette.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, PanelPalette.border)) {
        Text(message, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = PanelPalette.muted)
    }
}

// Both locations draw the same request, even on a cold cache.
@Composable internal fun rememberIssueCover(url: String?): coil.compose.AsyncImagePainter? {
    if (url.isNullOrBlank()) return null
    val context = LocalContext.current
    val width = with(androidx.compose.ui.platform.LocalDensity.current) { 190.dp.roundToPx() }
    return coil.compose.rememberAsyncImagePainter(remember(context, url, width) {
        ImageRequest.Builder(context).data(url).size(width, width * 3 / 2).crossfade(180).build()
    })
}

@Composable internal fun ComicHero(title: String, image: String?, metadata: String,
    shared: coil.compose.AsyncImagePainter? = null) {
    EditorialPanel {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverArt(image, title, Modifier.widthIn(max = 190.dp).fillMaxWidth().aspectRatio(0.68f), ContentScale.Fit, shared = shared)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.headlineMedium)
                if (metadata.isNotBlank()) Text(metadata, color = PanelPalette.muted, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
