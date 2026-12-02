package com.example.iptv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val LiveRed = Color(0xFFFF4D5E)

private fun dayLabel(offset: Int): String = when (offset) {
    0 -> L.t("Bugün", "Today")
    1 -> L.t("Yarın", "Tomorrow")
    -1 -> L.t("Dün", "Yesterday")
    else -> ""
}

private fun dateText(offset: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, offset)
    val f = SimpleDateFormat("d MMMM, EEEE", Locale(L.code()))
    return f.format(cal.time)
}

@Composable
fun FootballScreen(vm: MainViewModel) {
    BackHandler { vm.showFootball = false }
    val offset = vm.footballOffset
    val matches = vm.footballMatches
    val mainMatches = matches.filter { it.isMain }
    val others = matches.filter { !it.isMain }
    val other = vm.otherMatches
    val mainName = Football.leagues.firstOrNull { it.slug == vm.fbLeague }?.name ?: "League"
    var settings by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Liste her değiştiğinde (veri geç gelince üste eklenen maçlar yüzünden) en üstten başla
    LaunchedEffect(offset, matches, other) { listState.scrollToItem(0) }

    ScreenSurface {
        Box(Modifier.fillMaxSize()) {
            val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 132.dp
            val bottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp

            when {
                vm.footballLoading && matches.isEmpty() && other.isEmpty() ->
                    Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                vm.footballError != null && other.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    Arrangement.Center, Alignment.CenterHorizontally
                ) {
                    Text(vm.footballError!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.loadFootball(offset) }) { Text(L.t("Tekrar dene", "Retry")) }
                }
                matches.isEmpty() && other.isEmpty() && !vm.otherLoading -> Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                    Text(
                        L.t("Bu gün için gösterilecek maç yok.", "No matches to show for this day."),
                        textAlign = TextAlign.Center
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(), state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (mainMatches.isNotEmpty()) {
                        item(key = "h_sl") { SectionTitle(mainName) }
                        items(mainMatches, key = { it.id }) { MatchCard(it) { ch -> vm.jumpToChannel(ch) } }
                    }
                    if (others.isNotEmpty()) {
                        item(key = "h_sel") { SectionTitle(L.t("Seçili takımlar", "Selected teams")) }
                        items(others, key = { it.id }) { MatchCard(it) { ch -> vm.jumpToChannel(ch) } }
                    }
                    if (other.isNotEmpty() || vm.otherLoading) {
                        item(key = "h_other") { SectionTitle(L.t("Diğer sporlar", "Other sports")) }
                    }
                    if (other.isEmpty() && vm.otherLoading) {
                        item(key = "other_load") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                        }
                    }
                    if ("euroleague" in vm.fbSports && Football.elStatus.isNotEmpty() && other.none { it.leagueName == "EuroLeague" } &&
                        !Football.elStatus.endsWith("games loaded")
                    ) {
                        item(key = "el_status") {
                            Text(
                                "EuroLeague: " + Football.elStatus,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                    other.groupBy { it.leagueName }.forEach { (league, list) ->
                        item(key = "oh_$league") {
                            Text(
                                league, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                        items(list, key = { it.id }) { MatchCard(it) { ch -> vm.jumpToChannel(ch) } }
                    }
                }
            }

            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, L.t("Geri", "Back")) { vm.showFootball = false }
                    Spacer(Modifier.width(12.dp))
                    Row(
                        Modifier.weight(1f).clip(CircleShape).clickable { if (offset != 0) vm.loadFootball(0); scope.launch { listState.animateScrollToItem(0) } }
                            .glass(CircleShape).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.EmojiEvents, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            L.t("Günün maçları", "Today's matches"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(Icons.Filled.Tune, L.t("Maç ayarları", "Match settings")) { settings = true }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(Icons.Filled.Refresh, L.t("Yenile", "Refresh")) { vm.loadFootball(offset) }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().glass(CircleShape).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).clickable { vm.loadFootball(offset - 1) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, L.t("Önceki gün", "Previous day")) }
                    Column(
                        Modifier.weight(1f).clip(CircleShape).clickable { if (offset != 0) vm.loadFootball(0); scope.launch { listState.animateScrollToItem(0) } },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val lbl = dayLabel(offset)
                        if (lbl.isNotEmpty()) Text(lbl, fontWeight = FontWeight.SemiBold)
                        Text(
                            dateText(offset),
                            style = if (lbl.isEmpty()) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                            fontWeight = if (lbl.isEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (lbl.isEmpty()) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).clickable { vm.loadFootball(offset + 1) },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, L.t("Sonraki gün", "Next day")) }
                }
            }
            if (settings) FootballSettings(vm) { settings = false; vm.loadFootball(vm.footballOffset) }
        }
    }
}

@Composable
private fun TeamLine(name: String, logo: String?, score: String?, bold: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        AsyncImage(
            model = logo, contentDescription = null,
            modifier = Modifier.size(24.dp), contentScale = ContentScale.Fit
        )
        Spacer(Modifier.width(10.dp))
        Text(
            name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        if (score != null) Text(score, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FootballSettings(vm: MainViewModel, onClose: () -> Unit) {
    var custom by remember { mutableStateOf("") }
    val countryName = if (vm.country.length == 2) Locale("", vm.country).displayCountry else "?"
    GlassDialog(onClose) {
        DialogTitle(L.t("Maç ayarları", "Match settings"))
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(
                L.t("Bölge: {0}", "Region: {0}", countryName),
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.65f)
            )
            Spacer(Modifier.height(12.dp))
            Text(L.t("Ana lig", "Main league"), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Football.leagues.forEach { lg ->
                LangRow(lg.name, vm.fbLeague == lg.slug) { vm.chooseFbLeague(lg.slug) }
            }
            Spacer(Modifier.height(14.dp))
            Text(L.t("Kulüpler", "Clubs"), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            val presetLabels = Football.presetClubs.map { it.label }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presetLabels.forEach { lb ->
                    GlassChip(lb, selected = lb in vm.fbClubs, onClick = { vm.toggleFbClub(lb) })
                }
                vm.fbClubs.filter { it !in presetLabels }.forEach { lb ->
                    GlassChip(lb + "  ✕", selected = true, onClick = { vm.toggleFbClub(lb) })
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    custom, { custom = it }, Modifier.weight(1f),
                    label = { Text(L.t("Kulüp ekle", "Add a club")) }, singleLine = true
                )
                TextButton(onClick = { vm.addFbClub(custom); custom = "" }, enabled = custom.isNotBlank()) {
                    Text(L.t("Ekle", "Add"))
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(L.t("Sporlar", "Sports"), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Football.sports.forEach { sp ->
                    GlassChip(sp.name, selected = sp.key in vm.fbSports, onClick = { vm.toggleFbSport(sp.key) })
                }
            }
            TextButton(onClick = { vm.resetFbSettings() }) { Text(L.t("Varsayılana dön", "Reset to default")) }
        }
        DialogDone(onClose)
    }
}

@Composable
private fun MatchCard(m: Match, onChannel: (String) -> Unit) {
    val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    val homeWon = m.state == "post" && (m.homeScore?.toIntOrNull() ?: 0) > (m.awayScore?.toIntOrNull() ?: 0)
    val awayWon = m.state == "post" && (m.awayScore?.toIntOrNull() ?: 0) > (m.homeScore?.toIntOrNull() ?: 0)
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Yazı tipi büyütülse de saat bölünmesin: sütun içeriğe göre genişler (en az 58dp)
            Column(Modifier.widthIn(min = 58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when (m.state) {
                    "in" -> {
                        Text(L.t("CANLI", "LIVE"), color = LiveRed, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        if (m.clock.isNotBlank()) Text(m.clock, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false)
                    }
                    "post" -> Text(L.t("Bitti", "FT"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    else -> Text(
                        if (m.timeMs > 0) timeFmt.format(Date(m.timeMs)) else "--:--",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false
                    )
                }
            }
            Box(Modifier.width(1.dp).height(44.dp).background(Color.White.copy(alpha = 0.14f)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TeamLine(m.home, m.homeLogo, m.homeScore, homeWon)
                if (m.away.isNotEmpty()) TeamLine(m.away, m.awayLogo, m.awayScore, awayWon)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                m.leagueName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            m.channels.forEach { ch ->
                Spacer(Modifier.width(6.dp))
                Row(
                    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                        .clickable { onChannel(ch) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Tv, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(ch, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}
