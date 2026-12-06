package com.rakshachetna.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rakshachetna.app.ui.components.BrandMark
import com.rakshachetna.app.ui.components.PageHeading
import com.rakshachetna.app.ui.components.PanelTitle
import com.rakshachetna.app.ui.components.SafetyPage
import com.rakshachetna.app.ui.components.SafetyPanel
import com.rakshachetna.app.ui.components.SupportingText

@Composable
internal fun SplashScreen() {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        BrandMark()
        Text("RakshaChetna", style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
internal fun OnboardingScreen(onContinue: () -> Unit, onLogin: () -> Unit, onRegister: () -> Unit) {
    SafetyPage {
        BrandMark()
        PageHeading("Welcome to RakshaChetna", "An academic prototype for personal safety.")
        SafetyPanel {
            PanelTitle("What you can try")
            SupportingText("Check motion sensor availability and keep a trusted contact list on this device.")
        }
        SafetyPanel {
            PanelTitle("Emergency support")
            SupportingText("SOS opens emergency options. This prototype cannot send alerts or contact responders.")
        }
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Continue without an account")
        }
        OutlinedButton(onClick = onLogin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Sign in")
        }
        TextButton(onClick = onRegister, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Create an account")
        }
    }
}
