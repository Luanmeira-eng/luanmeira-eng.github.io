package com.luan.rotina
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*

/** Bloco base da grade. strong = destaque escuro. */
@Composable fun Tile(modifier: Modifier = Modifier, strong: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
  val c = MaterialTheme.colorScheme
  Surface(modifier.clip(RoundedCornerShape(Space.radius)).then(if (onClick != null) Modifier.pressable(onClick) else Modifier),
    color = if (strong) c.inverseSurface else c.surface, contentColor = if (strong) c.inverseOnSurface else c.onSurface) {
    Column(Modifier.padding(Space.m), content = content)
  }
}

/** Encolhe um pouco enquanto o dedo está em cima. */
fun Modifier.pressable(onClick: () -> Unit) = composed {
  val src = remember { MutableInteractionSource() }
  val down by src.collectIsPressedAsState()
  val s by animateFloatAsState(if (down) 0.94f else 1f, label = "toque")
  scale(s).clickable(src, LocalIndication.current, onClick = onClick)
}

@Composable fun DotRing(steps: Long?, goal: Int, edit: () -> Unit) {
  val lit = remember { Animatable(0f) }
  LaunchedEffect(steps, goal) { lit.animateTo(((steps ?: 0L).toFloat() / goal).coerceIn(0f, 1f), tween(Motion.RING_MS)) }
  val shown by animateIntAsState((steps ?: 0L).toInt(), tween(Motion.RING_MS), label = "passos")
  Box(Modifier.fillMaxWidth().height(240.dp), Alignment.Center) {
    Canvas(Modifier.size(230.dp)) {
      for (ring in 0..2) for (i in 0 until 60) {
        val a = 2 * PI * (i + ring * 0.33) / 60 - PI / 2
        val r = size.minDimension / 2 - (6 + ring * 11).dp.toPx()
        drawCircle(if (i / 60f < lit.value) lerp(Accent, Blue, i / 60f) else Color.White.copy(alpha = 0.12f), (3.6f - ring * 0.7f).dp.toPx(),
          Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat()))
      }
    }
    Column(Modifier.pressable(edit), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(if (steps == null) "—" else "$shown", style = Type.big)
      Text("de $goal passos ✎", style = Type.small)
    }
  }
}

/** Um traço por dia: mais metas cumpridas = traço maior e mais azul. */
@Composable fun YearMeter(levels: List<Int>, year: Int) {
  val sweep = remember { Animatable(0f) }
  LaunchedEffect(Unit) { sweep.animateTo(1f, tween(1400)) }
  Box(Modifier.fillMaxWidth().aspectRatio(1f), Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      val inner = size.minDimension * 0.24f
      levels.forEachIndexed { i, n ->
        if (i <= sweep.value * levels.size) {
          val a = 2 * PI * i / levels.size - PI / 2
          val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
          val len = size.minDimension * if (n == 0) 0.03f else 0.08f + 0.05f * minOf(n, 4)
          drawLine(if (n == 0) Color.White.copy(alpha = 0.18f) else lerp(Accent, Blue, (minOf(n, 4) - 1) / 3f),
            center + dir * inner, center + dir * (inner + len), 1.5.dp.toPx())
        }
      }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text("${levels.count { it > 0 }}", style = Type.big)
      Text("dias em $year", style = Type.small)
    }
  }
}

@Composable fun Bars(values: List<Pair<String, Int>>) {
  val grow = remember { Animatable(0f) }
  LaunchedEffect(Unit) { grow.animateTo(1f, tween(Motion.RING_MS)) }
  val max = values.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    values.forEach { (label, v) -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.width(20.dp).height(100.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)), Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(grow.value * v / max).background(Brush.verticalGradient(listOf(Accent, Blue)))) }
      Text(label, style = Type.small); Text("$v", style = Type.small)
    } }
  }
}

@Composable fun Today(items: List<Entry>, health: Health?, goal: Int, open: (Entry) -> Unit, go: (Kind) -> Unit, editGoal: () -> Unit) {
  val now = LocalDateTime.now(); val today = now.toLocalDate()
  val next = nextAgenda(items, now); val goals = items.filter { it.kind == Kind.META }
  Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
    DotRing(health?.steps, goal, editGoal)
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
      Tile(Modifier.weight(1f).heightIn(min = 140.dp), strong = true, onClick = { go(Kind.COMIDA) }) {
        Text("Comida hoje", style = Type.small)
        Text("${dailyKcal(items, today, 1)[0].second}", style = Type.big); Text("kcal (estimativa)", style = Type.small)
      }
      Tile(Modifier.weight(1f).heightIn(min = 140.dp), onClick = { go(Kind.META) }) {
        Text("Metas feitas hoje", style = Type.small)
        Text("${goals.count { today in it.done }}/${goals.size}", style = Type.big, color = Accent)
      }
    }
    Tile(Modifier.fillMaxWidth(), strong = true, onClick = { next?.let(open) ?: go(Kind.AGENDA) }) {
      Text("Em seguida", style = Type.small)
      Text(next?.text ?: "Nada marcado", style = Type.title, maxLines = 2)
      next?.at?.let { Text(it.format(DateTimeFormatter.ofPattern("dd/MM 'às' HH:mm")), style = Type.small, color = Accent) }
    }
  }
}

@Composable fun EntryTile(e: Entry, open: () -> Unit, advance: () -> Unit, toggle: () -> Unit) = Tile(Modifier.fillMaxWidth(), onClick = open) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(e.text, style = Type.title)
      val at = e.at ?: e.created
      Text(at.format(DateTimeFormatter.ofPattern("dd/MM HH:mm")), style = Type.small)
      if (e.kind == Kind.META) FilterChip(LocalDate.now() in e.done, toggle, { Text("Feito hoje") })
      if (e.kind == Kind.COMIDA && e.kcal == null) Text("Toque e informe o total, ex.: 350 kcal", style = Type.small, color = Accent)
    }
    if (e.kind == Kind.COMIDA) e.kcal?.let { Text("$it", style = Type.big) }
    if (e.kind == Kind.META) Box(Modifier.size(68.dp).clickable(onClickLabel = "Avançar 10%", onClick = advance), Alignment.Center) {
      CircularProgressIndicator({ e.progress / 100f }, Modifier.fillMaxSize(), color = Accent, strokeWidth = 6.dp)
      Text("${e.progress}%", style = Type.small)
    }
  }
}
