package com.abacatudo.receitas.core.reminder

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.abacatudo.receitas.AbacatudoApplication
import com.abacatudo.receitas.MainActivity
import com.abacatudo.receitas.R
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime

/** Dispara o lembrete local no dia de treino (quando ainda não confirmado) e reagenda após boot. */
class WorkoutReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as? AbacatudoApplication
        if (app == null) {
            pendingResult.finish()
            return
        }

        val isBoot = intent.action == Intent.ACTION_BOOT_COMPLETED
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val container = app.container
                val session = container.settingsDataStore.supabaseSessionFlow.first()
                val activeUid = session?.userId?.takeIf { it.isNotBlank() } ?: "local"
                val dao = container.database.workoutDao()

                val scheduleEntity = dao.getSchedule(activeUid) ?: dao.getSchedule("local") ?: return@launch
                val schedule = WorkoutSchedule(
                    userId = scheduleEntity.userId,
                    plannedWeekdays = scheduleEntity.plannedWeekdaysCsv
                        .split(",")
                        .mapNotNull { it.trim().toIntOrNull() }
                        .filter { it in 1..7 }
                        .toSet(),
                    weeklyGoal = scheduleEntity.weeklyGoal.coerceIn(1, 7),
                    reminderEnabled = scheduleEntity.reminderEnabled == 1,
                    reminderTime = scheduleEntity.reminderTime,
                    shareScheduleWithGroups = scheduleEntity.shareScheduleWithGroups == 1,
                    updatedAtIso = scheduleEntity.updatedAtIso,
                )

                val overrides = dao.observeOverrides(schedule.userId)
                    .first()
                    .mapNotNull { row ->
                        WorkoutOverrideStatus.fromRaw(row.status)?.let { row.targetDate to it }
                    }
                    .toMap()

                val today = LocalDate.now()
                val todayStr = today.toString()
                val checkinsToday = dao.getCheckinsForUserOnDate(schedule.userId, todayStr)
                val todayDone = checkinsToday.isNotEmpty()

                if (!isBoot &&
                    schedule.reminderEnabled &&
                    !todayDone &&
                    WorkoutReminderScheduler.isDateEligibleForReminder(today, schedule, overrides)
                ) {
                    showNotificationIfPermitted(context)
                }

                // Ao disparar agora, `now` evita reagendar no mesmo minuto; soma 2 min se foi alarme.
                val nextRef = if (isBoot) ZonedDateTime.now() else ZonedDateTime.now().plusMinutes(2)
                val nextMs = WorkoutReminderScheduler.computeNextTriggerEpochMs(
                    schedule = schedule,
                    overrides = overrides,
                    todayCheckinDone = todayDone,
                    now = nextRef,
                )
                val scheduler = container.workoutReminderScheduler
                if (nextMs == null || !schedule.reminderEnabled) {
                    scheduler.cancelAll()
                } else {
                    scheduler.updateSchedule(schedule, overrides, todayDone, now = nextRef)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showNotificationIfPermitted(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        WorkoutReminderScheduler.ensureNotificationChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(WorkoutReminderScheduler.EXTRA_OPEN_AGENDA_TREINO, true)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            4108,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, WorkoutReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Hora do treino!")
            .setContentText("Confirme sua ida de hoje com uma foto na Agenda de Treinos.")
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val NOTIFICATION_ID = 4109
    }
}
