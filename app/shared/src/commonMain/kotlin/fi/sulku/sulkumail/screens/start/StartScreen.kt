package fi.sulku.sulkumail.screens.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.sulku.sulkumail.StartState
import fi.sulku.sulkumail.StartViewModel
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel

/** Shows [content] once the mail database is open. */
@Composable
fun StartScreen(viewModel: StartViewModel = koinViewModel(), content: @Composable () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        StartState.Open -> content()
        StartState.Opening -> Opening()
        is StartState.Failed -> OpeningFailed(current.message, onRetry = viewModel::open, onStartOver = viewModel::startOver)
    }
}

/** Usually over in a moment. Encrypting an old database can take seconds, so then it shows that it's working. */
@Composable
private fun Opening() {
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(500)
        isSlow = true
    }
    Surface(Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) { if (isSlow) CircularProgressIndicator() }
    }
}

@Composable
private fun OpeningFailed(message: String, onRetry: () -> Unit, onStartOver: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(25.dp).widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Couldn't open your mail", style = MaterialTheme.typography.headlineMedium)
            Text(
                "If trying again doesn't help, you can start over. That removes your accounts and downloaded mail " +
                    "from this device, and you add the accounts again. The mail itself stays in Gmail and Outlook."
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRetry) { Text("Try again") }
                TextButton(onClick = onStartOver) { Text("Start over", color = MaterialTheme.colorScheme.error) }
            }
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
