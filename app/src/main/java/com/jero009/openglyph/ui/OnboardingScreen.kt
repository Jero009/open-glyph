package com.jero009.openglyph.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

/** v2.13 (mockup 13): brand kicker, welcome title, and the three steps in ONE container;
 *  minimal text - numbers plus titles only. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Black).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(64.dp))
        Kicker("OPEN GLYPH", Modifier.padding(start = 4.dp))
        PageTitle(stringResource(R.string.onboarding_kicker))
        Text(stringResource(R.string.gallery_tagline), style = MaterialTheme.typography.bodyMedium, color = Dim)
        Spacer(Modifier.height(96.dp))
        NtCard {
            Step("01", stringResource(R.string.onboarding_step1_title))
            Step("02", stringResource(R.string.onboarding_step2_title))
            Step("03", stringResource(R.string.onboarding_step3_title))
        }
        Spacer(Modifier.height(48.dp))
        PrimaryButton(stringResource(R.string.onboarding_done), onDone, Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Step(number: String, title: String) {
    androidx.compose.foundation.layout.Row(Modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(number, style = MaterialTheme.typography.labelMedium, color = Dim)
        Text(title, style = MaterialTheme.typography.titleMedium, color = White)
    }
}
