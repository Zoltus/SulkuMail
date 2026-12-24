package fi.sulku.sulkumail.screens.mail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import compose.icons.FeatherIcons
import compose.icons.feathericons.Check
import compose.icons.feathericons.ChevronDown
import compose.icons.feathericons.Eye
import compose.icons.feathericons.Globe
import compose.icons.feathericons.User
import compose.icons.feathericons.X
import fi.sulku.sulkumail.components.CoverWebView
import fi.sulku.sulkumail.data.model.Mail
import fi.sulku.sulkumail.data.model.RemoteContentRules
import fi.sulku.sulkumail.data.model.emailOf

/** Says that content from the internet is blocked, with a menu of choices to allow it. */
@Composable
internal fun RemoteContentBar(
    mail: Mail,
    blockedSites: Set<String>,
    onShowOnce: () -> Unit,
    onChangeRules: ((RemoteContentRules) -> RemoteContentRules) -> Unit,
    onClose: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    // A mail can name thousands; what isn't listed isn't allowed by "all listed above" either.
    val sites = blockedSites.take(MAX_SITES)
    fun allow(sites: Collection<String>) = onChangeRules { it.copy(sites = it.sites + sites) }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.height(36.dp).padding(start = 25.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "To protect your privacy, remote content in this mail is blocked.",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box {
                TextButton(onClick = { open = true }) {
                    Text("Options")
                    Icon(FeatherIcons.ChevronDown, contentDescription = null, Modifier.size(16.dp))
                }
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    shape = RoundedCornerShape(12.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.width(300.dp).padding(horizontal = 6.dp),
                ) {
                    CoverWebView()
                    @Composable
                    fun Choice(icon: ImageVector, text: String, onClick: () -> Unit) =
                        MenuRow(icon, text, onClick = { open = false; onClick() })

                    Choice(FeatherIcons.Eye, "Show in this mail only", onShowOnce)
                    // Saved choices don't apply to these, so only showing it once is offered.
                    if (!mail.mayBeFake) {
                        if (sites.isNotEmpty()) MenuHeading("Always allow site")
                        sites.forEach { site -> Choice(FeatherIcons.Globe, site) { allow(listOf(site)) } }
                        if (sites.size > 1) Choice(FeatherIcons.Check, "All ${sites.size} sites above") { allow(sites) }
                        MenuHeading("Always allow sender")
                        Choice(FeatherIcons.User, emailOf(mail.sender)) { onChangeRules { it.allowSender(mail) } }
                    }
                }
            }
            IconButton(onClick = onClose) { Icon(FeatherIcons.X, contentDescription = "Close", Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun MenuHeading(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp),
)

/** Lower than Material's menu item, with a rounded highlight. Long names wrap: the end shows whose site it is. */
@Composable
private fun MenuRow(icon: ImageVector, text: String, onClick: () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 10.dp),
    )
}

private const val MAX_SITES = 30
