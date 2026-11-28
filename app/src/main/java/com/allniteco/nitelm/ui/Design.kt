package com.allniteco.nitelm.ui

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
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

private val AccentBlue = Color(0xFF3566F0)

private val Light = lightColorScheme(
    primary = AccentBlue, onPrimary = Color.White,
    secondary = Color(0xFF343434), onSecondary = Color.White,
    tertiary = Color(0xFF343434), onTertiary = Color.White,
    background = Color.White, onBackground = Color(0xFF161616),
    surface = Color.White, onSurface = Color(0xFF161616),
    onSurfaceVariant = Color(0xFF595959), outline = Color(0xFF767676),
    outlineVariant = Color(0xFFE3E3E3), surfaceTint = Color.Transparent,
    surfaceVariant = Color.White, primaryContainer = Color.White, onPrimaryContainer = Color(0xFF161616),
    secondaryContainer = Color.White, onSecondaryContainer = Color(0xFF161616),
    tertiaryContainer = Color.White, onTertiaryContainer = Color(0xFF161616),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color.White,
    surfaceBright = Color.White, surfaceDim = Color.White,
)
private val Dark = darkColorScheme(
    primary = AccentBlue, onPrimary = Color.White,
    secondary = Color(0xFFE2E2E2), onSecondary = Color.Black,
    tertiary = Color(0xFFE2E2E2), onTertiary = Color.Black,
    background = Color.Black, onBackground = Color(0xFFF2F2F2),
    surface = Color.Black, onSurface = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFFB5B5B5), outline = Color(0xFF858585),
    outlineVariant = Color(0xFF303030), surfaceTint = Color.Transparent,
    surfaceVariant = Color.Black, primaryContainer = Color.Black, onPrimaryContainer = Color(0xFFF2F2F2),
    secondaryContainer = Color.Black, onSecondaryContainer = Color(0xFFF2F2F2),
    tertiaryContainer = Color.Black, onTertiaryContainer = Color(0xFFF2F2F2),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color.Black,
    surfaceContainer = Color.Black, surfaceContainerHigh = Color.Black, surfaceContainerHighest = Color.Black,
    surfaceBright = Color.Black, surfaceDim = Color.Black,
)

private val Charcoal = Dark.copy(
    background = Color(0xFF151515),
    surface = Color(0xFF151515),
    surfaceContainer = Color(0xFF222222),
    surfaceContainerHigh = Color(0xFF262626),
    surfaceContainerHighest = Color(0xFF2A2A2A),
)
internal val LocalDarkAppearance = staticCompositionLocalOf { false }

@Composable
fun NiteTheme(p: Preferences, content: @Composable () -> Unit) {
    val colors = when (p.theme) {
        ThemeChoice.Light -> Light
        ThemeChoice.Dark -> Charcoal
        ThemeChoice.Black -> Dark
        ThemeChoice.System -> if (isSystemInDarkTheme()) Charcoal else Light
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
@Composable fun Mark(size: Dp=38.dp) { Image(painterResource(R.drawable.brand_mark),"NiteLM logo",Modifier.size(size).clip(ContinuousRoundedShape(size/4))) }
private val InsideTile = staticCompositionLocalOf { false }
private val TileShape = RoundedCornerShape(18.dp)

@Composable
private fun tileColor(selected: Boolean = false): Color {
    val dark = LocalDarkAppearance.current
    return when {
        selected && dark -> Color(0xFF202A3A)
        selected -> Color(0xFFEAF0FD)
        dark -> Color(0xFF24262C)
        else -> Color(0xFFF1F3F7)
    }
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

@Composable fun ActionIcon(icon: ImageVector,label:String,onClick:()->Unit, enabled:Boolean=true) {
    IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp)) {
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

internal val LocalReducedMotion = staticCompositionLocalOf { false }
private val NiteShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

internal fun Modifier.homeLighting(dark: Boolean, enabled: Boolean): Modifier {
    if (!enabled) return this
    return background(if (dark) Color.Black else Color.White).drawWithCache {
        val distant = Brush.radialGradient(
            colorStops = arrayOf(
                0f to if (dark) Color(0xFF142664) else Color(0xFFDCE6FF),
                .46f to if (dark) Color(0xFF0C163B) else Color(0xFFEEF2FF),
                1f to Color.Transparent,
            ),
            center = Offset(size.width * .76f, size.height * 1.01f),
            radius = maxOf(size.width, size.height * .54f).coerceAtLeast(1f),
        )
        val near = Brush.radialGradient(
            colorStops = arrayOf(
                0f to if (dark) Color(0xFF192967) else Color(0xFFE2E9FF),
                .50f to if (dark) Color(0x8013265D) else Color(0x99EAF0FF),
                1f to Color.Transparent,
            ),
            center = Offset(size.width * .16f, size.height * 1.13f),
            radius = maxOf(size.width * .81f, size.height * .52f).coerceAtLeast(1f),
        )
        onDrawBehind {
            drawRect(distant)
            drawRect(near)
        }
    }
}

@Composable
internal fun ChromeAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) { Icon(icon, label, Modifier.size(22.dp)) }
}
