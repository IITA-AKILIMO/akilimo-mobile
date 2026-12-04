package com.akilimo.mobile.repos

import com.akilimo.mobile.data.AppSettingsDataStore
import com.akilimo.mobile.entities.AdviceCompletion
import com.akilimo.mobile.enums.EnumAdviceTask
import com.akilimo.mobile.enums.EnumStepStatus
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Works out the status shown for each recommendation step.
 *
 * The stored completion flag is only set when a screen is saved, and nothing clears it when the
 * farmer later removes the answer, so on its own it can claim a step is done that has no answer.
 * A step therefore counts as COMPLETED only when its flag says so AND the answer it needs is
 * still saved. Steps whose answer cannot be checked here keep their stored status.
 */
@Singleton
class StepStatusResolver @Inject constructor(
    private val userRepo: AkilimoUserRepo,
    private val appSettings: AppSettingsDataStore,
    private val selectedFertilizerRepo: SelectedFertilizerRepo,
    private val selectedInvestmentRepo: SelectedInvestmentRepo,
    private val selectedCassavaMarketRepo: SelectedCassavaMarketRepo,
    private val maizePerformanceRepo: MaizePerformanceRepo,
) {

    suspend fun resolve(
        tasks: List<EnumAdviceTask>,
        completions: Map<String, AdviceCompletion>,
    ): List<Pair<EnumAdviceTask, EnumStepStatus>> {
        val userId = userRepo.getUser(appSettings.akilimoUser)?.id
        return tasks.map { task ->
            val stored = completions[task.name]?.stepStatus ?: EnumStepStatus.NOT_STARTED
            val status = if (stored == EnumStepStatus.COMPLETED && userId != null && hasAnswer(task, userId) == false) {
                EnumStepStatus.IN_PROGRESS
            } else {
                stored
            }
            task to status
        }
    }

    /** True or false when the answer for [task] can be checked, null when it cannot. */
    private suspend fun hasAnswer(task: EnumAdviceTask, userId: Int): Boolean? = when (task) {
        EnumAdviceTask.AVAILABLE_FERTILIZERS,
        EnumAdviceTask.AVAILABLE_FERTILIZERS_CIM,
        EnumAdviceTask.AVAILABLE_FERTILIZERS_CIS ->
            selectedFertilizerRepo.getSelectedByUser(userId).isNotEmpty()

        EnumAdviceTask.INVESTMENT_AMOUNT ->
            selectedInvestmentRepo.getSelectedByUser(userId) != null

        EnumAdviceTask.CURRENT_CASSAVA_YIELD ->
            selectedCassavaMarketRepo.getSelectedByUser(userId)?.selectedCassavaMarket?.yieldId != null

        EnumAdviceTask.CASSAVA_MARKET_OUTLET ->
            selectedCassavaMarketRepo.getSelectedByUser(userId)?.selectedCassavaMarket
                ?.let { it.starchFactoryId != null || it.cassavaUnitId != null } == true

        EnumAdviceTask.MAIZE_PERFORMANCE ->
            maizePerformanceRepo.getPerformanceForUser(userId) != null

        else -> null
    }
}
