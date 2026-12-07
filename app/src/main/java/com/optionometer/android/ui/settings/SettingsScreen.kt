package com.optionometer.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.optionometer.android.data.AppSettings
import com.optionometer.android.data.RateLimitStatus
import com.optionometer.android.data.SettingsRepository
import com.optionometer.android.ui.common.Formatters
import com.optionometer.android.ui.common.NumberField
import com.optionometer.android.ui.common.OomTopBar
import com.optionometer.android.ui.theme.OomColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The Settings screen's editable text, one string per field. */
data class SettingsFields(
    val maxStrikes: String,
    val commission: String,
    val minAnnualReturn: String,
    val minProfitAmount: String,
    val maxMargin: String,
) {
    data class Errors(
        val maxStrikes: String? = null,
        val commission: String? = null,
        val minAnnualReturn: String? = null,
        val minProfitAmount: String? = null,
        val maxMargin: String? = null,
    ) {
        val isEmpty get() = listOf(maxStrikes, commission, minAnnualReturn, minProfitAmount, maxMargin).all { it == null }
    }

    fun errors(): Errors = Errors(
        maxStrikes = maxStrikes.toIntOrNull().let { if (it == null || it !in 2..1000) "Whole number from 2 to 1,000" else null },
        commission = commission.toDoubleOrNull().let { if (it == null || it < 0.0 || it > 100.0) "Amount from 0 to 100" else null },
        minAnnualReturn = minAnnualReturn.toDoubleOrNull().let { if (it == null || it < -1000.0 || it > 100_000.0) "Enter a percent" else null },
        minProfitAmount = minProfitAmount.toDoubleOrNull().let { if (it == null || it < 0.0 || it > 1000.0) "Amount from 0 to 1,000" else null },
        maxMargin = maxMargin.toDoubleOrNull().let { if (it == null || it < 1.0 || it > 1e9) "Amount of at least 1" else null },
    )

    /** The parsed settings, or null if any field is invalid. */
    fun toSettings(): AppSettings? = if (!errors().isEmpty) null else AppSettings(
        maxStrikes = maxStrikes.toInt(),
        commission = commission.toDouble(),
        minAnnualReturn = minAnnualReturn.toDouble(),
        minProfitAmount = minProfitAmount.toDouble(),
        maxMargin = maxMargin.toDouble(),
    )

    companion object {
        fun from(settings: AppSettings) = SettingsFields(
            maxStrikes = settings.maxStrikes.toString(),
            commission = Formatters.money(settings.commission),
            minAnnualReturn = Formatters.editable(settings.minAnnualReturn),
            minProfitAmount = Formatters.money(settings.minProfitAmount),
            maxMargin = Formatters.editable(settings.maxMargin),
        )
    }
}

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    var fields by mutableStateOf<SettingsFields?>(null)
        private set

    val rateLimit: StateFlow<RateLimitStatus?> =
        repository.rateLimit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { fields = SettingsFields.from(repository.settings.first()) }
    }

    /** Updates the text; valid values are saved right away. */
    fun update(transform: (SettingsFields) -> SettingsFields) {
        val updated = transform(fields ?: return)
        fields = updated
        updated.toSettings()?.let { settings -> viewModelScope.launch { repository.saveSettings(settings) } }
    }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val rateLimit by viewModel.rateLimit.collectAsState()
    Scaffold(topBar = { OomTopBar("Settings", onBack = onBack) }) { padding ->
        val fields = viewModel.fields
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (fields != null) {
                    val errors = fields.errors()
                    Column(
                        Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        NumberField(
                            "Max strikes", fields.maxStrikes, { v -> viewModel.update { it.copy(maxStrikes = v) } },
                            decimal = false, error = errors.maxStrikes,
                            supportingText = "Option strikes fetched per screen (each costs 1 API credit)",
                        )
                        NumberField(
                            "Commission", fields.commission, { v -> viewModel.update { it.copy(commission = v) } },
                            prefix = "$", error = errors.commission, supportingText = "Per contract, per leg",
                        )
                        NumberField(
                            "Min annual return", fields.minAnnualReturn, { v -> viewModel.update { it.copy(minAnnualReturn = v) } },
                            suffix = "%", error = errors.minAnnualReturn,
                        )
                        NumberField(
                            "Min profit amount", fields.minProfitAmount, { v -> viewModel.update { it.copy(minProfitAmount = v) } },
                            prefix = "$", error = errors.minProfitAmount,
                            supportingText = "Per share; prices with less profit don't count toward probability",
                        )
                        NumberField(
                            "Max margin", fields.maxMargin, { v -> viewModel.update { it.copy(maxMargin = v) } },
                            prefix = "$", error = errors.maxMargin, supportingText = "Used by every mode",
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            HorizontalDivider(color = OomColors.Border, modifier = Modifier.padding(bottom = 12.dp))
            Text(
                text = rateLimit?.let {
                    "Daily rate limit remaining: ${Formatters.wholeNumber(it.remaining)}\n(as of ${Formatters.timestamp(it.updatedAt)})"
                } ?: "Daily rate limit remaining: unknown until the first request",
                style = MaterialTheme.typography.bodyMedium,
                color = OomColors.Text,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
