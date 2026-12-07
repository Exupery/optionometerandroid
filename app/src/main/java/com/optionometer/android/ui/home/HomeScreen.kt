package com.optionometer.android.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.optionometer.android.ui.common.OomTopBar
import com.optionometer.android.ui.theme.OomColors
import com.optionometer.core.strategy.Strategies
import com.optionometer.core.strategy.Strategy

@Composable
fun HomeScreen(
    onStrategy: (Strategy) -> Unit,
    onProbabilityCalculator: () -> Unit,
    onSettings: () -> Unit,
) {
    Scaffold(
        topBar = {
            OomTopBar(title = "Optionometer", actions = {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Strategies.all.forEach { strategy ->
                HomeButton(strategy.displayName) { onStrategy(strategy) }
            }
            HomeButton("Probability Calculator", onProbabilityCalculator)
        }
    }
}

@Composable
private fun HomeButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = OomColors.AlternateBase, contentColor = OomColors.Text),
        border = androidx.compose.foundation.BorderStroke(1.dp, OomColors.Border),
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(72.dp),
    ) {
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}
