package me.kumaravel.cloudvideoplayer.ui.theme

import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val LocalIsTv = staticCompositionLocalOf { false }

private val DarkColorSchemeTV = androidx.tv.material3.darkColorScheme(
    primary = Color(0xFFE50914),
    onPrimary = Color.White,
    background = Color(0xFF121212),
    onBackground = Color.White,
    surface = Color(0xFF1E1E1E),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2B2B2B),
    onSurfaceVariant = Color(0xFFD0D0D0),
    error = Color(0xFFCF6679)
)

private val DarkColorSchemeMobile = androidx.compose.material3.darkColorScheme(
    primary = Color(0xFFE50914),
    onPrimary = Color.White,
    background = Color(0xFF121212),
    onBackground = Color.White,
    surface = Color(0xFF1E1E1E),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF2B2B2B),
    onSurfaceVariant = Color(0xFFD0D0D0),
    error = Color(0xFFCF6679)
)

@Composable
fun CloudVideoPlayerTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isTv = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    CompositionLocalProvider(LocalIsTv provides isTv) {
        // Always provide Compose Material3 dark scheme so shared components (e.g. OutlinedTextField,
        // CircularProgressIndicator) match the dark UI on both TV and mobile.
        androidx.compose.material3.MaterialTheme(
            colorScheme = DarkColorSchemeMobile
        ) {
            if (isTv) {
                androidx.tv.material3.MaterialTheme(
                    colorScheme = DarkColorSchemeTV
                ) {
                    CompositionLocalProvider(
                        androidx.tv.material3.LocalContentColor provides DarkColorSchemeTV.onBackground,
                        content = content
                    )
                }
            } else {
                content()
            }
        }
    }
}
