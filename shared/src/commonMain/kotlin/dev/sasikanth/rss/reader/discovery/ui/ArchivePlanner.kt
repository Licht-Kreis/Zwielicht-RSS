// SPDX-License-Identifier: GPL-3.0-only
package dev.sasikanth.rss.reader.discovery.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.size.Size
import dev.sasikanth.rss.reader.components.ModalSheet
import dev.sasikanth.rss.reader.components.image.AsyncImage
import dev.sasikanth.rss.reader.core.model.local.ThemeVariant
import dev.sasikanth.rss.reader.core.network.zwielicht.*
import dev.sasikanth.rss.reader.media.LocalVisuals
import dev.sasikanth.rss.reader.media.siteSceneActive
import dev.sasikanth.rss.reader.platform.LocalLinkHandler
import dev.sasikanth.rss.reader.resources.icons.ArrowBack
import dev.sasikanth.rss.reader.resources.icons.CalendarClock
import dev.sasikanth.rss.reader.resources.icons.Check
import dev.sasikanth.rss.reader.resources.icons.Copy
import dev.sasikanth.rss.reader.resources.icons.Refresh
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.utils.LocalBlockImage
import dev.sasikanth.rss.reader.utils.toClipEntry
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private const val FULL_BANNERS_URL = "https://licht-kreis.github.io/archive/banners/"
private const val SILVER_PALACE_REDEEM_URL = "https://silverpalace.elementagames.com/special/gift/"

private object PlannerMemoryCache {
  var data: String = ""
  var bannersRaw: String = ""
  var updated: String = ""
  var bannerSchedule: BannerSchedule = BannerSchedule()
  var entriesByRegion: MutableMap<String, List<PlannerItem>> = mutableMapOf()
  var redeemedCodes: MutableSet<String> = mutableSetOf()
}

private fun formatPlannerUpdated(raw: String): String {
  if (raw.isBlank()) return ""
  return runCatching {
      val instant = Instant.parse(raw)
      val local = instant.toLocalDateTime(TimeZoneContext.System.currentTimeZone())
      val hh = local.hour.toString().padStart(2, '0')
      val mm = local.minute.toString().padStart(2, '0')
      val mon = local.month.number.toString().padStart(2, '0')
      val day = local.day.toString().padStart(2, '0')
      "${local.year}-$mon-$day $hh:$mm"
    }
    .getOrElse { raw.substringBefore(".").replace("T", " ") }
}

@Composable
internal fun PlannerEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
  TextButton(onClick = onClick, modifier = modifier.padding(horizontal = 12.dp)) {
    Icon(TwineIcons.CalendarClock, null, tint = AppTheme.colorScheme.primary)
    Spacer(Modifier.width(8.dp))
    Text("Event calendar, codes & banners", color = AppTheme.colorScheme.primary)
  }
}

/**
 * Full-screen Planner section reachable directly from the main navigation bar. Ports the full
 * feature set from `planner.js` and `banners/boards.js` (Events calendar grid, Redeem codes with
 * search/status/redeemed state, native Banners with artwork, regional windows, Character/Equipment
 * split, and exact per-game daily reset countdowns).
 */
@Composable
internal fun ArchivePlannerScreen(onBack: (() -> Unit)? = null, modifier: Modifier = Modifier) {
  val load: () -> Flow<String> = remember { { flow { emit(fetchPlannerDataDefault()) } } }
  val colors = AppTheme.colorScheme
  val hasScene = siteSceneActive()
  val isDark = AppTheme.isDark
  Surface(
    modifier = modifier.fillMaxSize(),
    color =
      when {
        !hasScene -> colors.surfaceContainerLowest
        isDark -> Color.Black.copy(alpha = 0.24f)
        else -> colors.surfaceContainerLowest.copy(alpha = 0.48f)
      },
    contentColor = colors.onSurface,
  ) {
    ArchivePlannerContent(
      load = load,
      showDoneButton = false,
      onDismiss = {},
      onBack = onBack,
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .padding(horizontal = 16.dp)
          .navigationBarsPadding(),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArchivePlanner(
  load: () -> Flow<String>,
  dismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  ModalSheet(
    onDismissRequest = dismiss,
    modifier = modifier,
    containerColor = colors.surfaceContainerLow,
    contentColor = colors.onSurface,
  ) {
    ArchivePlannerContent(
      load = load,
      showDoneButton = true,
      onDismiss = dismiss,
      modifier = Modifier.fillMaxWidth().fillMaxHeight(0.90f).padding(horizontal = 16.dp),
    )
  }
}

@Composable
private fun ArchivePlannerContent(
  load: () -> Flow<String>,
  showDoneButton: Boolean,
  onDismiss: () -> Unit,
  onBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val colors = AppTheme.colorScheme
  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val chipShape = if (isMetro) RoundedCornerShape(0.dp) else CircleShape
  val cardShape = if (isMetro) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp)

  var tab by rememberSaveable { mutableStateOf(PlannerTab.Events) }
  var region by rememberSaveable { mutableStateOf("america") }
  var selectedGame by rememberSaveable { mutableStateOf("") }
  var codeQuery by rememberSaveable { mutableStateOf("") }
  var codeFilter by rememberSaveable { mutableStateOf("all") }
  var bannerKind by rememberSaveable { mutableStateOf("character") }
  var showPast by rememberSaveable { mutableStateOf(false) }
  var data by remember { mutableStateOf(PlannerMemoryCache.data) }
  var bannersRaw by remember { mutableStateOf(PlannerMemoryCache.bannersRaw) }
  var updated by remember { mutableStateOf(PlannerMemoryCache.updated) }
  var bannerSchedule by remember { mutableStateOf(PlannerMemoryCache.bannerSchedule) }
  var entries by remember { mutableStateOf(PlannerMemoryCache.entriesByRegion[region].orEmpty()) }
  var retry by remember { mutableIntStateOf(0) }
  var failed by remember { mutableStateOf(false) }
  var bannersFailed by remember { mutableStateOf(false) }
  var loading by remember { mutableStateOf(PlannerMemoryCache.data.isEmpty()) }
  val kvStore = rememberArchiveKvStore()
  var showHealthDialog by remember { mutableStateOf(false) }
  var showShareDialog by remember { mutableStateOf(false) }
  var showBackupDialog by remember { mutableStateOf(false) }
  val redeemed = remember {
    mutableStateMapOf<String, Boolean>().apply {
      if (PlannerMemoryCache.redeemedCodes.isEmpty()) {
        val saved = decodeArchiveStringSet(kvStore.read(REDEEMED_CODES_STORAGE_KEY))
        PlannerMemoryCache.redeemedCodes.addAll(saved)
      }
      PlannerMemoryCache.redeemedCodes.forEach { put(it, true) }
    }
  }

  LaunchedEffect(retry) {
    val forceRefresh = retry > 0
    if (
      !forceRefresh &&
        PlannerMemoryCache.data.isNotEmpty() &&
        PlannerMemoryCache.bannersRaw.isNotEmpty()
    ) {
      loading = false
      return@LaunchedEffect
    }
    loading = true
    failed = false
    bannersFailed = false
    try {
      coroutineScope {
        launch {
          try {
            load().collect { raw ->
              data = raw
              PlannerMemoryCache.data = raw
              val parsedUpdated =
                withContext(Dispatchers.Default) {
                  runCatching { plannerUpdatedDate(raw) }.getOrDefault("")
                }
              updated = parsedUpdated
              PlannerMemoryCache.updated = parsedUpdated
              PlannerMemoryCache.entriesByRegion.clear()
            }
          } catch (e: CancellationException) {
            throw e
          } catch (_: Throwable) {
            failed = true
          }
        }
        launch {
          try {
            val rawBanners = fetchBannersDataDefault()
            bannersRaw = rawBanners
            PlannerMemoryCache.bannersRaw = rawBanners
            val parsedBanners =
              withContext(Dispatchers.Default) {
                runCatching { parseBannerSchedule(rawBanners) }.getOrDefault(BannerSchedule())
              }
            bannerSchedule = parsedBanners
            PlannerMemoryCache.bannerSchedule = parsedBanners
          } catch (e: CancellationException) {
            throw e
          } catch (_: Throwable) {
            bannersFailed = true
          }
        }
      }
    } finally {
      loading = false
    }
  }

  LaunchedEffect(data, region) {
    if (data.isEmpty()) {
      entries = emptyList()
      return@LaunchedEffect
    }
    val cached = PlannerMemoryCache.entriesByRegion[region]
    if (cached != null) {
      entries = cached
      return@LaunchedEffect
    }
    val parsed =
      withContext(Dispatchers.Default) {
        runCatching { plannerItems(data, region) }.getOrDefault(emptyList())
      }
    PlannerMemoryCache.entriesByRegion[region] = parsed
    entries = parsed
  }

  val today = remember {
    Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
  }
  var displayedMonth by remember { mutableStateOf(LocalDate(today.year, today.month, 1)) }
  var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
  val games =
    remember(entries, bannerSchedule, tab) {
      if (tab == PlannerTab.Banners && bannerSchedule.banners.isNotEmpty()) {
        bannerSchedule.banners.map { it.game }.distinct().sorted()
      } else {
        entries.filter { it.tab == tab }.map { it.game }.distinct().sorted()
      }
    }

  Column(modifier = modifier) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (onBack != null) {
        IconButton(onClick = onBack, modifier = Modifier.padding(end = 4.dp)) {
          Icon(TwineIcons.ArrowBack, "Back")
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Archive Planner",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text =
            if (updated.isNotBlank()) "Updated ${formatPlannerUpdated(updated)} · Local time"
            else "Events, redeem codes & native banners",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }
      IconButton(onClick = { retry++ }, enabled = !loading) {
        Icon(TwineIcons.Refresh, "Refresh planner")
      }
      if (showDoneButton) {
        TextButton(onClick = onDismiss) { Text("Done", color = colors.primary) }
      }
    }

    if (loading) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        color = colors.primary,
        trackColor = colors.surfaceContainerHighest.copy(alpha = 0.45f),
      )
    }

    if (showHealthDialog) {
      ArchiveHealthDialog(
        plannerUpdated = formatPlannerUpdated(updated),
        plannerFailed = failed,
        bannersFailed = bannersFailed,
        entries = entries,
        bannerSchedule = bannerSchedule,
        redeemedCount = redeemed.size,
        onRecheck = { retry++ },
        onDismiss = { showHealthDialog = false },
      )
    }
    if (showShareDialog) {
      ArchiveShareCardDialog(
        selectedGame = selectedGame,
        tab = tab,
        plannerUpdated = formatPlannerUpdated(updated),
        entries = entries,
        bannerSchedule = bannerSchedule,
        onDismiss = { showShareDialog = false },
      )
    }
    if (showBackupDialog) {
      ArchiveStateBackupDialog(
        redeemedCodes = PlannerMemoryCache.redeemedCodes.toSet(),
        updatedIso = updated,
        onImportCodes = { imported ->
          PlannerMemoryCache.redeemedCodes.addAll(imported)
          imported.forEach { redeemed[it] = true }
          kvStore.write(
            REDEEMED_CODES_STORAGE_KEY,
            encodeArchiveStringSet(PlannerMemoryCache.redeemedCodes),
          )
        },
        onDismiss = { showBackupDialog = false },
      )
    }

    // Compact utility actions matching website (#health, #share-dialog,
    // #export-state/#import-state)
    Row(
      modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(onClick = { showHealthDialog = true }) { Text("Health") }
      TextButton(onClick = { showShareDialog = true }) { Text("Share card") }
      TextButton(onClick = { showBackupDialog = true }) { Text("Backup / Import") }
    }

    // Primary tabs: Events | Codes | Banners
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      PlannerTab.entries.forEach { option ->
        val selected = option == tab
        Surface(
          shape = chipShape,
          color = if (selected) colors.primaryContainer else colors.surfaceContainer,
          contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
          border =
            BorderStroke(
              1.dp,
              if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
            ),
          modifier =
            Modifier.weight(1f).clip(chipShape).clickable {
              tab = option
              selectedGame = ""
              showPast = false
            },
        ) {
          val tabCount =
            when (option) {
              PlannerTab.Events -> entries.count { it.tab == PlannerTab.Events }
              PlannerTab.Codes -> entries.count { it.tab == PlannerTab.Codes }
              PlannerTab.Banners -> bannerSchedule.banners.size
            }
          Text(
            text = if (tabCount > 0) "${option.name} ($tabCount)" else option.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 9.dp),
          )
        }
      }
    }

    Spacer(Modifier.height(8.dp))

    // Game filter row
    if (games.isNotEmpty()) {
      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
      ) {
        item {
          FilterChip(
            selected = selectedGame.isEmpty(),
            onClick = { selectedGame = "" },
            label = { Text("All games") },
          )
        }
        items(games) { label ->
          FilterChip(
            selected = selectedGame == label,
            onClick = { selectedGame = if (selectedGame == label) "" else label },
            leadingIcon = { GameIconBadge(label, sizeDp = 18) },
            label = { Text(label) },
          )
        }
      }
    }

    if (loading) {
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        color = colors.primary,
      )
    }
    if ((tab != PlannerTab.Banners && failed) || (tab == PlannerTab.Banners && bannersFailed)) {
      Text(
        text =
          if (
            (tab != PlannerTab.Banners && data.isBlank()) ||
              (tab == PlannerTab.Banners && bannersRaw.isBlank())
          )
            "Unable to load live schedule. Tap refresh to retry."
          else "Offline · showing last loaded schedule",
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
      )
    }

    // Animated tab body (responsive multi-column on foldables & tablets)
    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val gridColumns =
        when {
          maxWidth >= 960.dp -> 3
          maxWidth >= 560.dp -> 2
          else -> 1
        }
      AnimatedContent(
        targetState = tab,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "plannerTabContent",
        modifier = Modifier.fillMaxSize(),
      ) { activeTab ->
        when (activeTab) {
          PlannerTab.Events -> {
            val eventRows =
              remember(entries, selectedGame) {
                entries.filter {
                  it.tab == PlannerTab.Events && (selectedGame.isEmpty() || it.game == selectedGame)
                }
              }
            val now = remember { Clock.System.now() }
            val filtered =
              remember(eventRows, selectedDate, showPast) {
                eventRows.filter { item ->
                  val matchesPast = if (selectedDate != null) true else item.ended(now) == showPast
                  val matchesDate =
                    selectedDate?.let { d ->
                      val s = item.start.take(10)
                      val e = item.end.ifBlank { s }.take(10)
                      val key = d.toString()
                      (s.isNotBlank() && key >= s && key <= e)
                    } ?: true
                  matchesPast && matchesDate
                }
              }
            LazyColumn(
              verticalArrangement = Arrangement.spacedBy(10.dp),
              contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            ) {
              item(key = "calendar_grid") {
                PlannerMonthGrid(
                  displayedMonth = displayedMonth,
                  today = today,
                  selectedDate = selectedDate,
                  events = eventRows,
                  cardShape = cardShape,
                  onPrevMonth = {
                    displayedMonth = displayedMonth.minus(1, DateTimeUnit.MONTH)
                    selectedDate = null
                  },
                  onNextMonth = {
                    displayedMonth = displayedMonth.plus(1, DateTimeUnit.MONTH)
                    selectedDate = null
                  },
                  onSelectDate = { d -> selectedDate = if (selectedDate == d) null else d },
                  onJumpToday = {
                    displayedMonth = LocalDate(today.year, today.month, 1)
                    selectedDate = today
                  },
                  onFullAgenda = {
                    selectedDate = null
                    showPast = false
                  },
                )
              }
              item(key = "events_toggle") {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  FilterChip(
                    selected = !showPast && selectedDate == null,
                    onClick = {
                      showPast = false
                      selectedDate = null
                    },
                    label = { Text("Active & upcoming") },
                  )
                  FilterChip(
                    selected = showPast && selectedDate == null,
                    onClick = {
                      showPast = true
                      selectedDate = null
                    },
                    label = { Text("Past") },
                  )
                }
              }
              if (filtered.isEmpty() && !loading) {
                item(key = "events_empty") {
                  PlannerEmptyCard(
                    message =
                      if (selectedDate != null) "No events scheduled on $selectedDate."
                      else "No matching events.",
                    cardShape = cardShape,
                  )
                }
              } else if (gridColumns == 1) {
                items(filtered) { item -> PlannerEventCard(item, cardShape) }
              } else {
                items(filtered.chunked(gridColumns)) { rowItems ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    rowItems.forEach { item ->
                      Box(modifier = Modifier.weight(1f)) { PlannerEventCard(item, cardShape) }
                    }
                    repeat(gridColumns - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                  }
                }
              }
            }
          }

          PlannerTab.Codes -> {
            val now = remember { Clock.System.now() }
            val allCodes =
              remember(entries, selectedGame) {
                entries.filter {
                  it.tab == PlannerTab.Codes && (selectedGame.isEmpty() || it.game == selectedGame)
                }
              }
            val filteredCodes =
              remember(allCodes, codeQuery, codeFilter, redeemed.toMap()) {
                val q = codeQuery.trim().lowercase()
                allCodes.filter { item ->
                  val isUsed = redeemed[item.key] == true
                  val isExpired = item.ended(now)
                  val statusMatches =
                    when (codeFilter) {
                      "active" -> !isExpired && !isUsed && item.status.lowercase() == "active"
                      "unverified" -> !isExpired && item.status.lowercase() != "active"
                      "redeemed" -> isUsed
                      "expired" -> isExpired
                      else -> true
                    }
                  val textMatches =
                    q.isEmpty() ||
                      item.title.lowercase().contains(q) ||
                      item.reward.lowercase().contains(q) ||
                      item.game.lowercase().contains(q)
                  statusMatches && textMatches
                }
              }
            LazyColumn(
              verticalArrangement = Arrangement.spacedBy(10.dp),
              contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            ) {
              item(key = "code_search") {
                OutlinedTextField(
                  value = codeQuery,
                  onValueChange = { codeQuery = it },
                  placeholder = { Text("Search codes or rewards") },
                  singleLine = true,
                  shape = cardShape,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
              item(key = "code_filters") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  val options =
                    listOf(
                      "all" to "All",
                      "active" to "Active",
                      "unverified" to "Unverified",
                      "redeemed" to "Redeemed",
                      "expired" to "Expired",
                    )
                  items(options) { (key, label) ->
                    FilterChip(
                      selected = codeFilter == key,
                      onClick = { codeFilter = key },
                      label = { Text(label) },
                    )
                  }
                }
              }
              if (filteredCodes.isEmpty() && !loading) {
                item(key = "codes_empty") {
                  PlannerEmptyCard(
                    message = "No redeem codes match your filters.",
                    cardShape = cardShape,
                  )
                }
              } else if (gridColumns == 1) {
                itemsIndexed(filteredCodes, key = { idx, it -> "code_${idx}_${it.key}" }) { _, item
                  ->
                  PlannerCodeCard(
                    entry = item,
                    cardShape = cardShape,
                    isRedeemed = redeemed[item.key] == true,
                    isExpired = item.ended(now),
                    onToggleRedeemed = {
                      if (redeemed[item.key] == true) {
                        redeemed.remove(item.key)
                        PlannerMemoryCache.redeemedCodes.remove(item.key)
                      } else {
                        redeemed[item.key] = true
                        PlannerMemoryCache.redeemedCodes.add(item.key)
                      }
                      kvStore.write(
                        REDEEMED_CODES_STORAGE_KEY,
                        encodeArchiveStringSet(PlannerMemoryCache.redeemedCodes),
                      )
                    },
                  )
                }
              } else {
                itemsIndexed(
                  filteredCodes.chunked(gridColumns),
                  key = { idx, _ -> "code_row_$idx" },
                ) { _, rowItems ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    rowItems.forEach { item ->
                      Box(modifier = Modifier.weight(1f)) {
                        PlannerCodeCard(
                          entry = item,
                          cardShape = cardShape,
                          isRedeemed = redeemed[item.key] == true,
                          isExpired = item.ended(now),
                          onToggleRedeemed = {
                            if (redeemed[item.key] == true) {
                              redeemed.remove(item.key)
                              PlannerMemoryCache.redeemedCodes.remove(item.key)
                            } else {
                              redeemed[item.key] = true
                              PlannerMemoryCache.redeemedCodes.add(item.key)
                            }
                            kvStore.write(
                              REDEEMED_CODES_STORAGE_KEY,
                              encodeArchiveStringSet(PlannerMemoryCache.redeemedCodes),
                            )
                          },
                        )
                      }
                    }
                    repeat(gridColumns - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                  }
                }
              }
            }
          }

          PlannerTab.Banners -> {
            val links = LocalLinkHandler.current
            val scope = rememberCoroutineScope()
            var nowEpochSec by remember { mutableStateOf(Clock.System.now().epochSeconds) }
            LaunchedEffect(Unit) {
              while (true) {
                delay(1000L)
                nowEpochSec = Clock.System.now().epochSeconds
              }
            }
            val nowInstant = remember(nowEpochSec / 60L) { Clock.System.now() }
            val filteredBanners =
              remember(
                bannerSchedule.banners,
                selectedGame,
                bannerKind,
                showPast,
                region,
                nowInstant,
              ) {
                bannerSchedule.banners
                  .filter { b ->
                    val matchesGame = selectedGame.isEmpty() || b.game == selectedGame
                    val matchesKind =
                      when (bannerKind) {
                        "equipment" -> b.isEquipment
                        else -> !b.isEquipment
                      }
                    val matchesTime = b.isEnded(nowInstant, region) == showPast
                    matchesGame && matchesKind && matchesTime
                  }
                  .sortedWith(
                    compareBy<BannerEntry> { it.isEnded(nowInstant, region) }
                      .thenBy { it.isUpcoming(nowInstant, region) }
                      .thenBy { it.endInstant(region)?.toEpochMilliseconds() ?: Long.MAX_VALUE }
                  )
              }
            LazyColumn(
              verticalArrangement = Arrangement.spacedBy(10.dp),
              contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
            ) {
              item(key = "reset_strip") {
                ServerResetStrip(
                  servers = bannerSchedule.servers,
                  selectedGame = selectedGame,
                  selectedRegion = region,
                  nowEpochSec = nowEpochSec,
                  cardShape = cardShape,
                  onSelectRegion = { region = it },
                )
              }
              item(key = "banner_filters") {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  FilterChip(
                    selected = bannerKind == "character",
                    onClick = { bannerKind = "character" },
                    label = { Text("Characters") },
                  )
                  FilterChip(
                    selected = bannerKind == "equipment",
                    onClick = { bannerKind = "equipment" },
                    label = { Text("Equipment") },
                  )
                  Spacer(Modifier.weight(1f))
                  FilterChip(
                    selected = showPast,
                    onClick = { showPast = !showPast },
                    label = { Text(if (showPast) "Past" else "Live") },
                  )
                }
              }
              if (filteredBanners.isEmpty() && !loading) {
                item(key = "banners_empty") {
                  PlannerEmptyCard(
                    message =
                      if (bannerSchedule.banners.isEmpty())
                        "Unable to load live banner schedule yet."
                      else "No matching ${bannerKind} banners in this window.",
                    cardShape = cardShape,
                  )
                }
              } else if (gridColumns == 1) {
                itemsIndexed(filteredBanners, key = { idx, it -> "banner_${idx}_${it.id}" }) {
                  _,
                  banner ->
                  NativeBannerCard(
                    banner = banner,
                    region = region,
                    nowEpochSec = nowEpochSec,
                    cardShape = cardShape,
                    chipShape = chipShape,
                  )
                }
              } else {
                itemsIndexed(
                  filteredBanners.chunked(gridColumns),
                  key = { idx, _ -> "banner_row_$idx" },
                ) { _, rowItems ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    rowItems.forEach { banner ->
                      Box(modifier = Modifier.weight(1f)) {
                        NativeBannerCard(
                          banner = banner,
                          region = region,
                          nowEpochSec = nowEpochSec,
                          cardShape = cardShape,
                          chipShape = chipShape,
                        )
                      }
                    }
                    repeat(gridColumns - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                  }
                }
              }
              item(key = "banners_web_link") {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text =
                      if (bannerSchedule.checked.isNotBlank())
                        "Synced ${localTime(bannerSchedule.checked)}"
                      else "Schema v${bannerSchedule.schema}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                  )
                  TextButton(onClick = { scope.launch { links.openLink(FULL_BANNERS_URL) } }) {
                    Text("Open web tracker ↗")
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NativeBannerCard(
  banner: BannerEntry,
  region: String,
  nowEpochSec: Long,
  cardShape: RoundedCornerShape,
  chipShape: RoundedCornerShape,
) {
  val colors = AppTheme.colorScheme
  val links = LocalLinkHandler.current
  val scope = rememberCoroutineScope()
  val now = Instant.fromEpochSeconds(nowEpochSec)
  val isEnded = banner.isEnded(now, region)
  val isUpcoming = banner.isUpcoming(now, region)
  val window = remember(banner, region) { banner.windowFor(region) }
  val countdownText =
    remember(banner, region, nowEpochSec / 60L) {
      when {
        isEnded -> "Ended"
        isUpcoming -> {
          val start = banner.startInstant(region)
          if (start != null) "Starts in ${formatDurationShort(start.epochSeconds - nowEpochSec)}"
          else "Upcoming"
        }
        else -> {
          val end = banner.endInstant(region)
          if (end != null) "Ends in ${formatDurationShort(end.epochSeconds - nowEpochSec)}"
          else "Active"
        }
      }
    }
  val certaintyLabel =
    when (banner.certainty.lowercase()) {
      "confirmed" -> "Confirmed"
      "approx" -> "Approx"
      "estimate" -> "Estimate"
      else -> banner.certainty.replaceFirstChar { it.uppercase() }
    }

  Surface(
    shape = cardShape,
    color = colors.surfaceContainer,
    contentColor = colors.onSurface,
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (!isEnded && !isUpcoming) colors.primary.copy(alpha = 0.45f)
          else colors.outlineVariant.copy(alpha = 0.45f),
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      val art = banner.displayArt
      if (art != null && !LocalBlockImage.current) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(if (banner.poster != null) 168.dp else 188.dp)
              .clip(cardShape)
        ) {
          AsyncImage(
            url = art,
            contentDescription = banner.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            size = Size(720, 420),
          )
          // Status pill top-right
          Surface(
            shape = chipShape,
            color =
              when {
                isEnded -> Color.Black.copy(alpha = 0.72f)
                isUpcoming -> Color(0xFF1A4B6E).copy(alpha = 0.90f)
                else -> Color(0xFF1B5E20).copy(alpha = 0.90f)
              },
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
          ) {
            Text(
              text = countdownText,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          // Game + Rerun pills top-left
          Row(
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Surface(
              shape = chipShape,
              color = Color.Black.copy(alpha = 0.72f),
              contentColor = Color.White,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                GameIconBadge(banner.game, sizeDp = 14)
                Text(
                  text = banner.game,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
            if (banner.rerun) {
              Surface(
                shape = chipShape,
                color = Color(0xFFEF6C00).copy(alpha = 0.92f),
                contentColor = Color.White,
              ) {
                Text(
                  text = "Rerun",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = banner.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          val verPhase =
            listOfNotNull(
                banner.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                banner.phase.takeIf { it.isNotBlank() }?.let { "P$it" },
              )
              .joinToString(" ")
          if (verPhase.isNotBlank()) {
            Surface(shape = chipShape, color = colors.surfaceContainerHighest) {
              Text(
                text = verPhase,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
        }

        if (banner.title.isNotBlank()) {
          Text(
            text = banner.title,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (banner.isEquipment) {
            BannerMetaChip(
              "Equipment",
              chipShape,
              colors.primaryContainer,
              colors.onPrimaryContainer,
            )
            if (banner.character.isNotBlank()) {
              BannerMetaChip(
                "For ${banner.character}",
                chipShape,
                colors.surfaceContainerHighest,
                colors.onSurface,
              )
            }
          }
          if (banner.element.isNotBlank()) {
            BannerMetaChip(
              banner.element,
              chipShape,
              colors.primaryContainer,
              colors.onPrimaryContainer,
            )
          }
          if (certaintyLabel.isNotBlank()) {
            BannerMetaChip(
              certaintyLabel,
              chipShape,
              colors.surfaceContainerHighest,
              colors.onSurfaceVariant,
            )
          }
          if (banner.gear.isNotBlank()) {
            BannerMetaChip(
              "Gear: ${banner.gear}",
              chipShape,
              colors.surfaceContainerHighest,
              colors.onSurface,
            )
          }
        }

        if (banner.lineup.isNotBlank()) {
          Text(
            text = "Rate-up: ${banner.lineup}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }

        val dates =
          listOf(window.start, window.end)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" – ") { localTime(it) }
        if (dates.isNotBlank()) {
          Text(
            text = dates,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
          )
        }

        if (banner.url != null || banner.post != null) {
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            banner.url?.let { url ->
              TextButton(onClick = { scope.launch { links.openLink(url) } }) { Text("Details ↗") }
            }
            banner.post?.let { postUrl ->
              if (postUrl != banner.url) {
                TextButton(onClick = { scope.launch { links.openLink(postUrl) } }) {
                  Text("Post ↗")
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BannerMetaChip(
  label: String,
  shape: RoundedCornerShape,
  containerColor: Color,
  contentColor: Color,
) {
  Surface(shape = shape, color = containerColor, contentColor = contentColor) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
    )
  }
}

private fun formatDurationShort(totalSeconds: Long): String {
  val clamped = maxOf(0L, totalSeconds)
  val days = clamped / 86_400L
  val hours = (clamped % 86_400L) / 3_600L
  val minutes = (clamped % 3_600L) / 60L
  return when {
    days > 0 -> "${days}d ${hours}h"
    hours > 0 -> "${hours}h ${minutes}m"
    else -> "${minutes}m"
  }
}

@Composable
private fun PlannerMonthGrid(
  displayedMonth: LocalDate,
  today: LocalDate,
  selectedDate: LocalDate?,
  events: List<PlannerItem>,
  cardShape: RoundedCornerShape,
  onPrevMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onJumpToday: () -> Unit,
  onFullAgenda: () -> Unit,
) {
  val colors = AppTheme.colorScheme
  val monthName =
    remember(displayedMonth) {
      val m =
        listOf(
          "January",
          "February",
          "March",
          "April",
          "May",
          "June",
          "July",
          "August",
          "September",
          "October",
          "November",
          "December",
        )[displayedMonth.month.number - 1]
      "$m ${displayedMonth.year}"
    }
  val firstDayOfMonth = LocalDate(displayedMonth.year, displayedMonth.month, 1)
  val startOffset = firstDayOfMonth.dayOfWeek.ordinal // Monday=0 .. Sunday=6
  val daysInMonth =
    remember(displayedMonth) {
      val next = firstDayOfMonth.plus(1, DateTimeUnit.MONTH)
      next.minus(1, DateTimeUnit.DAY).day
    }
  val totalCells = ((startOffset + daysInMonth + 6) / 7) * 7

  Surface(
    shape = cardShape,
    color = colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevMonth, modifier = Modifier.size(34.dp)) {
          Icon(TwineIcons.ArrowBack, "Previous month", modifier = Modifier.size(18.dp))
        }
        Text(
          text = monthName,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNextMonth, modifier = Modifier.size(34.dp)) {
          Icon(
            TwineIcons.ArrowBack,
            "Next month",
            modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f },
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
          Text(
            text = d,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
          )
        }
      }

      for (row in 0 until (totalCells / 7)) {
        Row(modifier = Modifier.fillMaxWidth()) {
          for (col in 0 until 7) {
            val cellIndex = row * 7 + col
            val dayNum = cellIndex - startOffset + 1
            if (dayNum < 1 || dayNum > daysInMonth) {
              Spacer(modifier = Modifier.weight(1f).height(32.dp))
            } else {
              val date = LocalDate(displayedMonth.year, displayedMonth.month, dayNum)
              val key = date.toString()
              val hasStart = events.any { it.start.take(10) == key }
              val hasEnd = events.any { it.end.take(10) == key && it.start.take(10) != key }
              val isToday = date == today
              val isSelected = date == selectedDate
              Column(
                modifier =
                  Modifier.weight(1f)
                    .height(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                      when {
                        isSelected -> colors.primary
                        isToday -> colors.primaryContainer.copy(alpha = 0.55f)
                        else -> Color.Transparent
                      }
                    )
                    .clickable { onSelectDate(date) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
              ) {
                Text(
                  text = dayNum.toString(),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                  color =
                    when {
                      isSelected -> colors.onPrimary
                      isToday -> colors.onPrimaryContainer
                      else -> colors.onSurface
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                  if (hasStart) {
                    Box(
                      Modifier.size(4.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.onPrimary else Color(0xFF20D5FF))
                    )
                  }
                  if (hasEnd) {
                    Box(
                      Modifier.size(4.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.onPrimary else Color(0xFFFFB74D))
                    )
                  }
                }
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF20D5FF)))
          Text(
            "Start",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
          Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFB74D)))
          Text("End", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        Row {
          TextButton(onClick = onJumpToday) { Text("Today") }
          TextButton(onClick = onFullAgenda) { Text("Full agenda") }
        }
      }
    }
  }
}

@Composable
private fun PlannerEventCard(entry: PlannerItem, cardShape: RoundedCornerShape) {
  val scope = rememberCoroutineScope()
  val links = LocalLinkHandler.current
  val calendar = remember(entry) { entry.calendarWindow() }
  val colors = AppTheme.colorScheme
  Surface(
    shape = cardShape,
    color = colors.surfaceContainer,
    contentColor = colors.onSurface,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
  ) {
    Column(
      Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      val art = entry.picture
      if (art != null && !LocalBlockImage.current) {
        AsyncImage(
          url = art,
          contentDescription = entry.title,
          modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(cardShape),
          contentScale = ContentScale.Crop,
          size = Size(720, 420),
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        GameIconBadge(entry.game, sizeDp = 20)
        Text(entry.game, style = MaterialTheme.typography.labelMedium, color = colors.primary)
      }
      Text(
        entry.title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      val dates =
        listOf(entry.start, entry.end)
          .filter { it.isNotEmpty() }
          .distinct()
          .joinToString(" – ") { localTime(it) }
      if (dates.isNotEmpty()) {
        Text(dates, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
      if (entry.detail.isNotEmpty()) {
        Text(
          entry.detail,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (links.canCreateCalendarEvent && calendar != null) {
          TextButton(
            onClick = {
              links.createCalendarEvent(
                "${entry.game} · ${entry.title}",
                listOfNotNull(entry.detail, entry.link).joinToString("\n").trim(),
                calendar.startMillis,
                calendar.endMillis,
                calendar.allDay,
              )
            }
          ) {
            Icon(TwineIcons.CalendarClock, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add to calendar")
          }
        }
        entry.link?.let { url ->
          TextButton(onClick = { scope.launch { links.openLink(url) } }) { Text("Source ↗") }
        }
      }
    }
  }
}

@Composable
private fun PlannerCodeCard(
  entry: PlannerItem,
  cardShape: RoundedCornerShape,
  isRedeemed: Boolean,
  isExpired: Boolean,
  onToggleRedeemed: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  val clipboard = LocalClipboard.current
  val links = LocalLinkHandler.current
  val colors = AppTheme.colorScheme
  var copied by remember(entry.key) { mutableStateOf(false) }

  LaunchedEffect(copied) {
    if (copied) {
      delay(1800)
      copied = false
    }
  }

  val statusLabel =
    when {
      isExpired -> "Expired"
      isRedeemed -> "Redeemed"
      entry.status.lowercase() == "active" -> "Active"
      else -> "Unverified"
    }

  Surface(
    shape = cardShape,
    color = colors.surfaceContainer,
    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          GameIconBadge(entry.game, sizeDp = 18)
          Text(entry.game, style = MaterialTheme.typography.labelMedium, color = colors.primary)
        }
        Text(
          text = statusLabel,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color =
            when (statusLabel) {
              "Active" -> Color(0xFF4CAF50)
              "Expired" -> colors.error
              else -> colors.onSurfaceVariant
            },
        )
      }
      Text(
        text = entry.title,
        style = MaterialTheme.typography.titleMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
      )
      val rewards = remember(entry.reward) { entry.parsedRewards() }
      if (rewards.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          rewards.forEach { part ->
            Surface(shape = RoundedCornerShape(6.dp), color = colors.surfaceContainerHighest) {
              Text(
                text = part,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }
      }
      if (entry.expires.isNotBlank()) {
        Text(
          "Expires ${entry.expires}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      } else if (entry.checked.isNotBlank()) {
        Text(
          "Checked ${entry.checked}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!isExpired) {
          TextButton(
            onClick = {
              scope.launch {
                clipboard.setClipEntry(entry.title.toClipEntry())
                copied = true
              }
            }
          ) {
            Icon(
              if (copied) TwineIcons.Check else TwineIcons.Copy,
              null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(if (copied) "Copied" else "Copy")
          }
          if (entry.game.equals("SilverPalace", ignoreCase = true)) {
            TextButton(onClick = { scope.launch { links.openLink(SILVER_PALACE_REDEEM_URL) } }) {
              Text("Redeem ↗")
            }
          }
        }
        TextButton(onClick = onToggleRedeemed) {
          Text(if (isRedeemed) "Undo redeemed" else "Mark redeemed")
        }
      }
    }
  }
}

@Composable
private fun PlannerEmptyCard(message: String, cardShape: RoundedCornerShape) {
  Surface(
    shape = cardShape,
    color = AppTheme.colorScheme.surfaceContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodyMedium,
      color = AppTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
  }
}

@Composable
private fun ServerResetStrip(
  servers: Map<String, ServerResetConfig>,
  selectedGame: String,
  selectedRegion: String,
  nowEpochSec: Long,
  cardShape: RoundedCornerShape,
  onSelectRegion: (String) -> Unit,
) {
  val colors = AppTheme.colorScheme
  val activeConfig =
    servers[selectedGame] ?: servers["NTE"] ?: DEFAULT_SERVER_RESETS.getValue("NTE")
  val regionIds =
    remember(selectedGame) {
      if (selectedGame == "SilverPalace") {
        listOf("america" to "America", "europe" to "Europe", "asia" to "Asia")
      } else {
        listOf("america" to "America", "europe" to "Europe", "asia" to "Asia")
      }
    }

  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val resetLabel =
      if (selectedGame.isNotBlank())
        "${selectedGame} daily reset (${activeConfig.hour.toString().padStart(2, '0')}:00 server)"
      else "Daily reset · NTE 05:00 · Silver Palace 04:00 server time"
    Text(
      text = resetLabel,
      style = MaterialTheme.typography.labelSmall,
      color = colors.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      regionIds.forEach { (id, title) ->
        val utcHour = activeConfig.resetUtcHour(id)
        val daySec = 86_400L
        val secOfDay = ((nowEpochSec % daySec) + daySec) % daySec
        val targetSec = utcHour * 3_600L
        val remaining =
          if (targetSec > secOfDay) targetSec - secOfDay else daySec - secOfDay + targetSec
        val hh = remaining / 3_600L
        val mm = (remaining % 3_600L) / 60L
        val ss = remaining % 60L
        val formatted =
          "${hh.toString().padStart(2, '0')}:${mm.toString().padStart(2, '0')}:${ss.toString().padStart(2, '0')}"
        val offset = activeConfig.offsetFor(id)
        val offsetStr = if (offset >= 0) "UTC+$offset" else "UTC$offset"
        val isSelected = selectedRegion == id
        Surface(
          shape = cardShape,
          color = if (isSelected) colors.primaryContainer else colors.surfaceContainer,
          contentColor = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
          border =
            BorderStroke(
              1.dp,
              if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
            ),
          modifier = Modifier.weight(1f).clickable { onSelectRegion(id) },
        ) {
          Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Text(
              text = "$title ($offsetStr)",
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = formatted,
              style = MaterialTheme.typography.titleSmall,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}

private fun localTime(date: String): String =
  runCatching {
      Instant.parse(date)
        .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
        .toString()
        .take(16)
        .replace('T', ' ')
    }
    .getOrDefault(date)

private const val ARCHIVE_ICONS_BASE = "https://licht-kreis.github.io/archive/icons/"

private fun gameIconUrl(game: String): String? {
  val key = game.lowercase().filter { it.isLetterOrDigit() }
  return when {
    key.contains("nte") || key.contains("neverness") -> "${ARCHIVE_ICONS_BASE}NTE.jpg"
    key.contains("silverpalace") || key.contains("silver") ->
      "${ARCHIVE_ICONS_BASE}SilverPalace.jpg"
    key.contains("ananta") -> "${ARCHIVE_ICONS_BASE}Ananta.jpg"
    key.contains("miresi") -> "${ARCHIVE_ICONS_BASE}Miresi.jpg"
    key.contains("myria") -> "${ARCHIVE_ICONS_BASE}MyriaSands.png"
    key.contains("burn") -> "${ARCHIVE_ICONS_BASE}BurnNorBlaze.jpg"
    key.contains("recadence") || key.contains("rewinding") -> "${ARCHIVE_ICONS_BASE}ReCadence.jpg"
    else -> null
  }
}

@Composable
private fun GameIconBadge(game: String, sizeDp: Int = 18) {
  val key = game.lowercase().filter { it.isLetterOrDigit() }
  val isMetro = LocalVisuals.current.variant == ThemeVariant.Metro
  val shape = if (isMetro) RoundedCornerShape(0.dp) else RoundedCornerShape(4.dp)
  val iconUrl = remember(game) { gameIconUrl(game) }
  if (iconUrl != null && !LocalBlockImage.current) {
    AsyncImage(
      url = iconUrl,
      contentDescription = game,
      modifier = Modifier.size(sizeDp.dp).clip(shape),
      contentScale = ContentScale.Crop,
      size = Size(64, 64),
    )
    return
  }
  val (bg, monogram) =
    when {
      key.contains("nte") || key.contains("neverness") -> Color(0xFF00A8E8) to "NT"
      key.contains("silverpalace") || key.contains("silver") -> Color(0xFF8E7CC3) to "SP"
      key.contains("ananta") -> Color(0xFF2B6CB0) to "AN"
      key.contains("miresi") -> Color(0xFF6B46C1) to "MI"
      key.contains("myria") -> Color(0xFF2C7A7B) to "MS"
      key.contains("burn") -> Color(0xFFDD6B20) to "BB"
      key.contains("recadence") || key.contains("rewinding") -> Color(0xFF3182CE) to "RC"
      else -> AppTheme.colorScheme.primary to game.take(2).uppercase()
    }
  Box(
    modifier = Modifier.size(sizeDp.dp).clip(shape).background(bg),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = monogram,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Bold,
      color = Color.White,
      maxLines = 1,
    )
  }
}
