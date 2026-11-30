package com.akilimo.mobile.ui.screens.usecases

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.akilimo.mobile.ui.theme.AkilimoSpacing
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.akilimo.mobile.R
import com.akilimo.mobile.entities.CassavaYield
import com.akilimo.mobile.enums.EnumAdviceTask
import com.akilimo.mobile.enums.EnumAreaUnit
import com.akilimo.mobile.ui.components.compose.BackTopAppBar
import com.akilimo.mobile.ui.components.compose.SelectionCard
import com.akilimo.mobile.ui.components.compose.completeTask
import com.akilimo.mobile.ui.viewmodels.CassavaYieldViewModel
import com.akilimo.mobile.ui.components.compose.popBackStackSafely

private const val YIELD_LOW = 3.75
private const val YIELD_NORMAL = 11.25
private const val YIELD_HIGH = 18.75
private const val YIELD_VERY_HIGH = 26.25
private const val YIELD_EXCEPTIONAL = 33.75

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CassavaYieldScreen(
    navController: NavHostController,
    viewModel: CassavaYieldViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.seedRequest) {
        val areaUnit = state.seedRequest ?: return@LaunchedEffect
        viewModel.seedYields(buildCassavaYieldSeeds(context, areaUnit))
    }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            navController.completeTask(EnumAdviceTask.CURRENT_CASSAVA_YIELD)
            viewModel.onSaveHandled()
        }
    }
    SaveErrorEffect(state.saveFailed, snackbarHostState, viewModel::onSaveErrorShown)

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    @Composable
    fun YieldCard(yield: CassavaYield, grid: Boolean) {
        // Never use yield.imageRes: it holds an R.drawable ID saved by an older build, and IDs change per build.
        val imageRes = cassavaYieldImageRes(yield.sortOrder)
        SelectionCard(
            imageRes = imageRes,
            title = yield.yieldLabel,
            subtitle = yield.amountLabel,
            description = yield.description,
            isSelected = state.selectedYieldId == yield.id,
            isGridLayout = grid,
            onClick = { viewModel.selectYield(yield) }
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.lbl_typical_yield),
                collapsedTitle = stringResource(R.string.lbl_yield),
                scrollBehavior = scrollBehavior,
                onBack = { navController.popBackStackSafely() },
                actions = {
                    LayoutToggleButton(isGridLayout = state.isGridLayout, onToggle = viewModel::toggleLayout)
                }
            )
        },
        bottomBar = {
            FormSaveBar(
                enabled = state.selectedYieldId != null,
                isSaving = state.isSaving,
                disabledReason = stringResource(R.string.msg_select_an_option)
                    .takeIf { state.yields.isNotEmpty() },
                onSave = viewModel::saveSelection,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            // Seeding an empty DB also shows the spinner until the list arrives
            state.isLoading || (state.yields.isEmpty() && state.seedRequest != null) ->
                ListLoading(modifier = Modifier.padding(padding))

            state.yields.isEmpty() -> ListEmpty(
                message = stringResource(R.string.msg_no_options_available),
                showRefreshHint = false,
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = AkilimoSpacing.md),
            )

            state.isGridLayout -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = padding,
                horizontalArrangement = Arrangement.spacedBy(AkilimoSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AkilimoSpacing.xs),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AkilimoSpacing.xs)
            ) {
                items(state.yields, key = { it.id }) { yield -> YieldCard(yield, grid = true) }
            }

            else -> LazyColumn(
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(AkilimoSpacing.xs),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AkilimoSpacing.xs)
            ) {
                items(state.yields, key = { it.id }) { yield -> YieldCard(yield, grid = false) }
            }
        }
    }
}

/** Drawable for the yield option at [sortOrder] (1..5); a placeholder for anything else. */
@androidx.annotation.DrawableRes
internal fun cassavaYieldImageRes(sortOrder: Int): Int = when (sortOrder) {
    1 -> R.drawable.yield_less_than_7point5
    2 -> R.drawable.yield_7point5_to_15
    3 -> R.drawable.yield_15_to_22point5
    4 -> R.drawable.yield_22_to_30
    5 -> R.drawable.yield_more_than_30
    else -> R.drawable.yield_7point5_to_15
}

private fun buildCassavaYieldSeeds(
    context: android.content.Context,
    areaUnit: EnumAreaUnit
): List<CassavaYield> {
    data class YieldDef(
        val labelRes: Int,
        val yieldAmount: Double,
        val descRes: Int,
        val sortOrder: Int
    )

    val amountLabelRes: IntArray = when (areaUnit) {
        EnumAreaUnit.ACRE -> intArrayOf(
            R.string.yield_less_than_3_tonnes_per_acre, R.string.yield_3_to_6_tonnes_per_acre,
            R.string.yield_6_to_9_tonnes_per_acre, R.string.yield_9_to_12_tonnes_per_acre,
            R.string.yield_more_than_12_tonnes_per_acre
        )
        EnumAreaUnit.HA -> intArrayOf(
            R.string.yield_less_than_3_tonnes_per_hectare, R.string.yield_3_to_6_tonnes_per_hectare,
            R.string.yield_6_to_9_tonnes_per_hectare, R.string.yield_9_to_12_tonnes_per_hectare,
            R.string.yield_more_than_12_tonnes_per_hectare
        )
        EnumAreaUnit.ARE -> intArrayOf(
            R.string.yield_less_than_3_tonnes_per_are, R.string.yield_3_to_6_tonnes_per_are,
            R.string.yield_6_to_9_tonnes_per_are, R.string.yield_9_to_12_tonnes_per_are,
            R.string.yield_more_than_12_tonnes_per_are
        )
        EnumAreaUnit.M2 -> intArrayOf(
            R.string.yield_less_than_3_tonnes_per_meter, R.string.yield_3_to_6_tonnes_per_meter,
            R.string.yield_6_to_9_tonnes_per_meter, R.string.yield_9_to_12_tonnes_per_meter,
            R.string.yield_more_than_12_tonnes_per_meter
        )
    }

    val defs = listOf(
        YieldDef(R.string.fcy_lower, YIELD_LOW, R.string.lbl_low_yield, 1),
        YieldDef(R.string.fcy_about_the_same, YIELD_NORMAL, R.string.lbl_normal_yield, 2),
        YieldDef(R.string.fcy_somewhat_higher, YIELD_HIGH, R.string.lbl_high_yield, 3),
        YieldDef(R.string.fcy_2_3_times_higher, YIELD_VERY_HIGH, R.string.lbl_very_high_yield, 4),
        YieldDef(
            R.string.fcy_more_than_3_times_higher,
            YIELD_EXCEPTIONAL, R.string.lbl_very_high_yield, 5
        )
    )

    return defs.mapIndexed { index, def ->
        val desc = context.getString(def.descRes)
        val amountLabel = context.getString(amountLabelRes[index])
        CassavaYield.create(
            yieldAmount = def.yieldAmount,
            yieldLabel = context.getString(def.labelRes),
            description = desc
        ).copy(sortOrder = def.sortOrder).also {
            it.description = desc
            it.amountLabel = amountLabel
        }
    }
}
