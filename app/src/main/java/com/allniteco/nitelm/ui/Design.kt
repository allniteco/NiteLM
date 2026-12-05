package com.allniteco.nitelm.ui

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.drawscope.translate
import androidx.core.view.WindowCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.style.TextOverflow
import com.allniteco.nitelm.R
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.ThemeChoice

private val Light = lightColorScheme(
    primary = Color(0xFF344C9C), onPrimary = Color.White,
    secondary = Color(0xFF555555), onSecondary = Color.White,
    tertiary = Color(0xFF5C5C5C), onTertiary = Color.White,
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF181818),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF181818),
    onSurfaceVariant = Color(0xFF555555), outline = Color(0xFF747474),
    outlineVariant = Color(0xFFDDDDDD), surfaceTint = Color.Transparent,
    surfaceVariant = Color(0xFFF0F0F0), primaryContainer = Color(0xFFDEE5FF), onPrimaryContainer = Color(0xFF162758),
    secondaryContainer = Color(0xFFECECEC), onSecondaryContainer = Color(0xFF263454),
    tertiaryContainer = Color(0xFFEFEFEF), onTertiaryContainer = Color(0xFF39275E),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF0F0F0), surfaceContainerHigh = Color(0xFFECECEC), surfaceContainerHighest = Color(0xFFE5E5E5),
    surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFE7E7E7),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFB5C5FF), onPrimary = Color(0xFF192C64),
    secondary = Color(0xFFCCCCCC), onSecondary = Color(0xFF283450),
    tertiary = Color(0xFFD4D4D4), onTertiary = Color(0xFF402A61),
    background = Color(0xFF000000), onBackground = Color(0xFFF3F3F3),
    surface = Color(0xFF111111), onSurface = Color(0xFFF3F3F3),
    onSurfaceVariant = Color(0xFFBDBDBD), outline = Color(0xFF909090),
    outlineVariant = Color(0xFF373737), surfaceTint = Color.Transparent,
    surfaceVariant = Color(0xFF242424), primaryContainer = Color(0xFF2B3E77), onPrimaryContainer = Color(0xFFE1E8FF),
    secondaryContainer = Color(0xFF303030), onSecondaryContainer = Color(0xFFE0E9FF),
    tertiaryContainer = Color(0xFF363636), onTertiaryContainer = Color(0xFFF1E7FF),
    surfaceContainerLowest = Color(0xFF080808), surfaceContainerLow = Color(0xFF111111),
    surfaceContainer = Color(0xFF1A1A1A), surfaceContainerHigh = Color(0xFF242424), surfaceContainerHighest = Color(0xFF2D2D2D),
    surfaceBright = Color(0xFF323232), surfaceDim = Color(0xFF000000),
)

internal val LocalDarkAppearance = staticCompositionLocalOf { false }

@Composable
fun NiteTheme(p: Preferences, content: @Composable () -> Unit) {
    val colors = when (p.theme) {
        ThemeChoice.Light -> Light
        ThemeChoice.Dark -> Dark
    }
    val dark = colors != Light
    val view = LocalView.current
    val density = LocalDensity.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * p.textScale)) {
        MaterialTheme(colorScheme = colors, typography = NiteTypography, shapes = NiteShapes) {
            CompositionLocalProvider(LocalContentColor provides colors.onBackground,
                LocalReducedMotion provides p.reducedMotion, LocalDarkAppearance provides dark, content = content)
        }
    }
}
@Composable
fun Mark(size: Dp = 38.dp) {
    Image(
        painterResource(R.drawable.brand_mark),
        "NiteLM logo",
        Modifier.size(size).clip(ContinuousRoundedShape(size / 4)),
    )
}
private val InsideTile = staticCompositionLocalOf { false }
private val TileShape = RoundedCornerShape(18.dp)

@Composable
private fun tileColor(selected: Boolean = false): Color {
    val colors = MaterialTheme.colorScheme
    return if (selected) colors.primaryContainer else colors.surfaceContainer
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tiles: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(InsideTile provides true) {
        Column(
            modifier.fillMaxWidth().clip(TileShape).background(tileColor(selected))
                .padding(if (tiles) 0.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (tiles) 0.dp else 8.dp),
            content = content,
        )
    }
}

@Composable fun ActionIcon(icon: ImageVector,label:String,onClick:()->Unit, enabled:Boolean=true, modifier: Modifier = Modifier) {
    IconButton(onClick=onClick,enabled=enabled,modifier=modifier.size(48.dp)) {
        Icon(icon,label,Modifier.size(24.dp),tint=if(enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f))
    }
}
@Composable
fun RowItem(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val surface = if (InsideTile.current) Modifier else Modifier.clip(TileShape).background(tileColor())
    val action = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Row(
        Modifier.fillMaxWidth().then(surface).then(action)
            .heightIn(min = if (subtitle == null) 54.dp else 62.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@Composable fun Heading(title:String,subtitle:String?=null) { Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(title,Modifier.semantics { heading() },style=MaterialTheme.typography.headlineLarge); if(subtitle!=null) Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
@Composable fun Section(title:String) { Text(title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(top=8.dp)) }
@Composable fun Note(text:String) { Text(text,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }

internal val LocalPageTopPadding = staticCompositionLocalOf { 0.dp }
internal val LocalReducedMotion = staticCompositionLocalOf { false }
private val NiteShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun Modifier.homeLighting(dark: Boolean, enabled: Boolean, ready: Boolean): Modifier {
    val reduceMotion = LocalReducedMotion.current
    val reveal = rememberSaveable { mutableStateOf(false) }
    val light = remember { Animatable(if (reveal.value || reduceMotion) 1f else 0f) }
    LaunchedEffect(ready, reduceMotion) {
        if (ready && !reveal.value) {
            if (reduceMotion || !enabled) light.snapTo(1f)
            else light.animateTo(1f, tween(460, easing = CubicBezierEasing(.18f, .65f, .24f, 1f)))
            reveal.value = true
        }
    }
    if (!enabled) return this
    val ime = WindowInsets.ime
    return drawWithCache {
        val distant = Brush.radialGradient(
            colorStops = arrayOf(
                0f to if (dark) Color(0xFF171B28) else Color(0xFFEEF2FC),
                .46f to if (dark) Color(0xFF080910) else Color(0xFFF9FAFD),
                1f to Color.Transparent,
            ),
            center = Offset(size.width * .76f, size.height * 1.01f),
            radius = maxOf(size.width, size.height * .54f).coerceIn(1f, maxOf(1f, size.height * .84f)),
        )
        val near = Brush.radialGradient(
            colorStops = arrayOf(
                0f to if (dark) Color(0xFF131623) else Color(0xFFF3F4FA),
                .50f to if (dark) Color(0x80101524) else Color(0x99F1F4FC),
                1f to Color.Transparent,
            ),
            center = Offset(size.width * .16f, size.height * 1.13f),
            radius = maxOf(size.width * .81f, size.height * .52f).coerceIn(1f, maxOf(1f, size.height * .80f)),
        )
        onDrawBehind {
            val progress = light.value
            val keyboard = ime.getBottom(this).toFloat()
            val drift = 1f - progress
            translate(left = size.width * .24f * drift, top = size.height * .24f * drift - keyboard) {
                drawRect(distant, alpha = progress)
            }
            translate(left = -size.width * .21f * drift, top = size.height * .16f * drift - keyboard) {
                drawRect(near, alpha = progress * progress)
            }
        }
    }
}

@Composable
internal fun ChromeAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
        shape = ContinuousRoundedShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .72f)),
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .96f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) { Icon(icon, label, Modifier.size(22.dp)) }
}

internal fun Modifier.composerGlow(dark: Boolean, shape: Shape): Modifier {
    val accent = if (dark) Color(0xFF526FFD) else Color(0xFF647CEF)
    return shadow(
        elevation = 10.dp,
        shape = shape,
        clip = false,
        ambientColor = accent.copy(alpha = .42f),
        spotColor = accent.copy(alpha = .40f),
    ).border(
        width = 1.dp,
        brush = Brush.linearGradient(
            listOf(
                accent.copy(alpha = if (dark) .65f else .40f),
                accent.copy(alpha = .15f),
                accent.copy(alpha = if (dark) .42f else .27f),
            ),
        ),
        shape = shape,
    )
}
