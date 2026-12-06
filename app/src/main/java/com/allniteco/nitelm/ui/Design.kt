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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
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
    outlineVariant = Color(0xFF444444), surfaceTint = Color.Transparent,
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
private val TileShape = ContinuousRoundedShape(18.dp, convexCorners = true)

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
    IconButton(onClick=onClick,enabled=enabled,modifier=modifier.size(NiteChrome.actionTarget)) {
        Icon(icon,label,Modifier.size(24.dp),tint=if(enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = NiteChrome.disabledContentAlpha))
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

internal object NiteChrome {
    val actionTarget = 48.dp
    val actionIcon = 22.dp
    val headerHeight = 56.dp
    val headerGutter = 14.dp
    val composerMargin = 20.dp
    val composerFocusedMargin = 12.dp
    val composerMaxWidth = 720.dp
    val drawerMaxWidth = 420.dp
    val capsule = RoundedCornerShape(percent = 50)
    val chromeDarkSurface = Color(0xFF2F2F2F)
    val composerShape = ContinuousRoundedShape(25.dp, convexCorners = true)
    val selectedRowShape = ContinuousRoundedShape(12.dp, convexCorners = true)
    const val disabledContentAlpha = .38f
}

@Composable
internal fun chromeSurface(): Color = if (LocalDarkAppearance.current) NiteChrome.chromeDarkSurface
    else MaterialTheme.colorScheme.surfaceContainerLow

internal fun ColorScheme.chromeBorder(focused: Boolean = false): BorderStroke =
    BorderStroke(1.dp, if (focused) primary.copy(alpha = .72f) else outlineVariant)

@Composable
internal fun ChromeAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val surface = chromeSurface()
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(NiteChrome.actionTarget),
        shape = NiteChrome.capsule,
        border = colors.chromeBorder(),
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = surface,
            contentColor = colors.onSurface,
            disabledContainerColor = surface,
            disabledContentColor = colors.onSurfaceVariant.copy(alpha = NiteChrome.disabledContentAlpha),
        ),
    ) { Icon(icon, label, Modifier.size(NiteChrome.actionIcon)) }
}

internal fun Modifier.emptyHomeSurface(tint: Color): Modifier = drawWithCache {
    val shade = Brush.verticalGradient(
        colors = listOf(Color.Transparent, tint),
        startY = size.height * .86f,
        endY = size.height,
    )
    onDrawBehind { drawRect(shade) }
}
