package com.optionometer.android.ui.screener

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.common.DateField
import com.optionometer.android.ui.common.ErrorBox
import com.optionometer.android.ui.common.NumberField
import com.optionometer.android.ui.common.OomTopBar
import com.optionometer.android.ui.common.SymbolField

@Composable
fun ScreenerInputScreen(viewModel: ScreenerViewModel, onBack: () -> Unit, onShowResults: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.showResults.collect { onShowResults() } }

    Scaffold(topBar = { OomTopBar(viewModel.strategy.displayName, onBack = onBack) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val fields = state.fields ?: return@Column
            val errors = fields.errors()
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SymbolField(fields.symbol, { v -> viewModel.updateFields { it.copy(symbol = v) } }, errors.symbol)
                NumberField(
                    "Min probability", fields.minProbability,
                    { v -> viewModel.updateFields { it.copy(minProbability = v) } },
                    suffix = "%", error = errors.minProbability,
                )
                NumberField(
                    "Min strike below price", fields.minPercentBelow,
                    { v -> viewModel.updateFields { it.copy(minPercentBelow = v) } },
                    suffix = "%", error = errors.minPercentBelow,
                    supportingText = "How far below the current price the sold put must be",
                )
                DateField(
                    label = "Expiration",
                    date = fields.expiration,
                    minDate = viewModel.today,
                    onDateChange = { d -> viewModel.updateFields { it.copy(expiration = d) } },
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = viewModel::screen,
                    enabled = !state.running && errors.isEmpty,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    if (state.running) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.size(12.dp))
                        Text("Screening…", fontSize = 18.sp)
                    } else {
                        Text("Screen", fontSize = 18.sp)
                    }
                }
                state.error?.let {
                    Spacer(Modifier.height(8.dp))
                    ErrorBox(it)
                }
                if (state.run != null && !state.running) {
                    TextButton(onClick = onShowResults, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("View last results")
                    }
                }
            }
        }
    }
}
