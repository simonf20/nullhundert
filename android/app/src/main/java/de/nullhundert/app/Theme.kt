package de.nullhundert.app

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF0060DF), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E2FF), onPrimaryContainer = Color(0xFF001945),
    secondary = Color(0xFF575E71), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBE2F9), onSecondaryContainer = Color(0xFF141B2C),
    tertiary = Color(0xFF8A5100), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDCBE), onTertiaryContainer = Color(0xFF2C1600),
    background = Color(0xFFFAF9FD), onBackground = Color(0xFF1A1B20),
    surface = Color(0xFFFAF9FD), onSurface = Color(0xFF1A1B20),
    surfaceVariant = Color(0xFFE1E2EC), onSurfaceVariant = Color(0xFF44474F),
    outline = Color(0xFF757780), outlineVariant = Color(0xFFC5C6D0),
    surfaceBright = Color(0xFFFEFDFF), surfaceDim = Color(0xFFDAD9DE),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F3F7),
    surfaceContainer = Color(0xFFEEEDF1), surfaceContainerHigh = Color(0xFFE8E7EC),
    surfaceContainerHighest = Color(0xFFE3E2E6)
)

// Flächen wie in der iPhone-App: Hintergrund schwarz (surfaceContainer), Kachel grau (surfaceBright), Kachel darin heller (surfaceContainerHigh)
private val Dark = darkColorScheme(
    primary = Color(0xFFAFC6FF), onPrimary = Color(0xFF002D6D),
    primaryContainer = Color(0xFF00429A), onPrimaryContainer = Color(0xFFD9E2FF),
    secondary = Color(0xFFBFC6DC), onSecondary = Color(0xFF293041),
    secondaryContainer = Color(0xFF2B3345), onSecondaryContainer = Color(0xFFDBE2F9),
    tertiary = Color(0xFFFFB870), onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF693C00), onTertiaryContainer = Color(0xFFFFDCBE),
    background = Color.Black, onBackground = Color(0xFFE3E2E6),
    surface = Color(0xFF121318), onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF44474F), onSurfaceVariant = Color(0xFFC5C6D0),
    outline = Color(0xFF8F909A), outlineVariant = Color(0xFF3A3C43),
    surfaceBright = Color(0xFF1C1C1E), surfaceDim = Color(0xFF121318),
    surfaceContainerLowest = Color(0xFF0D0E13), surfaceContainerLow = Color(0xFF1A1B20),
    surfaceContainer = Color.Black, surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF313134)
)

// Auf Wunsch genau die Farben der iPhone-App, siehe LIGHT, WHITE und DARK in anzeige.js
private val AppleLight = Light.copy(
    primary = Color(0xFF0060DF), primaryContainer = Color(0xFF0060DF), onPrimaryContainer = Color.White, secondaryContainer = Color(0xFFDADAE0), onSecondaryContainer = Color(0xFF111113),
    background = Color.White, onBackground = Color(0xFF111113), surface = Color.White, onSurface = Color(0xFF111113), onSurfaceVariant = Color(0xFF66666B),
    outline = Color(0xFFA9A9B0), outlineVariant = Color(0xFFCCCCD4), error = Color(0xFFC4281C),
    surfaceBright = Color(0xFFEEEEF3), surfaceDim = Color(0xFFDADAE0), surfaceContainerLow = Color(0xFFF4F4F8), surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE4E4EA)
)
private val AppleDark = Dark.copy(
    primary = Color(0xFF4C9BFF), onPrimary = Color(0xFF00142E), primaryContainer = Color(0xFF0060DF), onPrimaryContainer = Color.White, secondaryContainer = Color(0xFF3A3A3C), onSecondaryContainer = Color.White,
    background = Color.Black, onBackground = Color.White, surface = Color.Black, onSurface = Color.White, onSurfaceVariant = Color(0xFFA5A5AD),
    outline = Color(0xFF77777F), outlineVariant = Color(0xFF38383A), error = Color(0xFFFF6961),
    surfaceDim = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF1C1C1E), surfaceContainerHighest = Color(0xFF3A3A3C)
)
/** Ob gerade die Farben der iPhone-App gelten */
val LocalApple = staticCompositionLocalOf { false }

@OptIn(ExperimentalTextApi::class)
private val GoogleSans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.google_sans_flex, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    }
)

/** Alles in Google Sans Flex. Der weite Buchstabenabstand der Vorlage ist für Roboto gedacht und entfällt. */
private val Type = Typography().run {
    fun TextStyle.google(weight: FontWeight? = fontWeight) = copy(fontFamily = GoogleSans, fontWeight = weight, letterSpacing = 0.sp)
    copy(
        displayLarge = displayLarge.google(), displayMedium = displayMedium.google(), displaySmall = displaySmall.google(),
        headlineLarge = headlineLarge.google(), headlineMedium = headlineMedium.google(FontWeight.Medium), headlineSmall = headlineSmall.google(),
        titleLarge = titleLarge.google(FontWeight.Medium), titleMedium = titleMedium.google(), titleSmall = titleSmall.google(),
        bodyLarge = bodyLarge.google(), bodyMedium = bodyMedium.google(), bodySmall = bodySmall.google(),
        labelLarge = labelLarge.google(), labelMedium = labelMedium.google(), labelSmall = labelSmall.google()
    )
}

/** Farbe der Leisten oben und unten: im dunklen Design wie die Kacheln, im hellen wie der Hintergrund. */
val barColor: Color
    @Composable get() = MaterialTheme.colorScheme.let { if (isSystemInDarkTheme()) it.surfaceBright else it.surfaceContainer }

/** Kräftiges Blau für Tacho und G-Kreis. Im dunklen Design ist primary dafür zu blass, eigene Farben vom Hintergrundbild bleiben. */
val dialBlue: Color
    @Composable get() = MaterialTheme.colorScheme.primary.let { if (it == Dark.primary) Color(0xFF4C9BFF) else it }

val canUseWallpaperColors get() = Build.VERSION.SDK_INT >= 31

/** Hintergrundfarben zur Auswahl. Kacheln und Schrift bleiben gleich, nur zu Grau gehören im dunklen Design hellere Kacheln. */
enum class Ground(@param:StringRes val title: Int, private val light: Long?, private val dark: Long?, private val strong: Long? = null, private val deep: Long? = null) {
    PLAIN(R.string.ground_plain, null, null),
    GRAY(R.string.ground_gray, 0xFFDEDFE3, 0xFF121214),
    BLUE(R.string.ground_blue, 0xFFDCE6F7, 0xFF0A1932, 0xFF0060DF, 0xFF0B3F8F),
    GREEN(R.string.ground_green, 0xFFDCEBE0, 0xFF0B2316, 0xFF14602B, 0xFF1B5A33),
    VIOLET(R.string.ground_violet, 0xFFE7E0F4, 0xFF1B1232, 0xFF5B34A8, 0xFF4A348F),
    RED(R.string.ground_red, 0xFFF6E0DD, 0xFF2C1013, 0xFF9E281C, 0xFF7A2A30),
    SAND(R.string.ground_sand, 0xFFF0E7D6, 0xFF261D0F, 0xFF6E4A00, 0xFF685020);

    fun color(night: Boolean) = (if (night) dark else light)?.let { Color(it) }

    /** Kräftige Farbe für das Gewählte in Umschaltern, die Schrift darauf ist weiß */
    fun picked(night: Boolean) = (if (night) deep else strong)?.let { Color(it) }

    /** Farbe nur für den Kopf. Grau ist dort heller, sonst wäre er im dunklen Design kaum zu sehen. */
    fun head(night: Boolean) = if (night && this == GRAY) Color(0xFF2C2C2E) else color(night)
}

/** Farbe der Umschalter: Grau, Blau (die Hauptfarbe) oder passend zum gewählten Hintergrund */
enum class Switcher(@param:StringRes val title: Int) { BLUE(R.string.ground_blue), GRAY(R.string.ground_gray), GROUND(R.string.ground) }

/** Fläche und Schrift des Gewählten in Umschaltern */
val LocalPicked = staticCompositionLocalOf { Color.Blue to Color.White }

/** Material 3 Expressive in unserem Blau, auf Wunsch in den Farben des Hintergrundbilds oder, mit apple, in denen der iPhone-App. swapped ist Variante 2: Hintergrund und Kacheln tauschen die Farbe. whole färbt die ganze Seite, sonst nur den Kopf. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NullhundertTheme(apple: Boolean, wallpaper: Boolean, swapped: Boolean, ground: Ground, whole: Boolean, switcher: Switcher, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        apple -> if (dark) AppleDark else AppleLight
        wallpaper && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context).let { it.copy(surfaceContainer = Color.Black, surfaceBright = it.surfaceContainer) } else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }.let {
        if (!swapped) return@let it
        it.copy(surfaceContainer = it.surfaceBright, surfaceBright = it.surfaceContainer, surfaceContainerHigh = it.surfaceBright)
    }.let {
        val own = ground.takeIf { whole }?.color(dark) ?: return@let it
        if (dark && ground == Ground.GRAY) it.copy(surfaceContainer = own, surfaceBright = Color(0xFF1F1F21), surfaceContainerHigh = Color(0xFF2D2D30)) else it.copy(surfaceContainer = own)
    }
    val gray = Color(if (dark) 0xFF55555B else 0xFF5C5D64) to Color.White
    val picked = when (switcher) {
        Switcher.GRAY -> gray
        Switcher.BLUE -> if (apple) Color(0xFF0060DF) to Color.White else colors.primary to colors.onPrimary
        Switcher.GROUND -> ground.picked(dark)?.let { it to Color.White } ?: gray
    }
    CompositionLocalProvider(LocalPicked provides picked, LocalApple provides apple) {
        MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), typography = Type, content = content)
    }
}

/** Hauptkarte in der Farbe des Zustands, in Hell und Dunkel gleich. curve ist die Linie aus dem Logo. */
class StateLook(val back: Color, val ink: Color, val curve: Color, val shine: Color? = null, val from: Color = back, val to: Color = back)

private val Orange = Color(0xFFFF9F0A)

enum class CardState { OFF, WAIT, READY, RUNNING, DONE, BEST }

/** Blau aus und fertig, grau warten, grün bereit, orange im Lauf, Gold für den Bestwert. Mit Hintergrundbild-Farben ersetzt die Hauptfarbe das Blau. */
@Composable
fun stateLook(state: CardState, wallpaper: Boolean): StateLook = when (state) {
    CardState.RUNNING -> StateLook(Orange, Color(0xFF1A0F00), Color(0xFFC97800), from = Color(0xFFFFB340), to = Color(0xFFFF9500))
    CardState.READY -> StateLook(Color(0xFF1B7A35), Color.White, Orange, from = Color(0xFF238842), to = Color(0xFF14662B))
    CardState.WAIT -> StateLook(Color(0xFF48484C), Color.White, Orange, from = Color(0xFF5C5C62), to = Color(0xFF3A3A3E))
    CardState.BEST -> StateLook(Color(0xFFE8BC3C), Color(0xFF2A1D00), Color(0xFF9A7400), Color(0xFFFBE79A))
    else -> if (wallpaper) {
        MaterialTheme.colorScheme.let { StateLook(it.primaryContainer, it.onPrimaryContainer, it.primary) }
    } else {
        StateLook(Color(0xFF0060DF), Color.White, Orange, from = Color(0xFF1A72EA), to = Color(0xFF004FC0))
    }
}

/** Grün für „bereit“ und Bestwerte. */
val goodColor: Color
    @Composable get() = if (!isSystemInDarkTheme()) Color(0xFF1B7A35) else if (LocalApple.current) Color(0xFF32D76B) else Color(0xFF7BDB8E)

/** Farbe der Messanzeige: rot außerhalb des Messbereichs, orange darin, grün mit erreichtem Ziel. */
@Composable
fun zoneColor(zone: Zone): Color {
    val dark = isSystemInDarkTheme()
    return when (zone) {
        Zone.OUT -> if (dark) Color(0xFFFF453A) else Color(0xFFE0281C)
        Zone.IN -> if (dark) Orange else Color(0xFFF28A00)
        Zone.DONE -> if (dark) Color(0xFF32D76B) else Color(0xFF1B9E3F)
    }
}

@Composable
fun cardPalette(): Palette {
    val c = MaterialTheme.colorScheme
    return Palette(
        c.surfaceBright.toArgb(), c.outlineVariant.toArgb(), c.onSurface.toArgb(),
        c.onSurfaceVariant.toArgb(), c.outline.toArgb(), c.primary.toArgb()
    )
}
