package com.akilimo.mobile.repos

import com.akilimo.mobile.data.AppSettingsDataStore
import com.akilimo.mobile.entities.AdviceCompletion
import com.akilimo.mobile.entities.AkilimoUser
import com.akilimo.mobile.entities.CurrentPractice
import com.akilimo.mobile.enums.EnumAdviceTask
import com.akilimo.mobile.enums.EnumMarketType
import com.akilimo.mobile.enums.EnumOperationMethod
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
    private val produceMarketRepo: ProduceMarketRepo,
    private val fieldOperationCostsRepo: FieldOperationCostsRepo,
    private val currentPracticeRepo: CurrentPracticeRepo,
) {

    suspend fun resolve(
        tasks: List<EnumAdviceTask>,
        completions: Map<String, AdviceCompletion>,
    ): List<Pair<EnumAdviceTask, EnumStepStatus>> {
        val user = userRepo.getUser(appSettings.akilimoUser)
        val userId = user?.id
        return tasks.map { task ->
            val stored = completions[task.name]?.stepStatus ?: EnumStepStatus.NOT_STARTED
            val status = if (stored == EnumStepStatus.COMPLETED && user != null && userId != null && hasAnswer(task, user, userId) == false) {
                EnumStepStatus.IN_PROGRESS
            } else {
                stored
            }
            task to status
        }
    }

    /** True or false when the answer for [task] can be checked, null when it cannot. */
    private suspend fun hasAnswer(task: EnumAdviceTask, user: AkilimoUser, userId: Int): Boolean? = when (task) {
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

        EnumAdviceTask.PLANTING_AND_HARVEST ->
            user.plantingDate != null && user.harvestDate != null

        EnumAdviceTask.MAIZE_MARKET_OUTLET ->
            produceMarketRepo.getLastEntryForUser(userId, EnumMarketType.MAIZE_MARKET) != null

        EnumAdviceTask.SWEET_POTATO_MARKET_OUTLET ->
            produceMarketRepo.getLastEntryForUser(userId, EnumMarketType.SWEET_POTATO_MARKET) != null

        // The screen only saves with a cost above zero for each operation the farmer ticked. Doing neither
        // (a tractor-only farmer) is a valid answer: the practice then has no operation done by hand.
        EnumAdviceTask.MANUAL_TILLAGE_COST ->
            fieldOperationCostsRepo.getCostForUser(userId)
                ?.let { it.manualPloughCost > 0.0 || it.manualRidgeCost > 0.0 } == true ||
                currentPracticeRepo.getPracticeForUser(userId)
                    ?.let { !it.doneByHand() } == true

        // Tractor access ("no" is a valid answer) and weed control share a cost row with other
        // steps and cannot be told apart from it, so they keep their stored status
        else -> null
    }
}

private fun CurrentPractice.doneByHand() =
    (performPloughing && ploughingMethod == EnumOperationMethod.MANUAL.name) ||
        (performRidging && ridgingMethod == EnumOperationMethod.MANUAL.name)
