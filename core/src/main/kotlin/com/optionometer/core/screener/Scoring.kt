package com.optionometer.core.screener

import com.optionometer.core.strategy.Evaluation

/** How much each metric counts toward the score. Weights should add up to 1. */
data class ScoreWeights(
    val annualizedReturn: Double,
    val probability: Double,
    val profitLossRatio: Double,
) {
    companion object {
        val DEFAULT = ScoreWeights(annualizedReturn = 0.8, probability = 0.1, profitLossRatio = 0.1)
    }
}

data class ScoredEvaluation(val evaluation: Evaluation, val score: Double)

object Scoring {

    /**
     * Scores each evaluation 0–100: every metric is converted to a percentile
     * rank among the candidates (like oomwin), then the ranks are combined
     * with [weights].
     */
    fun score(evaluations: List<Evaluation>, weights: ScoreWeights = ScoreWeights.DEFAULT): List<ScoredEvaluation> {
        val annualized = percentileRanks(evaluations.map { it.annualizedReturn })
        val probability = percentileRanks(evaluations.map { it.probability })
        val ratio = percentileRanks(evaluations.map { it.profitLossRatio })
        return evaluations.mapIndexed { i, evaluation ->
            ScoredEvaluation(
                evaluation = evaluation,
                score = weights.annualizedReturn * annualized[i] +
                    weights.probability * probability[i] +
                    weights.profitLossRatio * ratio[i],
            )
        }
    }

    /**
     * Percentile rank (0–100) of each value: the lowest gets 0 and the highest
     * 100, evenly spaced. Equal values share the same (average) rank. With
     * [ignoreNonPositive], values ≤ 0 always rank 0.
     */
    fun percentileRanks(values: List<Double>, ignoreNonPositive: Boolean = true): List<Double> {
        val n = values.size
        if (n == 0) return emptyList()
        val ranks = DoubleArray(n)
        if (n == 1) {
            ranks[0] = 100.0
        } else {
            val order = values.indices.sortedBy { values[it] }
            var start = 0
            while (start < n) {
                var end = start
                while (end + 1 < n && values[order[end + 1]] == values[order[start]]) end++
                val averageIndex = (start + end) / 2.0
                for (k in start..end) ranks[order[k]] = averageIndex * 100.0 / (n - 1)
                start = end + 1
            }
        }
        return values.indices.map { i -> if (ignoreNonPositive && values[i] <= 0.0) 0.0 else ranks[i] }
    }
}
