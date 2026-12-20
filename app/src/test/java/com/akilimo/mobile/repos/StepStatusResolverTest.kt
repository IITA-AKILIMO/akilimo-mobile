package com.akilimo.mobile.repos

import com.akilimo.mobile.data.AppSettingsDataStore
import com.akilimo.mobile.entities.AdviceCompletion
import com.akilimo.mobile.entities.AkilimoUser
import com.akilimo.mobile.entities.CurrentPractice
import com.akilimo.mobile.entities.FieldOperationCost
import com.akilimo.mobile.entities.ProduceMarket
import com.akilimo.mobile.entities.SelectedCassavaMarket
import com.akilimo.mobile.entities.SelectedFertilizer
import com.akilimo.mobile.entities.relations.SelectedCassavaMarketWithDetails
import com.akilimo.mobile.enums.EnumAdviceTask
import com.akilimo.mobile.enums.EnumMarketType
import com.akilimo.mobile.enums.EnumStepStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import java.time.LocalDate
import org.junit.Before
import org.junit.Test

class StepStatusResolverTest {

    private val userRepo: AkilimoUserRepo = mockk(relaxed = true)
    private val appSettings: AppSettingsDataStore = mockk(relaxed = true)
    private val fertilizerRepo: SelectedFertilizerRepo = mockk(relaxed = true)
    private val investmentRepo: SelectedInvestmentRepo = mockk(relaxed = true)
    private val cassavaMarketRepo: SelectedCassavaMarketRepo = mockk(relaxed = true)
    private val maizePerformanceRepo: MaizePerformanceRepo = mockk(relaxed = true)
    private val produceMarketRepo: ProduceMarketRepo = mockk(relaxed = true)
    private val costsRepo: FieldOperationCostsRepo = mockk(relaxed = true)
    private val practiceRepo: CurrentPracticeRepo = mockk(relaxed = true)

    private lateinit var resolver: StepStatusResolver

    @Before
    fun setUp() {
        every { appSettings.akilimoUser } returns "user1"
        coEvery { userRepo.getUser("user1") } returns AkilimoUser(id = 1, userName = "user1")
        coEvery { fertilizerRepo.getSelectedByUser(1) } returns emptyList()
        coEvery { investmentRepo.getSelectedByUser(1) } returns null
        coEvery { cassavaMarketRepo.getSelectedByUser(1) } returns null
        coEvery { maizePerformanceRepo.getPerformanceForUser(1) } returns null
        coEvery { produceMarketRepo.getLastEntryForUser(1, any()) } returns null
        coEvery { costsRepo.getCostForUser(1) } returns null
        coEvery { practiceRepo.getPracticeForUser(1) } returns null
        resolver = StepStatusResolver(
            userRepo, appSettings, fertilizerRepo, investmentRepo, cassavaMarketRepo, maizePerformanceRepo,
            produceMarketRepo, costsRepo, practiceRepo
        )
    }

    private fun completed(task: EnumAdviceTask) =
        task.name to AdviceCompletion(task, EnumStepStatus.COMPLETED)

    private suspend fun statusOf(task: EnumAdviceTask, completions: Map<String, AdviceCompletion>) =
        resolver.resolve(listOf(task), completions).single().second

    @Test
    fun `completed fertilizer step drops to in progress when no fertilizer is selected`() = runTest {
        val task = EnumAdviceTask.AVAILABLE_FERTILIZERS

        assertEquals(EnumStepStatus.IN_PROGRESS, statusOf(task, mapOf(completed(task))))
    }

    @Test
    fun `completed fertilizer step stays completed while a fertilizer is selected`() = runTest {
        val task = EnumAdviceTask.AVAILABLE_FERTILIZERS
        coEvery { fertilizerRepo.getSelectedByUser(1) } returns
            listOf(SelectedFertilizer(userId = 1, fertilizerId = 5, fertilizerPriceId = null))

        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, mapOf(completed(task))))
    }

    @Test
    fun `completed yield step drops to in progress without a saved yield`() = runTest {
        val task = EnumAdviceTask.CURRENT_CASSAVA_YIELD
        coEvery { cassavaMarketRepo.getSelectedByUser(1) } returns
            SelectedCassavaMarketWithDetails(SelectedCassavaMarket(userId = 1, yieldId = null))

        assertEquals(EnumStepStatus.IN_PROGRESS, statusOf(task, mapOf(completed(task))))
    }

    @Test
    fun `completed yield step stays completed with a saved yield`() = runTest {
        val task = EnumAdviceTask.CURRENT_CASSAVA_YIELD
        coEvery { cassavaMarketRepo.getSelectedByUser(1) } returns
            SelectedCassavaMarketWithDetails(SelectedCassavaMarket(userId = 1, yieldId = 3))

        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, mapOf(completed(task))))
    }

    @Test
    fun `steps that were never completed keep their stored status`() = runTest {
        val task = EnumAdviceTask.AVAILABLE_FERTILIZERS

        assertEquals(EnumStepStatus.NOT_STARTED, statusOf(task, emptyMap()))
        assertEquals(
            EnumStepStatus.IN_PROGRESS,
            statusOf(task, mapOf(task.name to AdviceCompletion(task, EnumStepStatus.IN_PROGRESS)))
        )
    }

    @Test
    fun `completed dates step needs both a planting and a harvest date`() = runTest {
        val task = EnumAdviceTask.PLANTING_AND_HARVEST
        val completions = mapOf(completed(task))

        assertEquals(EnumStepStatus.IN_PROGRESS, statusOf(task, completions))

        coEvery { userRepo.getUser("user1") } returns AkilimoUser(
            id = 1, userName = "user1",
            plantingDate = LocalDate.of(2026, 3, 1), harvestDate = LocalDate.of(2026, 9, 1)
        )
        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, completions))
    }

    @Test
    fun `completed produce market step needs a saved entry of its own market type`() = runTest {
        val task = EnumAdviceTask.MAIZE_MARKET_OUTLET
        val completions = mapOf(completed(task))
        // Only a sweet potato entry exists: the maize step must not count it
        coEvery { produceMarketRepo.getLastEntryForUser(1, EnumMarketType.SWEET_POTATO_MARKET) } returns
            mockk<ProduceMarket>()

        assertEquals(EnumStepStatus.IN_PROGRESS, statusOf(task, completions))

        coEvery { produceMarketRepo.getLastEntryForUser(1, EnumMarketType.MAIZE_MARKET) } returns
            mockk<ProduceMarket>()
        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, completions))
    }

    @Test
    fun `completed manual tillage step needs a saved cost`() = runTest {
        val task = EnumAdviceTask.MANUAL_TILLAGE_COST
        val completions = mapOf(completed(task))
        coEvery { costsRepo.getCostForUser(1) } returns FieldOperationCost(userId = 1)

        assertEquals(EnumStepStatus.IN_PROGRESS, statusOf(task, completions))

        coEvery { costsRepo.getCostForUser(1) } returns FieldOperationCost(userId = 1, manualRidgeCost = 5000.0)
        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, completions))
    }

    @Test
    fun `completed manual tillage step stays completed when the farmer does no manual tillage`() = runTest {
        val task = EnumAdviceTask.MANUAL_TILLAGE_COST
        coEvery { costsRepo.getCostForUser(1) } returns FieldOperationCost(userId = 1)
        coEvery { practiceRepo.getPracticeForUser(1) } returns
            CurrentPractice(
                userId = 1, performPloughing = true, ploughingMethod = "TRACTOR",
                performRidging = true, ridgingMethod = "TRACTOR"
            )

        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, mapOf(completed(task))))
    }

    @Test
    fun `steps without a checkable answer keep their stored status`() = runTest {
        val task = EnumAdviceTask.TRACTOR_ACCESS

        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, mapOf(completed(task))))
    }

    @Test
    fun `stored status is kept when the user cannot be found`() = runTest {
        val task = EnumAdviceTask.AVAILABLE_FERTILIZERS
        coEvery { userRepo.getUser("user1") } returns null

        assertEquals(EnumStepStatus.COMPLETED, statusOf(task, mapOf(completed(task))))
    }
}
