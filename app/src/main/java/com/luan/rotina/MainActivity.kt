package com.luan.rotina
import android.Manifest
import android.content.Intent
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

private fun blank(text: String = "", kind: Kind? = null) = Entry(UUID.randomUUID().toString(), kind, text)

class PrivacyActivity : ComponentActivity() {
  override fun onCreate(b: Bundle?) { super.onCreate(b); setContent { AppTheme { Surface(Modifier.fillMaxSize()) {
    Text("O Rotina lê passos do Samsung Health pelo Health Connect só para mostrar seu dia. Nada sai do aparelho. Você pode revogar o acesso no Health Connect.", Modifier.safeDrawingPadding().padding(Space.m)) } } } }
}

class MainActivity : ComponentActivity() {
  private var draft by mutableStateOf<Entry?>(null)
  private var problem by mutableStateOf<String?>(null)
  private var resumes by mutableIntStateOf(0)
  private lateinit var store: Store
  private var items by mutableStateOf(listOf<Entry>())

  override fun onResume() { super.onResume(); resumes++ }
  override fun onNewIntent(i: Intent) { super.onNewIntent(i); receive(i) }

  private fun put(e: Entry) { items = items.filter { it.id != e.id } + e; store.save(items) }
  private fun receive(i: Intent) {
    if (i.getBooleanExtra("meal", false)) draft = blank(kind = Kind.COMIDA)
    if (i.action != Intent.ACTION_SEND) return
    val s = i.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: return
    try {
      val map = if (s.startsWith("{")) JSONObject(s).let { o -> o.keys().asSequence().associateWith { o.get(it) } } else mapOf("text" to s)
      val e = fromPayload(map, LocalDateTime.now())
      // Sempre revisa o que vem de fora; o destino já vem marcado se não houver ambiguidade.
      draft = e
    } catch (x: Exception) { problem = "Não consegui ler o texto recebido: ${x.message}" }
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    store = Store(this); items = store.load()
    if (b == null) receive(intent)
    schedule(this, "meal"); schedule(this, "water")
    setContent { AppTheme { Surface(Modifier.fillMaxSize()) { Screen() } } }
  }

  @Composable private fun Screen() {
    val tabs = listOf(null, Kind.AGENDA, Kind.COMIDA, Kind.META, Kind.NOTA)
    val names = listOf("Hoje", "Agenda", "Comida", "Metas", "Notas")
    var tab by remember { mutableStateOf<Kind?>(null) }
    var health by remember { mutableStateOf<Health?>(null) }
    var asked by remember { mutableIntStateOf(0) }
    val prefs = remember { getSharedPreferences("config", MODE_PRIVATE) }
    var goal by remember { mutableIntStateOf(prefs.getInt("stepGoal", STEP_GOAL)) }
    var goalText by remember { mutableStateOf<String?>(null) }
    val past = remember { getSharedPreferences("steps", MODE_PRIVATE) }
    val askHealth = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { asked++ }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(resumes, asked) {
      val h = readHealth(this@MainActivity)
      // guarda o histórico: o Health Connect limita quanto do passado dá para ler
      past.edit().apply { h.history.forEach { putLong(it.key.toString(), it.value) } }.apply()
      health = h
    }
    val today = LocalDate.now()
    val day = DateTimeFormatter.ofPattern("dd/MM")
    Column(Modifier.safeDrawingPadding().padding(horizontal = Space.m)) {
      Row(Modifier.fillMaxWidth().padding(vertical = Space.s), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(names[tabs.indexOf(tab)], style = Type.big)
        Box(Modifier.size(48.dp).pressable { draft = blank(kind = tab) }.clip(CircleShape).background(Accent), Alignment.Center) { Text("+", style = Type.title, color = Night) }
      }
      Box(Modifier.weight(1f)) { ScreenTransition(tab, { tabs.indexOf(it) }) { t -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        val mine = items.filter { it.kind == t }.sortedBy { it.at ?: it.created }
        when (t) {
          null -> item {
            val h = health
            Today(items, h, goal, { draft = it }, { tab = it }, { goalText = goal.toString() })
            if (h?.error == true) Text("Falha ao ler o Health Connect. Reabra o app.")
            if (h?.access == Access.UNAVAILABLE) Text("Instale ou atualize o Health Connect.")
            else if (h != null && h.access != Access.GRANTED) OutlinedButton({ askHealth.launch(HEALTH_PERMS) }) { Text("Permitir passos") }
            if (Build.VERSION.SDK_INT >= 33) TextButton({ askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Permitir notificações") }
          }
          Kind.META -> item {
            val steps = past.all.mapNotNull { (k, v) -> (v as? Long)?.let { LocalDate.parse(k) to it } }.toMap() + (health?.history ?: emptyMap())
            Tile(Modifier.fillMaxWidth()) { Text("Seu ano", style = Type.title); YearMeter(yearLevels(today.year, items, steps, goal), today.year) }
          }
          Kind.COMIDA -> item { Tile(Modifier.fillMaxWidth()) {
            Text("kcal nos últimos 7 dias", style = Type.title); Spacer(Modifier.height(Space.s))
            Bars(dailyKcal(items, today).reversed().map { it.first.format(day) to it.second })
          } }
          Kind.AGENDA -> item { Tile(Modifier.fillMaxWidth()) {
            Text("Compromissos: próximos 7 dias", style = Type.title); Spacer(Modifier.height(Space.s))
            Bars((0L..6L).map { n -> val d = today.plusDays(n); d.format(day) to mine.count { it.at?.toLocalDate() == d } })
          } }
          Kind.NOTA -> item { Tile(Modifier.fillMaxWidth()) {
            Text("${mine.size}", style = Type.big, color = Accent)
            Text("notas guardadas, ${mine.count { it.created.toLocalDate() > today.minusDays(7) }} nos últimos 7 dias", style = Type.small)
          } }
        }
        if (t != null) {
          if (mine.isEmpty()) item { Text("Nada aqui ainda. Toque em +.") }
          items(mine, key = { it.id }) { e -> EntryTile(e, { draft = e },
            { val p = (e.progress + 10) % 110; put(e.copy(progress = p, done = if (p == 100) e.done + today else e.done)) },
            { put(e.copy(done = if (today in e.done) e.done - today else e.done + today)) }) }
        }
      } } }
      // barra inferior: a pílula desliza até a aba escolhida
      BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Space.s).clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(4.dp)) {
        val w = maxWidth / tabs.size
        val x by animateDpAsState(w * tabs.indexOf(tab), spring(dampingRatio = 0.75f, stiffness = 400f), label = "pilula")
        Box(Modifier.offset(x = x).width(w).height(46.dp).clip(CircleShape).background(Accent))
        Row { tabs.forEachIndexed { i, k ->
          Box(Modifier.width(w).height(46.dp).pressable { tab = k }, Alignment.Center) {
            Text(names[i], style = Type.small, color = if (tab == k) Night else Color.White, maxLines = 1)
          }
        } }
      }
    }
    goalText?.let { g -> AlertDialog({ goalText = null }, title = { Text("Meta de passos") },
      text = { OutlinedTextField(g, { goalText = it.filter(Char::isDigit).take(6) }, supportingText = { Text("entre 1000 e 100000") }) },
      confirmButton = { TextButton({ parseStepGoal(g)?.let { goal = it; prefs.edit().putInt("stepGoal", it).apply() }; goalText = null }, enabled = parseStepGoal(g) != null) { Text("Salvar") } }) }
    draft?.let { d -> key(d.id) { Editor(d) } }
    problem?.let { AlertDialog({ problem = null }, { TextButton({ problem = null }) { Text("Fechar") } }, text = { Text(it) }) }
  }

  @Composable private fun Editor(d: Entry) {
    var text by remember { mutableStateOf(d.text) }
    var kind by remember { mutableStateOf(d.kind) }
    AlertDialog(onDismissRequest = { draft = null },
      title = { Text(if (kind == Kind.COMIDA) "O que você comeu?" else "Para onde vai?") },
      text = { Column {
        OutlinedTextField(text, { text = it.take(2000) })
        Kind.values().forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.name.lowercase()) }) }
      } },
      confirmButton = { TextButton({
        val k = kind!!
        put(d.copy(kind = k, text = text.trim(), at = parseWhen(text, d.created) ?: d.at, kcal = if (k == Kind.COMIDA) estimate(text).kcal else null))
        if (k == Kind.COMIDA) estimate(text).unknown.takeIf { it.isNotEmpty() }?.let { problem = "Fora do total: ${it.joinToString()}. Edite e informe o total em kcal." }
        draft = null
      }, enabled = kind != null && text.isNotBlank()) { Text("Salvar") } },
      dismissButton = { TextButton({ items = items.filter { it.id != d.id }; store.save(items); draft = null }) { Text(if (items.any { it.id == d.id }) "Excluir" else "Cancelar") } })
  }
}
