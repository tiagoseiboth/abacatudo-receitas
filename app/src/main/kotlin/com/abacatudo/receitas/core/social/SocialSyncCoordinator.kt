package com.abacatudo.receitas.core.social

import com.abacatudo.receitas.data.local.dao.BodyMetricDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.dao.WaterLogDao
import com.abacatudo.receitas.data.local.entity.PendingResultSyncEntity
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SupabaseRealtimeClient
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.SocialRepository
import com.abacatudo.receitas.domain.calculator.DailySharedResultBuilder
import com.abacatudo.receitas.domain.calculator.WaterGoalCalculator
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Coordena sincronização automática e resiliente entre o diário local e o Supabase:
 * - enfileira alterações locais no Room (`pending_result_sync`) para tolerância a falhas de rede;
 * - sincroniza automaticamente após registros de refeição, água, peso ou meta;
 * - mantém assinatura Realtime ativa apenas enquanto o app está em primeiro plano.
 */
class SocialSyncCoordinator(
    private val socialDao: SocialDao,
    private val socialRepository: SocialRepository,
    private val mealLogDao: MealLogDao,
    private val waterLogDao: WaterLogDao,
    private val bodyMetricDao: BodyMetricDao,
    private val profileRepository: ProfileRepository,
    private val realtimeClient: SupabaseRealtimeClient? = null,
    private val isOnline: () -> Boolean = { true },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val debounceMs: Long = 1_500L,
    private val onWorkoutForegroundSync: (suspend () -> Unit)? = null,
    private val onWorkoutRealtimeEvent: (suspend () -> Unit)? = null,
) {

    private val syncMutex = Mutex()
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private var debouncedFlushJob: Job? = null
    private var debouncedRealtimeJob: Job? = null

    init {
        realtimeClient?.let { client ->
            scope.launch(ioDispatcher) {
                client.events.collect {
                    debouncedRealtimeJob?.cancel()
                    debouncedRealtimeJob = launch {
                        delay(REALTIME_REFRESH_DEBOUNCE_MS)
                        socialRepository.refreshSnapshot()
                        onWorkoutRealtimeEvent?.invoke()
                    }
                }
            }
        }
    }

    fun onAppForeground() {
        scope.launch(ioDispatcher) {
            val config = socialRepository.observeConfig().first()
            val session = socialRepository.observeSession().first() ?: return@launch
            if (!config.isConfigured || session.accessToken.isBlank()) return@launch

            realtimeClient?.connect(config, session.accessToken)
            if (isOnline()) {
                flushPendingAndSyncRecent(days = 7)
                socialRepository.refreshSnapshot()
                onWorkoutForegroundSync?.invoke()
            }
        }
    }

    fun onAppBackground() {
        realtimeClient?.disconnect()
    }

    suspend fun onLocalDateChanged(date: String) {
        val session = socialRepository.observeSession().first() ?: return
        if (session.userId.isBlank()) return

        socialDao.enqueuePendingSync(
            PendingResultSyncEntity(
                resultDate = date,
                queuedAtEpochMs = System.currentTimeMillis(),
                attemptCount = 0,
                lastError = null,
            ),
        )
        debouncedFlushJob?.cancel()
        debouncedFlushJob = scope.launch(ioDispatcher) {
            delay(debounceMs)
            flushPendingQueue()
        }
    }

    suspend fun syncNow(): RemoteResult<Unit> {
        val config = socialRepository.observeConfig().first()
        if (!config.isConfigured) {
            return RemoteResult.Error(
                com.abacatudo.receitas.data.remote.RemoteErrorKind.MISSING_API_KEY,
                "Conexão Supabase ainda não configurada.",
            )
        }
        if (socialRepository.observeSession().first() == null) {
            return RemoteResult.Error(
                com.abacatudo.receitas.data.remote.RemoteErrorKind.INVALID_API_KEY,
                "Entre na sua conta para sincronizar.",
            )
        }
        val syncRes = flushPendingAndSyncRecent(days = 30)
        val snapRes = socialRepository.refreshSnapshot()
        onWorkoutForegroundSync?.invoke()
        return if (syncRes is RemoteResult.Error) syncRes else snapRes
    }

    suspend fun flushPendingQueue(): RemoteResult<Unit> = syncMutex.withLock {
        val session = socialRepository.observeSession().first() ?: return RemoteResult.Success(Unit)
        val config = socialRepository.observeConfig().first()
        if (!config.isConfigured || !isOnline()) {
            return RemoteResult.Error(
                com.abacatudo.receitas.data.remote.RemoteErrorKind.OFFLINE,
                "Sem conexão para sincronizar.",
            )
        }

        val pending = socialDao.getPendingSyncItems()
        if (pending.isEmpty()) return RemoteResult.Success(Unit)

        _isSyncing.value = true
        return try {
            val myConsent = resolveCurrentConsent(session.userId)
            val baselineWeight = resolveBaselineWeightKg()
            var lastError: RemoteResult.Error? = null

            for (item in pending) {
                val res = syncDateLocked(
                    userId = session.userId,
                    date = item.resultDate,
                    consent = myConsent,
                    baselineWeightKg = baselineWeight,
                )
                when (res) {
                    is RemoteResult.Success -> socialDao.removePendingSync(item.resultDate)
                    is RemoteResult.Error -> {
                        socialDao.updatePendingSyncFailure(item.resultDate, res.messagePtBr)
                        lastError = res
                        if (res.kind == com.abacatudo.receitas.data.remote.RemoteErrorKind.OFFLINE ||
                            res.kind == com.abacatudo.receitas.data.remote.RemoteErrorKind.INVALID_API_KEY
                        ) {
                            break
                        }
                    }
                }
            }
            lastError ?: RemoteResult.Success(Unit)
        } finally {
            _isSyncing.value = false
        }
    }

    suspend fun flushPendingAndSyncRecent(days: Int = 30): RemoteResult<Unit> {
        val session = socialRepository.observeSession().first() ?: return RemoteResult.Success(Unit)
        val today = todayProvider()
        val start = today.minusDays((days - 1).coerceAtLeast(0).toLong()).toString()
        val end = today.toString()

        val datesWithData = linkedSetOf<String>()
        datesWithData += end
        mealLogDao.observeByDateRange(start, end).first().forEach { datesWithData += it.date }
        waterLogDao.observeByDateRange(start, end).first().forEach { datesWithData += it.date }
        bodyMetricDao.observeByDateRange(start, end).first().forEach { datesWithData += it.date }

        val alreadyQueued = socialDao.getPendingSyncItems().map { it.resultDate }.toSet()
        for (date in datesWithData) {
            if (date !in alreadyQueued) {
                socialDao.enqueuePendingSync(
                    PendingResultSyncEntity(
                        resultDate = date,
                        queuedAtEpochMs = System.currentTimeMillis(),
                        attemptCount = 0,
                        lastError = null,
                    ),
                )
            }
        }
        return if (session.userId.isNotBlank()) flushPendingQueue() else RemoteResult.Success(Unit)
    }

    private suspend fun syncDateLocked(
        userId: String,
        date: String,
        consent: PrivacyConsentSettings,
        baselineWeightKg: Double?,
    ): RemoteResult<Unit> {
        val meals = mealLogDao.getByDate(date)
        val waterTotal = waterLogDao.observeByDate(date).first().sumOf { it.amountMl }
        val profile = profileRepository.getProfile()
        val dailyGoal = profileRepository.resolveGoalForDate(date)
        val waterGoalMl = profile?.let {
            it.waterGoalMl ?: WaterGoalCalculator.calculateDailyGoalMl(it.weightKg)
        }
        val bodyMetric = bodyMetricDao.getByDate(date)

        val sharedResult = DailySharedResultBuilder.buildForDate(
            userId = userId,
            date = date,
            mealEntries = meals,
            dailyGoal = dailyGoal,
            waterTotalMl = waterTotal,
            waterGoalMl = waterGoalMl,
            bodyMetricOnDate = bodyMetric,
            baselineWeightKg = baselineWeightKg,
            consent = consent,
        )

        return socialRepository.syncSingleDayResult(
            userId = userId,
            date = date,
            resultOrNull = sharedResult,
        )
    }

    private suspend fun resolveCurrentConsent(userId: String): PrivacyConsentSettings {
        val cached = socialDao.observeProfile(userId).first()
        return if (cached != null) {
            PrivacyConsentSettings(
                shareResultsEnabled = cached.shareResultsEnabled,
                shareCalories = cached.shareCalories,
                shareMacros = cached.shareMacros,
                shareWater = cached.shareWater,
                shareBodyMetrics = cached.shareBodyMetrics,
                shareActivityStatus = cached.shareActivityStatus,
                shareMeals = cached.shareMeals,
            )
        } else {
            PrivacyConsentSettings()
        }
    }

    private suspend fun resolveBaselineWeightKg(): Double? {
        val allDesc = bodyMetricDao.observeAllDesc().first()
        return if (allDesc.size >= 2) allDesc.lastOrNull()?.weightKg else null
    }

    companion object {
        private const val REALTIME_REFRESH_DEBOUNCE_MS = 1_000L
    }
}
