package com.optionometer.android.ui.probability

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.chart.ChartTitleBar
import com.optionometer.android.ui.common.DateField
import com.optionometer.android.ui.common.ErrorBox
import com.optionometer.android.ui.common.Formatters
import com.optionometer.android.ui.common.NoticeText
import com.optionometer.android.ui.common.OomTopBar
import com.optionometer.android.ui.common.SymbolField
import com.optionometer.android.ui.theme.OomColors
import com.optionometer.core.market.MarketTime
import java.time.LocalDate

@Composable
fun ProbabilityInputScreen(viewModel: ProbabilityViewModel, onBack: () -> Unit, onShowChart: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.showChart.collect { onShowChart() } }

    Scaffold(topBar = { OomTopBar("Probability Calculator", onBack = onBack) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val fields = state.fields ?: return@Column
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SymbolField(fields.symbol, { v -> viewModel.updateFields { it.copy(symbol = v) } }, fields.symbolError)
                DateField(
                    label = "Date",
                    date = fields.date,
                    minDate = viewModel.today,
                    onDateChange = { d -> viewModel.updateFields { it.copy(date = d) } },
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = viewModel::calculate,
                    enabled = !state.running && fields.symbolError == null,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    if (state.running) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.size(12.dp))
                        Text("Calculating…", fontSize = 18.sp)
                    } else {
                        Text("Calculate", fontSize = 18.sp)
                    }
                }
                state.error?.let {
                    Spacer(Modifier.height(8.dp))
                    ErrorBox(it)
                }
                if (state.run != null && !state.running) {
                    TextButton(onClick = onShowChart, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("View last chart")
                    }
                }
            }
        }
    }
}

@Composable
fun ProbabilityChartScreen(viewModel: ProbabilityViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val run = state.run
    if (run == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fetchedDate = LocalDate.ofInstant(run.fetchedAt, MarketTime.ZONE)
    val dte = MarketTime.calendarDaysUntil(run.expiration.actual, fetchedDate)

    Column(
        Modifier
            .fillMaxSize()
            .background(OomColors.Highlight)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        ChartTitleBar(
            left = "${run.symbol}  ${Formatters.price(run.underlyingPrice)}",
            right = "${Formatters.date(run.expiration.actual)} · $dte DTE",
            onBack = onBack,
            stacked = !landscape,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .background(OomColors.ChartBackground)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            if (run.expiration.isSubstitute) {
                NoticeText(
                    "No ${run.symbol} options expire ${Formatters.shortDate(run.expiration.requested)}, " +
                        "so ${Formatters.shortDate(run.expiration.actual)} is used instead",
                )
            }
            Text(
                "Chance ${run.symbol} finishes below each price · fetched ${Formatters.timestamp(run.fetchedAt)}" +
                    if (run.curve.usesLowExtrapolation || run.curve.usesHighExtrapolation) " · dashed = estimated" else "",
                style = MaterialTheme.typography.bodySmall,
                color = OomColors.DisabledText,
            )
        }
        ProbabilityChart(
            curve = run.curve,
            ticker = run.symbol,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
