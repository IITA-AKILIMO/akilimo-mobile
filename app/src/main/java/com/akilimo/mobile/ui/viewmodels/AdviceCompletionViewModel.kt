package com.akilimo.mobile.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akilimo.mobile.dto.AdviceCompletionDto
import com.akilimo.mobile.enums.EnumAdviceTask
import com.akilimo.mobile.enums.EnumStepStatus
import com.akilimo.mobile.entities.AdviceCompletion
import com.akilimo.mobile.repos.AdviceCompletionRepo
import com.akilimo.mobile.repos.StepStatusResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AdviceCompletionViewModel @Inject constructor(
    private val repo: AdviceCompletionRepo,
    private val resolver: StepStatusResolver
) : ViewModel() {

    val completions = repo.getAllCompletions()

    /** Status of each of [tasks], with a stored COMPLETED checked against the saved answers. */
    suspend fun resolveStatuses(
        tasks: List<EnumAdviceTask>,
        completions: Map<String, AdviceCompletion>
    ): List<Pair<EnumAdviceTask, EnumStepStatus>> = resolver.resolve(tasks, completions)

    fun updateStatus(dto: AdviceCompletionDto) = viewModelScope.launch {
        repo.updateStatus(dto)
    }

    companion object {
        /** Tasks, in display order, whose status is anything other than COMPLETED. */
        fun incompleteTasks(taskItems: List<Pair<EnumAdviceTask, EnumStepStatus>>): List<EnumAdviceTask> =
            taskItems.filter { (_, status) -> status != EnumStepStatus.COMPLETED }.map { it.first }

        /** Share of tasks that are COMPLETED, 0..1; 0 when there are no tasks. */
        fun progress(taskItems: List<Pair<EnumAdviceTask, EnumStepStatus>>): Float =
            if (taskItems.isEmpty()) 0f else 1f - incompleteTasks(taskItems).size.toFloat() / taskItems.size
    }
}
