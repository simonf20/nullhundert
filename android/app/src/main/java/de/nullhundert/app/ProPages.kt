package de.nullhundert.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val PRIVACY = "https://simonf20.github.io/nullhundert/datenschutz.html"
private const val SUBSCRIPTIONS = "https://play.google.com/store/account/subscriptions?sku=${Pro.MONTHLY}&package=de.nullhundert.app"

private val PARTS = listOf(
    Triple(R.drawable.profile_car, R.string.pro_car, R.string.pro_car_detail), Triple(R.drawable.route, R.string.pro_devices, R.string.pro_devices_detail),
    Triple(R.drawable.tab_motor, R.string.motor, R.string.pro_engine_detail), Triple(R.drawable.tab_speed, R.string.pro_shift, R.string.pro_shift_detail),
    Triple(R.drawable.play, R.string.pro_map, R.string.pro_map_detail), Triple(R.drawable.tab_runs, R.string.share, R.string.pro_share_detail)
)

/** Seite „Nullhundert Pro“: was dazugehört, Einmalkauf oder Abo. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProPage(padding: PaddingValues) = Page(padding) {
    val activity = LocalActivity.current ?: return@Page
    LaunchedEffect(Unit) {
        Pro.loadPrices()
        delay(8000)
        Pro.stopWaiting()
    }
    fun open(link: String) = try {
        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(activity, link, Toast.LENGTH_LONG).show()
    }
    val small = Modifier.padding(horizontal = 4.dp)
    Group {
        PARTS.forEachIndexed { i, (icon, name, detail) ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(i, PARTS.size), colors = listColors(), supportingContent = { Text(stringResource(detail)) },
                leadingContent = { Icon(painterResource(icon), null, Modifier.size(24.dp), MaterialTheme.colorScheme.primary) }
            ) { Text(stringResource(name)) }
        }
    }
    Soft(stringResource(R.string.pro_free), small)
    val owned = Pro.owned
    val prices = Pro.prices
    if (owned.isNotEmpty()) InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(R.drawable.check), null, tint = goodColor)
            Text(stringResource(if (Pro.ONCE in owned) R.string.pro_have else R.string.pro_have_month), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (Pro.pending) Soft(stringResource(R.string.pro_pending), small)
    if (owned.size > 1) Soft(stringResource(R.string.pro_both), small)
    if (prices == null) LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
    prices?.get(Pro.ONCE)?.takeIf { Pro.ONCE !in owned }?.let { Offer(activity, Pro.ONCE, R.string.pro_once, R.string.pro_once_detail, it, true) }
    prices?.get(Pro.MONTHLY)?.takeIf { owned.isEmpty() }?.let { Offer(activity, Pro.MONTHLY, R.string.pro_month, R.string.pro_month_detail, stringResource(R.string.pro_per_month, it), false) }
    if (prices != null && prices.isEmpty() && owned.isEmpty()) Soft(stringResource(R.string.pro_no_prices), small)
    if (Pro.tester) SwitchItem(stringResource(R.string.pro_plain), stringResource(R.string.pro_plain_detail), Pro.plain, 0, 1, Pro::showPlain)
    LinkItem(stringResource(R.string.pro_restore)) {
        Pro.refresh { found -> if (!found) Toast.makeText(activity, R.string.pro_none, Toast.LENGTH_LONG).show() }
    }
    if (Pro.MONTHLY in owned) LinkItem(stringResource(R.string.pro_manage)) { open(SUBSCRIPTIONS) }
    LinkItem(stringResource(R.string.privacy)) { open(PRIVACY) }
    prices?.get(Pro.MONTHLY)?.let { Soft(stringResource(R.string.pro_terms, it), small) }
}

@Composable
private fun Offer(activity: Activity, id: String, title: Int, detail: Int, price: String, main: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val colors = if (main) CardDefaults.cardColors(scheme.primaryContainer, scheme.onPrimaryContainer) else CardDefaults.cardColors(scheme.surfaceBright, scheme.onSurface)
    Card({ Pro.buy(activity, id) }, Modifier.fillMaxWidth(), shape = CardShape, colors = colors) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium)
            }
            Text(price, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Karte an einer Stelle, die zu Pro gehört */
@Composable
fun ProCard(onOpen: () -> Unit) = InfoCard {
    Text(stringResource(R.string.pro_engine_title), style = MaterialTheme.typography.titleMedium)
    Soft(stringResource(R.string.pro_engine_text), Modifier.padding(top = 4.dp))
    TextButton(onOpen, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.pro_see)) }
}
