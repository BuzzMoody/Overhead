package au.buzzmoody.overhead

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.ZoneId

const val EARLIER_HEADING = "Earlier"

/** The latest few alerts. Nothing at all if it isn't watching and there haven't been any. */
@Composable
fun Earlier(screen: Screen, most: Int, onShowAll: () -> Unit) {
    if (!screen.hasEarlier) return
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading(EARLIER_HEADING, Modifier.weight(1f).padding(vertical = 3.dp))
            // Also when there are none in the last 12 hours, as that's where to change it to 24.
            if (screen.past.isNotEmpty()) ShowAll(onShowAll)
        }
        val latest = screen.earlier.take(most)
        if (latest.isEmpty()) NoAlerts(screen)
        Rows { latest.forEachIndexed { i, alert -> AlertRow(screen, alert, i, latest.size) } }
    }
}

/** All of them, and it scrolls. */
@Composable
fun EarlierList(screen: Screen, modifier: Modifier = Modifier) {
    Column(modifier) {
        val count = screen.earlier.size
        Hours(screen, if (count == 1) "1 alert" else "$count alerts")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(GAP)) { earlier(screen) }
    }
}

/** What to call the list, and how far back it goes. */
@Composable
fun Hours(screen: Screen, heading: String) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Heading(heading, Modifier.weight(1f))
        SmallOneOf(HOURS, screen.settings.earlierHours, MaterialTheme.colorScheme.surfaceBright) { hours ->
            screen.update { it.copy(earlierHours = hours) }
        }
    }
}

private val HOURS = listOf(12 to "12 h", 24 to "24 h")

/** With [narrow], there's only room for how long ago they were, and that goes under the name. */
fun LazyListScope.earlier(screen: Screen, narrow: Boolean = false) {
    if (screen.earlier.isEmpty()) item { NoAlerts(screen) }
    for ((day, alerts) in screen.earlier.byDay(screen.now)) {
        item(key = day) { Heading(day, Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp)) }
        itemsIndexed(alerts, key = { _, it -> "${it.hex} ${it.at}" }) { i, alert ->
            AlertRow(screen, alert, i, alerts.size, clock = !narrow, narrow)
        }
    }
}

@Composable
private fun NoAlerts(screen: Screen) = Nothing("No alerts in the last ${screen.settings.earlierHours} hours")

/** With the [clock], it also says what time the alert was. */
@Composable
private fun AlertRow(screen: Screen, alert: PastAlert, row: Int, of: Int, clock: Boolean = false, narrow: Boolean = false) {
    val links = LocalUriHandler.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ago = ago(alert.at, screen.now)
    OneRow(row, of, Modifier.clickable(onClickLabel = "Open on ADS-B Exchange") { links.openUri(alert.link) }) {
        Icon(painterResource(alert.shape.icon), contentDescription = null, Modifier.size(19.dp))
        Column(Modifier.weight(1f)) {
            NameAndRegistration(alert.name, alert.registration, text(13, FontWeight.SemiBold))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    alert.details(short = narrow),
                    Modifier.weight(1f).alignByBaseline(),
                    color = muted,
                    style = text(11),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (narrow) Text(ago, Modifier.alignByBaseline(), style = title(12))
            }
        }
        if (!narrow) Column(horizontalAlignment = Alignment.End) {
            Text(ago, style = title(12.5))
            if (clock) {
                Text(clock(LocalTime.ofInstant(alert.at, ZoneId.systemDefault())), color = muted, style = text(11))
            }
        }
    }
}
