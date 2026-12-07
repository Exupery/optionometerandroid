package com.optionometer.android.ui.screener

import com.optionometer.core.screener.ScoredEvaluation

/** Results table columns. The Score column is intentionally not shown. */
enum class ResultColumn(val title: String, val numeric: Boolean) {
    PROBABILITY("Probability", true),
    ANNUALIZED("Annualized", true),
    MAX_PROFIT("Max Profit", true),
    MAX_LOSS("Max Loss", true),
    STRIKES("Strikes", false),
    TRADE("Trade", false),
}

/** Header text: the strikes column reads "Strike" when every trade has a single leg (e.g. naked puts). */
fun ResultColumn.header(results: List<ScoredEvaluation>): String =
    if (this == ResultColumn.STRIKES && results.isNotEmpty() && results.all { it.evaluation.trade.legs.size == 1 }) {
        "Strike"
    } else {
        title
    }

/** "625 x BUY [PUT 698] - SELL [PUT 699]" */
fun ScoredEvaluation.tradeText(): String = "${evaluation.contracts} x ${evaluation.trade.description()}"

/**
 * Sorts results by [column], keeping each row's index in [results]. Strike
 * and trade columns sort by strike (numerically, lowest strike first).
 */
fun sortResults(
    results: List<ScoredEvaluation>,
    column: ResultColumn,
    descending: Boolean,
): List<IndexedValue<ScoredEvaluation>> {
    val comparator = comparatorFor(column).let { if (descending) it.reversed() else it }
    return results.withIndex().sortedWith(compareBy(comparator) { it.value })
}

private fun comparatorFor(column: ResultColumn): Comparator<ScoredEvaluation> = when (column) {
    ResultColumn.PROBABILITY -> compareBy { it.evaluation.probability }
    ResultColumn.ANNUALIZED -> compareBy { it.evaluation.annualizedReturn }
    ResultColumn.MAX_PROFIT -> compareBy { it.evaluation.maxProfit }
    ResultColumn.MAX_LOSS -> compareBy { it.evaluation.maxLoss }
    ResultColumn.STRIKES, ResultColumn.TRADE -> Comparator { a, b ->
        val sa = a.evaluation.trade.legs.map { it.strike }.sorted()
        val sb = b.evaluation.trade.legs.map { it.strike }.sorted()
        sa.zip(sb).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x.compareTo(y) } ?: sa.size.compareTo(sb.size)
    }
}
