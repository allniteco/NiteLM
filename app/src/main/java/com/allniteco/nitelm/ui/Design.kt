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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.style.TextOverflow
import com.allniteco.nitelm.R
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.ThemeChoice

// Neutral, monochrome palette measured from the reference app on device (dark #000/#303030/#4F4F4F, light #F9F9F9/#FFFFFF).
private val Light = lightColorScheme(
    primary = Color(0xFF0D0D0D), onPrimary = Color.White,
    secondary = Color(0xFF5D5D5D), onSecondary = Color.White,
    tertiary = Color(0xFF5D5D5D), onTertiary = Color.White,
    background = Color(0xFFF9F9F9), onBackground = Color(0xFF0D0D0D),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0D0D0D),
    onSurfaceVariant = Color(0xFF6B6B6B), outline = Color(0xFF8F8F8F),
    outlineVariant = Color(0xFFE5E5E5), surfaceTint = Color.Transparent,
    surfaceVariant = Color(0xFFF4F4F4), primaryContainer = Color(0xFFEDEDED), onPrimaryContainer = Color(0xFF0D0D0D),
    secondaryContainer = Color(0xFFEDEDED), onSecondaryContainer = Color(0xFF0D0D0D),
    tertiaryContainer = Color(0xFFF4F4F4), onTertiaryContainer = Color(0xFF0D0D0D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F4F4),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFE5E5E5),
    surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFE9E9E9),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFFFFFF), onPrimary = Color(0xFF0D0D0D),
    secondary = Color(0xFFAFAFAF), onSecondary = Color(0xFF0D0D0D),
    tertiary = Color(0xFFAFAFAF), onTertiary = Color(0xFF0D0D0D),
    background = Color(0xFF000000), onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF111111), onSurface = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFFAFAFAF), outline = Color(0xFF8F8F8F),
    outlineVariant = Color(0xFF4F4F4F), surfaceTint = Color.Transparent,
    surfaceVariant = Color(0xFF303030), primaryContainer = Color(0xFF303030), onPrimaryContainer = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF303030), onSecondaryContainer = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF303030), onTertiaryContainer = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF111111),
    surfaceContainer = Color(0xFF303030), surfaceContainerHigh = Color(0xFF2A2A2A), surfaceContainerHighest = Color(0xFF3A3A3A),
    surfaceBright = Color(0xFF303030), surfaceDim = Color(0xFF000000),
)

internal val LocalDarkAppearance = staticCompositionLocalOf { false }

@Composable
internal fun NiteTheme(p: Preferences, tint: Tint = Tint.Tide, content: @Composable () -> Unit) {
    val dark = when (p.theme) {
        ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
    }
    // Surfaces and text stay neutral; the chosen colour marks what can be acted on.
    val colors = remember(dark, tint) { if (dark) Dark.copy(primary = tint.dark) else Light.copy(primary = tint.light) }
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
        painterResource(if (LocalDarkAppearance.current) R.drawable.brand_mark_dark else R.drawable.brand_mark),
        "NiteLM logo",
        Modifier.size(size).clip(ContinuousRoundedShape(size / 4)),
    )
}
private val InsideTile = staticCompositionLocalOf { false }
private val TileShape = ContinuousRoundedShape(28.dp, convexCorners = true)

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
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, TileShape)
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
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, TileShape)
    val action = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Row(
        Modifier.fillMaxWidth().then(surface).then(action)
            .heightIn(min = if (subtitle == null) 54.dp else 62.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) trailing()
        else if (onClick != null) Icon(NiteIcons.ChevronRight, null, Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun Heading(title:String,subtitle:String?=null) { Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(title,Modifier.semantics { heading() },style=MaterialTheme.typography.headlineLarge); if(subtitle!=null) Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
@Composable fun Section(title:String) { Text(title,Modifier.padding(start=20.dp,top=16.dp).semantics { heading() },style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurface.copy(alpha=.88f)) }
@Composable fun Note(text:String) { Text(text,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }

internal val LocalPageTopPadding = staticCompositionLocalOf { 0.dp }
// Room a page leaves under its last item for the floating tab bar it scrolls beneath.
internal val LocalPageBottomPadding = staticCompositionLocalOf { 0.dp }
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
    val headerHeight = 68.dp
    val headerGutter = 12.dp
    val chromeVisual = 44.dp
    val composerMargin = 20.dp
    val composerFocusedMargin = 12.dp
    val composerMaxWidth = 720.dp
    val drawerMaxWidth = 420.dp
    val capsule = RoundedCornerShape(percent = 50)
    val fieldShape = RoundedCornerShape(27.dp)
    val chromeDarkSurface = Color(0xFF303030)
    val composerShape = ContinuousRoundedShape(25.dp, convexCorners = true)
    val selectedRowShape = ContinuousRoundedShape(12.dp, convexCorners = true)
    const val disabledContentAlpha = .38f
}

@Composable
internal fun chromeSurface(): Color = if (LocalDarkAppearance.current) NiteChrome.chromeDarkSurface else Color.White

/** Selected dock pill and drawer row fill: #1F1F1F dark, #EDEDED light on device. */
@Composable
internal fun selectedChrome(): Color = if (LocalDarkAppearance.current) Color(0xFF1F1F1F) else Color(0xFFEDEDED)

/** Filled pill fields, as in the reference settings: chrome fill, subtle border, stronger border on focus. */
@Composable
internal fun niteFieldColors(): TextFieldColors {
    val colors = MaterialTheme.colorScheme
    val fill = chromeSurface()
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = fill, unfocusedContainerColor = fill, disabledContainerColor = fill,
        focusedBorderColor = colors.outline, unfocusedBorderColor = colors.outlineVariant,
        cursorColor = colors.primary,
    )
}

internal fun ColorScheme.chromeBorder(): BorderStroke = BorderStroke(1.dp, outlineVariant)

@Composable
internal fun ChromeAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    ChromeGroup { ChromeGroupAction(icon, label, onClick, enabled) }
}

/** One or more header actions sharing a single bordered capsule, as in the reference top bar. */
@Composable
internal fun ChromeGroup(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.heightIn(min = NiteChrome.actionTarget).widthIn(min = NiteChrome.actionTarget), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(NiteChrome.chromeVisual).clip(NiteChrome.capsule).background(chromeSurface())
                .border(MaterialTheme.colorScheme.chromeBorder(), NiteChrome.capsule),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
internal fun ChromeGroupAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.size(NiteChrome.chromeVisual),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = colors.onSurface,
            disabledContentColor = colors.onSurfaceVariant.copy(alpha = NiteChrome.disabledContentAlpha),
        ),
    ) { Icon(icon, label, Modifier.size(24.dp)) }
}
