package com.optionometer.android.ui.screener

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.optionometer.android.AppContainer
import com.optionometer.android.data.SavedScreenerInputs
import com.optionometer.android.ui.common.Formatters
import com.optionometer.core.market.MarketTime
import com.optionometer.core.marketdata.MarketDataException
import com.optionometer.core.service.ScreenRun
import com.optionometer.core.strategy.ScreenCriteria
import com.optionometer.core.strategy.Strategy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The input screen's editable values. */
data class ScreenerFields(
    val symbol: String,
    val minProbability: String,
    val minPercentBelow: String,
    val expiration: LocalDate,
) {
    data class Errors(val symbol: String? = null, val minProbability: String? = null, val minPercentBelow: String? = null) {
        val isEmpty get() = symbol == null && minProbability == null && minPercentBelow == null
    }

    fun errors(): Errors = Errors(
        symbol = if (symbol.isBlank()) "Enter a symbol" else null,
        minProbability = minProbability.toDoubleOrNull().let { if (it == null || it < 0.0 || it >= 100.0) "Percent from 0 to 99.99" else null },
        minPercentBelow = minPercentBelow.toDoubleOrNull().let { if (it == null || it < 0.0 || it >= 100.0) "Percent from 0 to 99.99" else null },
    )

    fun toSaved(): SavedScreenerInputs? = if (!errors().isEmpty) null else SavedScreenerInputs(
        symbol = symbol.trim().uppercase(),
        minProbability = minProbability.toDouble(),
        minPercentBelow = minPercentBelow.toDouble(),
        expiration = expiration,
    )
}

data class ScreenerUiState(
    val fields: ScreenerFields? = null,
    val running: Boolean = false,
    /** Error from the last screen or refresh attempt. */
    val error: String? = null,
    val run: ScreenRun? = null,
    val sortColumn: ResultColumn = ResultColumn.ANNUALIZED,
    val sortDescending: Boolean = true,
)

/**
 * State for one screener mode (inputs, latest results and sorting). It is
 * scoped to the activity so the input, results and chart screens share it.
 */
class ScreenerViewModel(val strategy: Strategy, private val container: AppContainer) : ViewModel() {

    private val repository = container.settingsRepository
    private val _state = MutableStateFlow(ScreenerUiState())
    val state: StateFlow<ScreenerUiState> = _state.asStateFlow()

    private val showResultsEvents = Channel<Unit>(Channel.BUFFERED)

    /** Emits when a screen started from the input screen finishes successfully. */
    val showResults: Flow<Unit> = showResultsEvents.receiveAsFlow()

    private var lastRequest: SavedScreenerInputs? = null
    private var job: Job? = null

    val today: LocalDate get() = MarketTime.today(container.clock)

    init {
        viewModelScope.launch {
            val saved = repository.screenerInputs(strategy.id).first()
            val expiration = saved.expiration?.takeIf { !it.isBefore(today) } ?: MarketTime.nextFriday(today)
            _state.update {
                it.copy(
                    fields = ScreenerFields(
                        symbol = saved.symbol,
                        minProbability = Formatters.editable(saved.minProbability),
                        minPercentBelow = Formatters.editable(saved.minPercentBelow),
                        expiration = expiration,
                    ),
                )
            }
        }
    }

    fun updateFields(transform: (ScreenerFields) -> ScreenerFields) {
        val fields = _state.value.fields ?: return
        val updated = transform(fields)
        _state.update { it.copy(fields = updated) }
        updated.toSaved()?.let { saved -> viewModelScope.launch { repository.saveScreenerInputs(strategy.id, saved) } }
    }

    /** Runs a screen with the current inputs and shows the results when done. */
    fun screen() {
        val request = _state.value.fields?.toSaved() ?: return
        run(request, showResultsWhenDone = true)
    }

    /** Re-runs the last screen with fresh data. */
    fun refresh() {
        lastRequest?.let { run(it, showResultsWhenDone = false) }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    fun sortBy(column: ResultColumn) = _state.update {
        if (it.sortColumn == column) {
            it.copy(sortDescending = !it.sortDescending)
        } else {
            // Like oomwin: numbers start highest-first, text starts A-Z.
            it.copy(sortColumn = column, sortDescending = column.numeric)
        }
    }

    private fun run(request: SavedScreenerInputs, showResultsWhenDone: Boolean) {
        if (job?.isActive == true) return
        _state.update { it.copy(running = true, error = null) }
        job = viewModelScope.launch {
            try {
                val settings = repository.settings.first()
                val criteria = ScreenCriteria(
                    minProbability = request.minProbability,
                    minPercentBelow = request.minPercentBelow,
                    minAnnualReturn = settings.minAnnualReturn,
                    minProfitPerShare = settings.minProfitAmount,
                    maxMargin = settings.maxMargin,
                    commissionPerContract = settings.commission,
                )
                val expiration = request.expiration ?: MarketTime.nextFriday(today)
                val run = container.screenerService.run(strategy, request.symbol, expiration, criteria, settings.maxStrikes)
                lastRequest = request
                _state.update { it.copy(running = false, run = run) }
                if (showResultsWhenDone) showResultsEvents.send(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: MarketDataException) {
                _state.update { it.copy(running = false, error = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(running = false, error = "Something went wrong: ${e.message ?: e.javaClass.simpleName}") }
            }
        }
    }
}
