package com.allniteco.nitelm.ui

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.allniteco.nitelm.R
import com.allniteco.nitelm.core.Preferences
import com.allniteco.nitelm.core.ThemeChoice

private val Blue = Color(0xFF006AFF)
private val Light = lightColorScheme(primary=Blue,onPrimary=Color.White,background=Color.White,onBackground=Color(0xFF15171B),surface=Color.White,onSurface=Color(0xFF15171B),surfaceVariant=Color(0xFFF2F4F7),onSurfaceVariant=Color(0xFF545D6B),primaryContainer=Color(0xFFE9F1FF),onPrimaryContainer=Color(0xFF004CA9),outline=Color(0xFF737D8B),outlineVariant=Color(0xFFE1E5EB))
private val Dark = darkColorScheme(primary=Color(0xFF80B5FF),onPrimary=Color(0xFF002C62),background=Color(0xFF151517),surface=Color(0xFF151517),onBackground=Color(0xFFF1F2F5),onSurface=Color(0xFFF1F2F5),surfaceVariant=Color(0xFF24262B),onSurfaceVariant=Color(0xFFB9C0CD),primaryContainer=Color(0xFF163457),onPrimaryContainer=Color(0xFFB7D4FF),outline=Color(0xFF8B929E),outlineVariant=Color(0xFF34363C))
@Composable fun NiteTheme(p: Preferences, content: @Composable ()->Unit) {
    val dark = p.theme==ThemeChoice.Dark || p.theme==ThemeChoice.Black || (p.theme==ThemeChoice.System && isSystemInDarkTheme())
    val colors=if(p.theme==ThemeChoice.Black) Dark.copy(background=Color.Black,surface=Color.Black,surfaceVariant=Color(0xFF121212)) else if(dark) Dark else Light
    val view=LocalView.current
    val density=LocalDensity.current
    SideEffect { (view.context as? Activity)?.window?.let { w -> WindowCompat.getInsetsController(w,view).apply { isAppearanceLightStatusBars=!dark; isAppearanceLightNavigationBars=!dark } } }
    CompositionLocalProvider(LocalDensity provides Density(density.density,density.fontScale*p.textScale)) { MaterialTheme(colorScheme=colors, typography=NiteTypography,content=content) }
}
@Composable fun Mark(size: Dp=38.dp) { Image(painterResource(R.drawable.brand_mark),"NiteLM logo",Modifier.size(size).clip(ContinuousRoundedShape(size/4))) }
@Composable fun Panel(modifier: Modifier=Modifier, selected:Boolean=false, content:@Composable ColumnScope.()->Unit) {
    val shape=ContinuousRoundedShape(20.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(if(selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant).padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
}
@Composable fun ActionIcon(icon: ImageVector,label:String,onClick:()->Unit, enabled:Boolean=true) {
    IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp)) { Icon(icon,label,tint=if(enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline) }
}
@Composable fun RowItem(title:String,subtitle:String?=null,icon:ImageVector?=null, trailing:@Composable (() -> Unit)?=null,onClick:(()->Unit)?=null) {
    val base=Modifier.fillMaxWidth().heightIn(min=58.dp).clip(ContinuousRoundedShape(16.dp))
    Row(if(onClick!=null) base.clickable(onClick=onClick).padding(horizontal=8.dp,vertical=9.dp) else base.padding(horizontal=8.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if(icon!=null) Box(Modifier.size(42.dp).clip(ContinuousRoundedShape(13.dp)).background(MaterialTheme.colorScheme.primaryContainer),contentAlignment=Alignment.Center) { Icon(icon,null,tint=MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) { Text(title,style=MaterialTheme.typography.titleMedium); if(subtitle!=null) Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        trailing?.invoke()
    }
}
@Composable fun Heading(title:String,subtitle:String?=null) { Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(title,style=MaterialTheme.typography.headlineLarge); if(subtitle!=null) Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
@Composable fun Section(title:String) { Text(title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(top=8.dp)) }
@Composable fun Note(text:String) { Text(text,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
