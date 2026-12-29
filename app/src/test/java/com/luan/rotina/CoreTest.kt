package com.luan.rotina
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class CoreTest {
  private val now = LocalDateTime.of(2026, 12, 29, 13, 0)
  @Test fun triagemClaraEAmbigua() {
    assertEquals(Kind.AGENDA, triage("reunião amanhã 14h"))
    assertEquals(Kind.COMIDA, triage("almocei arroz"))
    assertNull(triage("quero marcar consulta"))
    assertNull(triage("parafuso M8"))
  }
  @Test fun datas() {
    assertEquals(LocalDateTime.of(2026, 12, 30, 14, 30), parseWhen("amanhã 14h30", now))
    assertEquals(2027, parseWhen("prova 05/01", now)!!.year)
    assertNull(parseWhen("31/02", now))
  }
  @Test fun payloadInvalidoERejeitado() {
    listOf(mapOf<String, Any?>(), mapOf("text" to 3), mapOf("text" to "a", "type" to "x"), mapOf("text" to "a", "at" to "ontem"))
      .forEach { assertThrows(IllegalArgumentException::class.java) { fromPayload(it, now) } }
  }
  @Test fun calorias() {
    assertEquals(285, estimate("2 ovos e 1 pão").kcal)
    assertEquals(192, estimate("150g de arroz").kcal)
    assertEquals(350, estimate("lasanha 350 kcal").kcal)
    assertNull(estimate("lasanha").kcal)
    assertNull(estimate("500 ovos").kcal)
    assertEquals(listOf("lasanha"), estimate("banana, lasanha").unknown)
  }
  @Test fun totalPorDia() {
    val l = listOf(Entry("1", Kind.COMIDA, "a", created = now, kcal = 100), Entry("2", Kind.COMIDA, "b", created = now.minusDays(1), kcal = 50))
    assertEquals(listOf(100, 50), dailyKcal(l, now.toLocalDate(), 2).map { it.second })
  }
  @Test fun horarios() {
    assertEquals(now.withHour(16), nextSlot(now, MEAL_HOURS))
    assertEquals(now.plusDays(1).withHour(12), nextSlot(now.withHour(20), MEAL_HOURS))
  }
  @Test fun permissoes() {
    val need = setOf("a", "b")
    assertEquals(Access.UNAVAILABLE, access(false, need, need))
    assertEquals(Access.DENIED, access(true, emptySet(), need))
    assertEquals(Access.PARTIAL, access(true, setOf("a"), need))
    assertEquals(Access.GRANTED, access(true, need, need))
  }
  @Test fun proximoCompromissoEDiasRegistrados() {
    fun a(id: String, h: Long) = Entry(id, Kind.AGENDA, id, at = now.plusHours(h))
    assertEquals("b", nextAgenda(listOf(a("passado", -1), a("c", 5), a("b", 2)), now)?.id)
    assertEquals(setOf(now.toLocalDate()), loggedDays(listOf(Entry("1", Kind.COMIDA, "x", created = now), a("y", 1))))
  }
  @Test fun metaDePassosEAno() {
    assertEquals(9000, parseStepGoal(" 9000 ")); assertNull(parseStepGoal("10")); assertNull(parseStepGoal("abc"))
    val d = now.toLocalDate()
    val l = yearLevels(d.year, listOf(Entry("1", Kind.META, "m", done = setOf(d))), mapOf(d to 9000L), 8000)
    assertEquals(365, l.size); assertEquals(2, l[d.dayOfYear - 1]); assertEquals(2, l.sum())
  }
}
