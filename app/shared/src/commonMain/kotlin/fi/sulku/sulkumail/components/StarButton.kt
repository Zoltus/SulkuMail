package fi.sulku.sulkumail.components

import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import compose.icons.FeatherIcons
import compose.icons.feathericons.Star

@Composable
fun StarButton(isStarred: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    IconToggleButton(checked = isStarred, onCheckedChange = onChange, modifier = modifier) {
        Icon(
            FeatherIcons.Star,
            contentDescription = "Star",
            tint = if (isStarred) starColor else MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

private val starColor = Color(0xFFF5A300)
