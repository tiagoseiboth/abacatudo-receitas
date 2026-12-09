package com.abacatudo.receitas.core.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Agenda notificações locais inexactas (`AlarmManager.setAndAllowWhileIdle`) nos dias configurados de treino. */
open class WorkoutReminderScheduler(
    private val context: Context? = null,
) {

    open fun updateSchedule(
        schedule: WorkoutSchedule,
        overrides: Map<String, WorkoutOverrideStatus>,
        todayCheckinDone: Boolean,
        now: ZonedDateTime = ZonedDateTime.now(),
    ) {
        val ctx = context ?: return
        val alarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(ctx)

        if (!schedule.reminderEnabled) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val nextMs = computeNextTriggerEpochMs(
            schedule = schedule,
            overrides = overrides,
            todayCheckinDone = todayCheckinDone,
            now = now,
        )
        if (nextMs == null) {
            alarmManager.cancel(pendingIntent)
            return
        }

        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, pendingIntent)
    }

    open fun cancelAll() {
        val ctx = context ?: return
        val alarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildAlarmPendingIntent(ctx))
    }

    companion object {
        const val CHANNEL_ID = "abacatudo_workout_reminders"
        const val ACTION_WORKOUT_REMINDER = "com.abacatudo.receitas.ACTION_WORKOUT_REMINDER"
        const val EXTRA_OPEN_AGENDA_TREINO = "open_agenda_treino"
        private const val REQUEST_CODE_REMINDER = 4107

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Lembretes de treino",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = "Avisos nos dias e horários agendados na sua Agenda de Treinos."
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun buildAlarmPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, WorkoutReminderReceiver::class.java).apply {
                action = ACTION_WORKOUT_REMINDER
            }
            return PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_REMINDER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /**
         * Calcula o próximo timestamp em ms para disparo considerando dias planejados,
         * marcações de descanso (`REST`/`SKIPPED`), hora atual e se hoje já teve check-in.
         */
        fun computeNextTriggerEpochMs(
            schedule: WorkoutSchedule,
            overrides: Map<String, WorkoutOverrideStatus>,
            todayCheckinDone: Boolean,
            now: ZonedDateTime,
        ): Long? {
            if (!schedule.reminderEnabled) return null
            val parsedTime = parseReminderTime(schedule.reminderTime) ?: return null
            val today = now.toLocalDate()

            for (offsetDays in 0..21) {
                val date = today.plusDays(offsetDays.toLong())
                if (offsetDays == 0 && todayCheckinDone) continue
                if (!isDateEligibleForReminder(date, schedule, overrides)) continue

                val candidateDateTime = ZonedDateTime.of(date, parsedTime, now.zone)
                if (candidateDateTime.isAfter(now.plusSeconds(30))) {
                    return candidateDateTime.toInstant().toEpochMilli()
                }
            }
            return null
        }

        fun isDateEligibleForReminder(
            date: LocalDate,
            schedule: WorkoutSchedule,
            overrides: Map<String, WorkoutOverrideStatus>,
        ): Boolean {
            return when (overrides[date.toString()]) {
                WorkoutOverrideStatus.REST, WorkoutOverrideStatus.SKIPPED -> false
                WorkoutOverrideStatus.PLANNED -> true
                null -> schedule.isWeekdayPlanned(date)
            }
        }

        fun parseReminderTime(raw: String): LocalTime? {
            val parts = raw.trim().split(":")
            if (parts.size != 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return null
            return LocalTime.of(hour, minute)
        }
    }
}
