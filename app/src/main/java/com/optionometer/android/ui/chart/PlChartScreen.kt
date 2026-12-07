package com.optionometer.android.ui.chart

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import com.optionometer.android.ui.common.Formatters
import com.optionometer.android.ui.screener.ScreenerViewModel
import com.optionometer.android.ui.screener.tradeText
import com.optionometer.android.ui.theme.OomColors
import com.optionometer.core.market.MarketTime
import java.time.LocalDate

/** Full-screen P/L chart for one result row. */
@Composable
fun PlChartScreen(viewModel: ScreenerViewModel, index: Int, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val run = state.run
    val result = run?.outcome?.results?.getOrNull(index)
    if (run == null || result == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val evaluation = result.evaluation
    val fetchedDate = LocalDate.ofInstant(run.fetchedAt, MarketTime.ZONE)

    Column(
        Modifier
            .fillMaxSize()
            .background(OomColors.Highlight)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        ChartTitleBar(
            left = "${run.symbol}  ${Formatters.price(run.underlyingPrice)}",
            right = result.tradeText(),
            onBack = onBack,
            stacked = !landscape,
        )
        PlChart(
            trade = evaluation.trade,
            contracts = evaluation.contracts,
            ticker = run.symbol,
            underlyingPrice = run.underlyingPrice,
            distribution = evaluation.distribution,
            years = evaluation.distribution.years,
            dteDays = MarketTime.calendarDaysUntil(run.expiration.actual, fetchedDate),
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
