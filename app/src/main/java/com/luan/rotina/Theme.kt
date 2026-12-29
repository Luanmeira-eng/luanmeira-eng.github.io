package com.luan.rotina
// Tokens visuais: cores, espaços, raio, tipografia e movimento.
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

val Accent = Color(0xFF25F0C4)
val Blue = Color(0xFF0A86FF)
val Night = Color(0xFF0B1426)
object Space { val s = 10.dp; val m = 16.dp; val radius = 24.dp }
object Motion { const val MS = 220; const val RING_MS = 900 }
object Type {
  val big = TextStyle(fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp)
  val title = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold)
  val small = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
}

// surface = bloco claro, inverseSurface = bloco de destaque (preto no tema claro)
@Composable fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(
  colorScheme = darkColorScheme(primary = Accent, onPrimary = Night, secondary = Blue, secondaryContainer = Color(0xFF17496B),
    background = Night, onBackground = Color.White, surface = Color(0xFF14223A), onSurface = Color.White,
    surfaceContainerHigh = Color(0xFF172842), inverseSurface = Color(0xFF1C3456), inverseOnSurface = Color.White),
  content = content)

// desliza para o lado em que está a aba escolhida
@Composable fun <T> ScreenTransition(state: T, order: (T) -> Int, content: @Composable (T) -> Unit) =
  AnimatedContent(state, transitionSpec = {
    val dir = if (order(targetState) > order(initialState)) 1 else -1
    slideInHorizontally(tween(Motion.MS)) { it * dir / 3 } + fadeIn(tween(Motion.MS)) togetherWith
      slideOutHorizontally(tween(Motion.MS)) { -it * dir / 3 } + fadeOut(tween(Motion.MS))
  }, label = "tela") { content(it) }
