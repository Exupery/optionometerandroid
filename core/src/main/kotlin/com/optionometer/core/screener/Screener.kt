package com.optionometer.core.screener

import com.optionometer.core.model.OptionChain
import com.optionometer.core.strategy.MarketContext
import com.optionometer.core.strategy.ScreenCriteria
import com.optionometer.core.strategy.Strategy
import java.time.Instant

data class ScreenOutcome(
    /** Best results by score, highest first, at most [Screener.maxResults]. */
    val results: List<ScoredEvaluation>,
    /** How many trades passed every filter (before the result cap). */
    val totalMatches: Int,
    /** How many candidate trades were evaluated. */
    val candidatesEvaluated: Int,
)

/** Runs a strategy over a chain: build candidates, evaluate, score, keep the best. */
class Screener(
    val maxResults: Int = DEFAULT_MAX_RESULTS,
    private val weights: ScoreWeights = ScoreWeights.DEFAULT,
) {
    fun screen(strategy: Strategy, chain: OptionChain, criteria: ScreenCriteria, now: Instant): ScreenOutcome {
        val market = MarketContext(
            underlying = chain.underlying,
            underlyingPrice = chain.underlyingPrice,
            expiration = chain.expiration,
            now = now,
        )
        val candidates = strategy.candidates(chain, criteria)
        val evaluations = candidates.mapNotNull { strategy.evaluate(it, market, criteria) }
        val best = Scoring.score(evaluations, weights)
            .sortedWith(
                compareByDescending<ScoredEvaluation> { it.score }
                    .thenByDescending { it.evaluation.annualizedReturn }
                    .thenByDescending { it.evaluation.probability },
            )
            .take(maxResults)
        return ScreenOutcome(best, totalMatches = evaluations.size, candidatesEvaluated = candidates.size)
    }

    companion object {
        const val DEFAULT_MAX_RESULTS = 50
    }
}
