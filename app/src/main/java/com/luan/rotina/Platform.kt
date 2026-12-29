package com.luan.rotina
import android.app.*
import android.content.*
import android.util.AtomicFile
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.*
import org.json.*
import java.io.File
import java.time.*
import java.util.concurrent.TimeUnit

// Armazenamento privado do app (sem backup). Exceção explícita: não há criptografia própria.
class Store(ctx: Context) {
  private val file = AtomicFile(File(ctx.filesDir, "data.json"))
  fun load(): List<Entry> {
    if (!file.baseFile.exists()) return emptyList()
    val a = runCatching { JSONArray(String(file.readFully())) }.getOrElse {
      file.baseFile.copyTo(File(file.baseFile.path + ".corrupt"), true); return emptyList()
    }
    return (0 until a.length()).mapNotNull { i -> runCatching {
      val o = a.getJSONObject(i)
      Entry(o.getString("id"), Kind.valueOf(o.getString("kind")), o.getString("text"),
        o.optString("at").ifEmpty { null }?.let(LocalDateTime::parse), LocalDateTime.parse(o.getString("created")),
        if (o.has("kcal")) o.getInt("kcal") else null, o.optInt("progress").coerceIn(0, 100),
        o.optJSONArray("done")?.let { d -> (0 until d.length()).mapNotNull { runCatching { LocalDate.parse(d.getString(it)) }.getOrNull() }.toSet() } ?: emptySet())
    }.getOrNull() }
  }
  fun save(list: List<Entry>) {
    val a = JSONArray(list.map { JSONObject().put("id", it.id).put("kind", it.kind!!.name).put("text", it.text)
      .put("at", it.at?.toString()).put("created", it.created.toString()).put("kcal", it.kcal).put("progress", it.progress).put("done", JSONArray(it.done.map { d -> d.toString() })) })
    val out = file.startWrite()
    try { out.write(a.toString().toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
  }
}

val HEALTH_PERMS = setOf(HealthPermission.getReadPermission(StepsRecord::class))
data class Health(val access: Access, val steps: Long? = null, val history: Map<LocalDate, Long> = emptyMap(), val error: Boolean = false)

suspend fun readHealth(ctx: Context): Health = try {
  if (HealthConnectClient.getSdkStatus(ctx) != HealthConnectClient.SDK_AVAILABLE) Health(Access.UNAVAILABLE) else {
    val c = HealthConnectClient.getOrCreate(ctx)
    val granted = c.permissionController.getGrantedPermissions()
    var history = emptyMap<LocalDate, Long>()
    if (granted.containsAll(HEALTH_PERMS)) {
      // Dias INTEIROS: cortar em "agora" fazia o total vir proporcional à hora.
      val end = LocalDate.now().plusDays(1).atStartOfDay()
      history = c.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(end.minusDays(30), end),
        Period.ofDays(1), setOf(DataOrigin("com.sec.android.app.shealth"))))
        .mapNotNull { r -> r.result[StepsRecord.COUNT_TOTAL]?.let { r.startTime.toLocalDate() to it } }.toMap()
    }
    Health(access(true, granted, HEALTH_PERMS), history[LocalDate.now()], history)
  }
} catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Health(Access.DENIED, error = true) }

fun schedule(ctx: Context, kind: String, replace: Boolean = false) {
  val now = LocalDateTime.now()
  val delay = Duration.between(now, nextSlot(now, if (kind == "meal") MEAL_HOURS else WATER_HOURS)).toMillis()
  WorkManager.getInstance(ctx).enqueueUniqueWork(kind, if (replace) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
    OneTimeWorkRequestBuilder<Reminder>().setInitialDelay(delay, TimeUnit.MILLISECONDS).setInputData(workDataOf("kind" to kind)).build())
}

class Reminder(private val ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
  override fun doWork(): Result {
    val kind = inputData.getString("kind") ?: return Result.failure()
    val meal = kind == "meal"
    val nm = ctx.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(kind, if (meal) "Refeições" else "Água", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(ctx, if (meal) 1 else 2, Intent(ctx, MainActivity::class.java).putExtra("meal", meal), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    if (nm.areNotificationsEnabled()) nm.notify(if (meal) 1 else 2, Notification.Builder(ctx, kind).setSmallIcon(android.R.drawable.ic_popup_reminder)
      .setContentTitle(if (meal) "O que você comeu até agora?" else "Hora de beber água").setContentIntent(open).setAutoCancel(true).build())
    schedule(ctx, kind, true)
    return Result.success()
  }
}
