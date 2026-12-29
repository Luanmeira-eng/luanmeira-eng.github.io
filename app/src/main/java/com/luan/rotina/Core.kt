package com.luan.rotina
// Regras puras (sem Android): dá para testar no computador.
import java.text.Normalizer
import java.time.*

enum class Kind { META, AGENDA, NOTA, COMIDA }
data class Entry(val id: String, val kind: Kind?, val text: String, val at: LocalDateTime? = null,
  val created: LocalDateTime = LocalDateTime.now(), val kcal: Int? = null, val progress: Int = 0,
  val done: Set<LocalDate> = emptySet())

fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

fun parseWhen(text: String, now: LocalDateTime): LocalDateTime? {
  val t = norm(text)
  val dm = Regex("\\b(\\d{1,2})/(\\d{1,2})\\b").find(t)
  val date = when {
    dm != null -> runCatching { LocalDate.of(now.year, dm.groupValues[2].toInt(), dm.groupValues[1].toInt()) }.getOrNull()
      ?.let { if (it < now.toLocalDate()) it.plusYears(1) else it }
    Regex("\\bamanha\\b").containsMatchIn(t) -> now.toLocalDate().plusDays(1)
    Regex("\\bhoje\\b").containsMatchIn(t) -> now.toLocalDate()
    else -> null
  }
  val hm = Regex("\\b([01]?\\d|2[0-3])(?:h|:)([0-5]\\d)?").find(t)
  if (date == null && hm == null) return null
  val time = hm?.let { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toIntOrNull() ?: 0) } ?: LocalTime.of(9, 0)
  return LocalDateTime.of(date ?: now.toLocalDate(), time)
}

/** Devolve o destino só quando exatamente uma regra bate; null = perguntar. */
fun triage(text: String): Kind? {
  val t = norm(text).trim()
  Kind.values().firstOrNull { t.startsWith(it.name.lowercase() + ":") }?.let { return it }
  val rules = mapOf(Kind.META to "meta|objetivo|quero|pretendo", Kind.AGENDA to "reuniao|consulta|prova|compromisso|agendar|marcar|entrega|amanha",
    Kind.COMIDA to "comi|almocei|jantei|bebi|lanchei", Kind.NOTA to "nota|anota|anotar|ideia")
  return rules.filter { Regex("\\b(${it.value})\\b").containsMatchIn(t) }.keys.singleOrNull()
}

/** Valida o JSON de ingestão. Lança IllegalArgumentException se estiver fora do contrato. */
fun fromPayload(m: Map<String, Any?>, now: LocalDateTime): Entry {
  val text = (m["text"] as? String)?.trim().orEmpty()
  require(text.length in 1..2000) { "text ausente ou longo demais" }
  val kind = m["type"]?.let { v -> requireNotNull(Kind.values().find { it.name.equals(v as? String, true) }) { "type inválido" } }
  val at = m["at"]?.let { v -> requireNotNull(runCatching { LocalDateTime.parse(v as String) }.getOrNull()) { "at inválido" } }
  return Entry(java.util.UUID.randomUUID().toString(), kind ?: triage(text), text, at ?: parseWhen(text, now), now)
}

// kcal aproximadas: (por unidade/porção, por 100 g). Confira na tabela TACO.
private val foods = mapOf("pao de queijo" to (90 to 330), "pao" to (135 to 300), "ovo" to (75 to 145), "arroz" to (160 to 128),
  "feijao" to (100 to 76), "frango" to (195 to 160), "carne" to (220 to 220), "banana" to (90 to 92), "maca" to (70 to 56),
  "leite" to (120 to 60), "cafe" to (5 to 5), "macarrao" to (280 to 158), "pizza" to (280 to 260), "salada" to (30 to 20),
  "batata" to (100 to 80), "iogurte" to (110 to 70), "whey" to (120 to 400))

data class Estimate(val kcal: Int?, val unknown: List<String>)
fun estimate(text: String): Estimate {
  val t = norm(text).replace(Regex("^comida:|\\b(comi|almocei|jantei|bebi|lanchei)\\b"), "").replace("paes", "pao")
  Regex("(\\d{1,4})\\s*kcal").find(t)?.let { return Estimate(it.groupValues[1].toInt(), emptyList()) }
  var sum = 0; var found = false; val unknown = mutableListOf<String>()
  for (part in t.split(Regex(",(?!\\d)|\\+|;|\\n|\\be\\b|\\bcom\\b")).map { it.trim() }.filter { it.isNotEmpty() }) {
    val food = foods.entries.firstOrNull { Regex("\\b${it.key}(s|es)?\\b").containsMatchIn(part) }
    if (food == null) { unknown += part; continue }
    val grams = Regex("(\\d+)\\s*(g|ml)\\b").find(part)?.groupValues?.get(1)?.toDouble()
    val qty = Regex("^(\\d+)\\b").find(part)?.value?.toDouble()
      ?: mapOf("dois" to 2.0, "duas" to 2.0, "tres" to 3.0, "meio" to 0.5, "meia" to 0.5)[part.substringBefore(' ')] ?: 1.0
    if (grams != null && grams !in 1.0..2000.0 || grams == null && qty !in 0.5..20.0) { unknown += part; continue }
    sum += (if (grams != null) grams * food.value.second / 100 else qty * food.value.first).toInt(); found = true
  }
  return Estimate(if (found) sum else null, unknown)
}

fun dailyKcal(list: List<Entry>, today: LocalDate, days: Int = 7) = (0 until days).map { i ->
  val d = today.minusDays(i.toLong())
  d to list.filter { it.kind == Kind.COMIDA && it.created.toLocalDate() == d }.sumOf { it.kcal ?: 0 }
}

val MEAL_HOURS = listOf(12, 16, 20)
val WATER_HOURS = listOf(9, 11, 13, 15, 17, 19, 21)
fun nextSlot(now: LocalDateTime, hours: List<Int>): LocalDateTime =
  (0L..1L).flatMap { d -> hours.map { now.toLocalDate().plusDays(d).atTime(it, 0) } }.first { it > now }

enum class Access { UNAVAILABLE, DENIED, PARTIAL, GRANTED }
fun access(available: Boolean, granted: Set<String>, needed: Set<String>) = when {
  !available -> Access.UNAVAILABLE
  granted.containsAll(needed) -> Access.GRANTED
  granted.any { it in needed } -> Access.PARTIAL
  else -> Access.DENIED
}

const val STEP_GOAL = 8000
fun loggedDays(list: List<Entry>): Set<LocalDate> = list.filter { it.kind == Kind.COMIDA }.map { it.created.toLocalDate() }.toSet()
fun nextAgenda(list: List<Entry>, now: LocalDateTime): Entry? =
  list.filter { it.kind == Kind.AGENDA && it.at != null && it.at >= now }.minByOrNull { it.at!! }

fun parseStepGoal(s: String): Int? = s.trim().toIntOrNull()?.takeIf { it in 1000..100000 }

/** Para cada dia do ano: quantas metas foram cumpridas (metas marcadas + meta de passos). */
fun yearLevels(year: Int, list: List<Entry>, steps: Map<LocalDate, Long>, goal: Int): List<Int> =
  (1..Year.of(year).length()).map { n ->
    val d = LocalDate.ofYearDay(year, n)
    list.count { it.kind == Kind.META && d in it.done } + if ((steps[d] ?: 0) >= goal) 1 else 0
  }
