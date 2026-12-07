package com.optionometer.android.ui.screener

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.common.ErrorBox
import com.optionometer.android.ui.common.Formatters
import com.optionometer.android.ui.common.NoticeText
import com.optionometer.android.ui.common.OomTopBar
import com.optionometer.android.ui.theme.OomColors
import com.optionometer.core.market.MarketTime
import com.optionometer.core.screener.ScoredEvaluation
import com.optionometer.core.service.ScreenRun
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Results can be refreshed once they are this old. */
private val REFRESH_AFTER: Duration = Duration.ofSeconds(60)

@Composable
fun ScreenerResultsScreen(viewModel: ScreenerViewModel, onBack: () -> Unit, onOpenChart: (index: Int) -> Unit) {
    val state by viewModel.state.collectAsState()
    val run = state.run
    if (run == null) {
        // e.g. the app was restarted by the system while on this screen
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val now by produceState(Instant.now()) {
        while (true) {
            value = Instant.now()
            delay(1_000)
        }
    }
    val canRefresh = !state.running && Duration.between(run.fetchedAt, now) >= REFRESH_AFTER
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Scaffold(
        topBar = {
            OomTopBar(viewModel.strategy.displayName, onBack = onBack, compact = landscape, actions = {
                if (state.running) {
                    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = viewModel::refresh, enabled = canRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                }
            })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ResultsHeader(run, now, landscape)
            state.error?.let { ErrorBox(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }
            if (run.outcome.results.isEmpty()) {
                Text(
                    "No trades matched. Try a lower minimum probability, a smaller distance below the price, " +
                        "a lower minimum annual return in Settings, or a different expiration.",
                    color = OomColors.Text,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                ResultsTable(
                    results = run.outcome.results,
                    columns = if (landscape) LANDSCAPE_COLUMNS else PORTRAIT_COLUMNS,
                    sortColumn = state.sortColumn,
                    sortDescending = state.sortDescending,
                    onSort = viewModel::sortBy,
                    onRowClick = onOpenChart,
                    rowPadding = if (landscape) 8.dp else 12.dp,
                )
            }
        }
    }
}

@Composable
private fun ResultsHeader(run: ScreenRun, now: Instant, landscape: Boolean) {
    val today = LocalDate.ofInstant(now, MarketTime.ZONE)
    val dte = MarketTime.calendarDaysUntil(run.expiration.actual, today)
    val matches = run.outcome.totalMatches
    val shown = run.outcome.results.size
    val matchText = when {
        matches == 0 -> "no matches"
        shown < matches -> "top $shown of ${Formatters.wholeNumber(matches)} matches"
        else -> "$matches ${if (matches == 1) "match" else "matches"}"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (landscape) 4.dp else 8.dp)) {
        val priceLine = "${run.symbol}  ${Formatters.price(run.underlyingPrice)}"
        val expirationLine = "Expires ${Formatters.date(run.expiration.actual)} · $dte DTE"
        val statusLine = "Updated ${Formatters.age(run.fetchedAt, now)} · $matchText"
        if (landscape) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(priceLine, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = OomColors.Text)
                Text("   $expirationLine", style = MaterialTheme.typography.bodyMedium, color = OomColors.Text)
                Text("   $statusLine", style = MaterialTheme.typography.bodySmall, color = OomColors.DisabledText)
            }
        } else {
            Text(priceLine, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = OomColors.Text)
            Text(expirationLine, style = MaterialTheme.typography.bodyMedium, color = OomColors.Text)
        }
        if (run.expiration.isSubstitute) {
            NoticeText(
                "No ${run.symbol} options expire ${Formatters.shortDate(run.expiration.requested)}, " +
                    "so ${Formatters.shortDate(run.expiration.actual)} is used instead",
            )
        }
        if (!landscape) {
            Text(statusLine, style = MaterialTheme.typography.bodySmall, color = OomColors.DisabledText)
        }
    }
}

private val PORTRAIT_COLUMNS = listOf(ResultColumn.PROBABILITY, ResultColumn.ANNUALIZED, ResultColumn.MAX_PROFIT, ResultColumn.STRIKES)
private val LANDSCAPE_COLUMNS = listOf(
    ResultColumn.PROBABILITY, ResultColumn.ANNUALIZED, ResultColumn.MAX_PROFIT, ResultColumn.MAX_LOSS, ResultColumn.TRADE,
)

private fun ResultColumn.weight(): Float = when (this) {
    ResultColumn.TRADE -> 3.2f
    ResultColumn.STRIKES -> 1.1f
    else -> 1f
}

@Composable
private fun ResultsTable(
    results: List<ScoredEvaluation>,
    columns: List<ResultColumn>,
    sortColumn: ResultColumn,
    sortDescending: Boolean,
    onSort: (ResultColumn) -> Unit,
    onRowClick: (index: Int) -> Unit,
    rowPadding: Dp,
) {
    // Rows keep their index in the run's results so the chart can find them.
    val rows = remember(results, sortColumn, sortDescending) { sortResults(results, sortColumn, sortDescending) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(OomColors.AlternateBase)
                .border(1.dp, OomColors.Border),
        ) {
            columns.forEach { column ->
                val arrow = if (column == sortColumn) (if (sortDescending) " ▼" else " ▲") else ""
                HeaderCell(column.title + arrow, column, Modifier.clickable { onSort(column) })
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(rows, key = { _, row -> row.index }) { position, row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (position % 2 == 0) OomColors.Base else OomColors.AlternateBase)
                        .clickable { onRowClick(row.index) }
                        .padding(vertical = rowPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    columns.forEach { column -> ValueCell(row.value, column) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.HeaderCell(text: String, column: ResultColumn, modifier: Modifier) {
    Box(
        modifier.weight(column.weight()).padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = if (column.numeric) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Text(text, color = OomColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun RowScope.ValueCell(result: ScoredEvaluation, column: ResultColumn) {
    val evaluation = result.evaluation
    val (text, color) = when (column) {
        ResultColumn.PROBABILITY -> Formatters.percent(evaluation.probability) to OomColors.Text
        ResultColumn.ANNUALIZED -> Formatters.percent(evaluation.annualizedReturn) to OomColors.forValue(evaluation.annualizedReturn)
        ResultColumn.MAX_PROFIT -> Formatters.dollars(evaluation.maxProfit) to OomColors.forValue(evaluation.maxProfit)
        ResultColumn.MAX_LOSS -> Formatters.dollars(evaluation.maxLoss) to OomColors.forValue(evaluation.maxLoss)
        ResultColumn.STRIKES -> evaluation.trade.strikesLabel() to OomColors.Text
        ResultColumn.TRADE -> result.tradeText() to OomColors.Text
    }
    Text(
        text,
        color = color,
        fontSize = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = if (column.numeric) TextAlign.End else TextAlign.Start,
        modifier = Modifier.weight(column.weight()).padding(horizontal = 6.dp),
    )
}
