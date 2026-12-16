package com.jero009.openglyph.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jero009.openglyph.R

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Kicker(stringResource(R.string.onboarding_kicker))
        Text("OPEN GLYPH", style = MaterialTheme.typography.headlineMedium, color = White)
        Text(stringResource(R.string.gallery_tagline), style = MaterialTheme.typography.bodyMedium, color = Dim)
        Spacer(Modifier.height(8.dp))
        Step("01", stringResource(R.string.onboarding_step1_title), stringResource(R.string.onboarding_step1_body))
        Step("02", stringResource(R.string.onboarding_step2_title), stringResource(R.string.onboarding_step2_body))
        Step("03", stringResource(R.string.onboarding_step3_title), stringResource(R.string.onboarding_step3_body))
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.onboarding_done), onDone, Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Step(number: String, title: String, body: String) {
    NtCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(number, style = MaterialTheme.typography.labelMedium, color = Dim)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title.uppercase(), style = MaterialTheme.typography.titleMedium, color = White)
                Text(body, style = MaterialTheme.typography.bodySmall, color = Dim)
            }
        }
    }
}
