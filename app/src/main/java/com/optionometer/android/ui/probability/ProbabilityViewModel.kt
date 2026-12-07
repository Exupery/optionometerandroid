package com.optionometer.android.ui.probability

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.optionometer.android.AppContainer
import com.optionometer.android.data.SavedProbabilityInputs
import com.optionometer.core.market.MarketTime
import com.optionometer.core.marketdata.MarketDataException
import com.optionometer.core.service.ProbabilityRun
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

data class ProbabilityFields(val symbol: String, val date: LocalDate) {
    val symbolError: String? get() = if (symbol.isBlank()) "Enter a symbol" else null
}

data class ProbabilityUiState(
    val fields: ProbabilityFields? = null,
    val running: Boolean = false,
    val error: String? = null,
    val run: ProbabilityRun? = null,
)

class ProbabilityViewModel(private val container: AppContainer) : ViewModel() {

    private val repository = container.settingsRepository
    private val _state = MutableStateFlow(ProbabilityUiState())
    val state: StateFlow<ProbabilityUiState> = _state.asStateFlow()

    private val showChartEvents = Channel<Unit>(Channel.BUFFERED)
    val showChart: Flow<Unit> = showChartEvents.receiveAsFlow()

    private var job: Job? = null

    val today: LocalDate get() = MarketTime.today(container.clock)

    init {
        viewModelScope.launch {
            val saved = repository.probabilityInputs.first()
            val date = saved.date?.takeIf { !it.isBefore(today) } ?: MarketTime.nextFriday(today)
            _state.update { it.copy(fields = ProbabilityFields(saved.symbol, date)) }
        }
    }

    fun updateFields(transform: (ProbabilityFields) -> ProbabilityFields) {
        val updated = transform(_state.value.fields ?: return)
        _state.update { it.copy(fields = updated) }
        if (updated.symbolError == null) {
            viewModelScope.launch {
                repository.saveProbabilityInputs(SavedProbabilityInputs(updated.symbol.trim().uppercase(), updated.date))
            }
        }
    }

    fun calculate() {
        val fields = _state.value.fields ?: return
        if (fields.symbolError != null || job?.isActive == true) return
        _state.update { it.copy(running = true, error = null) }
        job = viewModelScope.launch {
            try {
                val settings = repository.settings.first()
                val run = container.probabilityService.run(fields.symbol, fields.date, settings.maxStrikes)
                _state.update { it.copy(running = false, run = run) }
                showChartEvents.send(Unit)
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
