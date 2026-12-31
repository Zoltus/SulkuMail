package fi.sulku.sulkumail

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import fi.sulku.sulkumail.auth.attachSignIn

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        attachSignIn(this) // Sign-in screens (Google consent, Microsoft) open from this activity.
        if (savedInstanceState == null) openFromNotification(intent) // Not again after rotation.

        setContent {
            App()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFromNotification(intent)
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
