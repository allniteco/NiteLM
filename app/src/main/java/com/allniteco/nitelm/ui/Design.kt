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

private val AzureLight = lightColorScheme(
    primary = Color(0xFF0072EE),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1E4FF),
    onPrimaryContainer = Color(0xFF002A61),
    inversePrimary = Color(0xFFA3C9FF),
    secondary = Color(0xFF476083),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E7FF),
    onSecondaryContainer = Color(0xFF102645),
    tertiary = Color(0xFF7E4A8E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF6DDFF),
    onTertiaryContainer = Color(0xFF400B4F),
    background = Color(0xFFF1F4F7),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE6EBF3),
    onSurfaceVariant = Color(0xFF5A5F65),
    surfaceTint = Color(0xFF0072EE),
    inverseSurface = Color(0xFF2F3033),
    inverseOnSurface = Color(0xFFEEF1F4),
    error = Color(0xFFD70015),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFFC2C7CE),
    outlineVariant = Color(0xFFDBE0E8),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDADDE0),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F9FD),
    surfaceContainer = Color(0xFFF1F4F7),
    surfaceContainerHigh = Color(0xFFECEEF2),
    surfaceContainerHighest = Color(0xFFE3E5E9),
)

private val AzureDark = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF004494),
    onPrimaryContainer = Color(0xFFD1E4FF),
    inversePrimary = Color(0xFF005BC1),
    secondary = Color(0xFFACC8F1),
    onSecondary = Color(0xFF1A3151),
    secondaryContainer = Color(0xFF30486A),
    onSecondaryContainer = Color(0xFFD1E4FF),
    tertiary = Color(0xFFEBB2FE),
    onTertiary = Color(0xFF4C195B),
    tertiaryContainer = Color(0xFF643274),
    onTertiaryContainer = Color(0xFFF5D9FF),
    background = Color(0xFF121316),
    onBackground = Color(0xFFECEEF2),
    surface = Color(0xFF1E2022),
    onSurface = Color(0xFFECEEF2),
    surfaceVariant = Color(0xFF2D3137),
    onSurfaceVariant = Color(0xFFBCC1C9),
    surfaceTint = Color(0xFF0A84FF),
    inverseSurface = Color(0xFFE0E3E6),
    inverseOnSurface = Color(0xFF2F3033),
    error = Color(0xFFFF6961),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF474C52),
    outlineVariant = Color(0xFF35393F),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3C3E41),
    surfaceDim = Color(0xFF121316),
    surfaceContainerLowest = Color(0xFF0D0E11),
    surfaceContainerLow = Color(0xFF1A1C1E),
    surfaceContainer = Color(0xFF222426),
    surfaceContainerHigh = Color(0xFF2A2C2F),
    surfaceContainerHighest = Color(0xFF35373A),
)

private val AzureBlack = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF004494),
    onPrimaryContainer = Color(0xFFD1E4FF),
    inversePrimary = Color(0xFF005BC1),
    secondary = Color(0xFFACC8F1),
    onSecondary = Color(0xFF1A3151),
    secondaryContainer = Color(0xFF233A5B),
    onSecondaryContainer = Color(0xFFD1E4FF),
    tertiary = Color(0xFFEBB2FE),
    onTertiary = Color(0xFF4C195B),
    tertiaryContainer = Color(0xFF562365),
    onTertiaryContainer = Color(0xFFF5D9FF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF121316),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF20242A),
    onSurfaceVariant = Color(0xFFBCC1C9),
    surfaceTint = Color(0xFF0A84FF),
    inverseSurface = Color(0xFFE0E3E6),
    inverseOnSurface = Color(0xFF2F3033),
    error = Color(0xFFFF6961),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF3A3E44),
    outlineVariant = Color(0xFF282C32),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2F3033),
    surfaceDim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0D0E11),
    surfaceContainer = Color(0xFF16181A),
    surfaceContainerHigh = Color(0xFF1E2022),
    surfaceContainerHighest = Color(0xFF282A2D),
)

@Composable fun NiteTheme(p: Preferences, focus: Boolean = false, content: @Composable ()->Unit) {
    val dark = p.theme==ThemeChoice.Dark || p.theme==ThemeChoice.Black || (p.theme==ThemeChoice.System && isSystemInDarkTheme())
    val colors = when {
        focus -> FocusColors
        p.theme == ThemeChoice.Black -> AzureBlack
        dark -> AzureDark
        else -> AzureLight
    }
    val view=LocalView.current
    val density=LocalDensity.current
    SideEffect { (view.context as? Activity)?.window?.let { w -> WindowCompat.getInsetsController(w,view).apply { isAppearanceLightStatusBars=!dark && !focus; isAppearanceLightNavigationBars=!dark && !focus } } }
    CompositionLocalProvider(LocalDensity provides Density(density.density,density.fontScale*p.textScale)) { MaterialTheme(colorScheme=colors, typography=NiteTypography, shapes=NiteShapes) {
        CompositionLocalProvider(
            LocalContentColor provides colors.onBackground,
            LocalReducedMotion provides p.reducedMotion,
            content = content,
        )
    } }
}
@Composable fun Mark(size: Dp=38.dp) { Image(painterResource(R.drawable.brand_mark),"NiteLM logo",Modifier.size(size).clip(ContinuousRoundedShape(size/4))) }
@Composable fun Panel(modifier: Modifier=Modifier, selected:Boolean=false, tiles:Boolean=false, content:@Composable ColumnScope.()->Unit) {
    val shape=ContinuousRoundedShape(24.dp)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(if (selected) colors.surfaceContainerHighest else colors.surface.copy(alpha = .94f))
            .border(0.6.dp, colors.outlineVariant, shape)
            .padding(if (tiles) 0.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (tiles) 0.dp else 8.dp),
        content = content,
    )
}
@Composable fun ActionIcon(icon: ImageVector,label:String,onClick:()->Unit, enabled:Boolean=true) {
    IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp)) {
        Icon(icon,label,Modifier.size(24.dp),tint=if(enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f))
    }
}
@Composable fun RowItem(title:String,subtitle:String?=null,icon:ImageVector?=null, trailing:@Composable (() -> Unit)?=null,onClick:(()->Unit)?=null) {
    val tileHeight = 72.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val base=Modifier.fillMaxWidth().height(tileHeight).clip(ContinuousRoundedShape(16.dp))
    Row(if(onClick!=null) base.clickable(onClick=onClick).padding(horizontal=12.dp) else base.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if(icon!=null) Box(Modifier.size(36.dp).clip(ContinuousRoundedShape(11.dp)).background(MaterialTheme.colorScheme.primaryContainer),contentAlignment=Alignment.Center) { Icon(icon,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) { Text(title,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis); if(subtitle!=null) Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis) }
        trailing?.invoke()
    }
}
@Composable fun Heading(title:String,subtitle:String?=null) { Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(title,Modifier.semantics { heading() },style=MaterialTheme.typography.headlineLarge); if(subtitle!=null) Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
@Composable fun Section(title:String) { Text(title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(top=8.dp)) }
@Composable fun Note(text:String) { Text(text,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }

internal val LocalReducedMotion = staticCompositionLocalOf { false }
internal val LocalHeaderClearance = staticCompositionLocalOf { 0.dp }
internal val LocalDockClearance = staticCompositionLocalOf { 0.dp }
private val NiteShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val FocusColors = darkColorScheme(
    primary = Color(0xFF00CAE0), onPrimary = Color(0xFF1E2129),
    background = Color.Black, onBackground = Color.White,
    surface = Color(0xFF1A1A1A), onSurface = Color.White,
    surfaceVariant = Color(0xFF262626), onSurfaceVariant = Color(0xFFA3A3A3),
    surfaceContainerHighest = Color(0xFF242424), outlineVariant = Color(0xFF2A2A2A),
    primaryContainer = Color(0xFF19383C), onPrimaryContainer = Color(0xFFB8F5FC),
)

@Composable
internal fun AuroraBackground(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.background(colors.background)) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        if (width > 0f && height > 0f && colors.background != Color.Black) {
            val top = Brush.radialGradient(
                listOf(colors.primary.copy(alpha = .10f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(width * .08f, height * .14f),
                radius = width * .90f,
            )
            val bottom = Brush.radialGradient(
                listOf(colors.tertiary.copy(alpha = .06f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(width, height * .66f),
                radius = width * .82f,
            )
            Box(Modifier.matchParentSize().background(top).background(bottom))
        }
    }
}
