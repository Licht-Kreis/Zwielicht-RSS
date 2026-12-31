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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import dev.sasikanth.rss.reader.platform.LocalLinkHandler
import dev.sasikanth.rss.reader.resources.icons.ArrowBack
import dev.sasikanth.rss.reader.resources.icons.CalendarClock
import dev.sasikanth.rss.reader.resources.icons.Check
import dev.sasikanth.rss.reader.resources.icons.Copy
import dev.sasikanth.rss.reader.resources.icons.Refresh
import dev.sasikanth.rss.reader.resources.icons.TwineIcons
import dev.sasikanth.rss.reader.ui.AppTheme
import dev.sasikanth.rss.reader.utils.LocalBlockImage
import dev.sasikanth.rss.reader.utils.PINNED_SOURCES_BOTTOM_BAR_HEIGHT
import dev.sasikanth.rss.reader.utils.toClipEntry
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private const val FULL_BANNERS_URL = "https://licht-kreis.github.io/archive/banners/"
private const val SILVER_PALACE_REDEEM_URL = "https://silverpalace.elementagames.com/special/gift/"

@Composable
internal fun PlannerEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
  TextButton(onClick = onClick, modifier = modifier.padding(horizontal = 12.dp)) {
    Icon(TwineIcons.CalendarClock, null, tint = AppTheme.colorScheme.primary)
    Spacer(Modifier.width(8.dp))
    Text("Event calendar, codes & banners", color = AppTheme.colorScheme.primary)
  }
}

/**
 * Full-screen Planner section reachable directly from the main navigation bar.
 * Ports the full feature set from `planner.js` (Events calendar grid, Redeem codes with
 * search/status/redeemed state, Banners with live regional daily reset countdowns).
 */
@Composable
internal fun ArchivePlannerScreen(
  modifier: Modifier = Modifier,
) {
  val load: () -> Flow<String> = remember {
    {
      flow {
        emit(fetchPlannerDataDefault())
      }
    }
  }
  val colors = AppTheme.colorScheme
  Surface(
    modifier = modifier.fillMaxSize(),
    color = colors.surface,
    contentColor = colors.onSurface,
  ) {
    ArchivePlannerContent(
      load = load,
      showDoneButton = false,
      onDismiss = {},
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .padding(horizontal = 16.dp)
          .padding(bottom = PINNED_SOURCES_BOTTOM_BAR_HEIGHT + 16.dp),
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
  var showPast by rememberSaveable { mutableStateOf(false) }
  var data by remember { mutableStateOf("") }
  var retry by remember { mutableIntStateOf(0) }
  var failed by remember { mutableStateOf(false) }
  var loading by remember { mutableStateOf(true) }
  val redeemed = remember { mutableStateMapOf<String, Boolean>() }

  LaunchedEffect(retry) {
    loading = true
    failed = false
    try {
      load().collect { data = it }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      failed = true
    } finally {
      loading = false
    }
  }

  val today = remember {
    Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
  }
  var displayedMonth by remember { mutableStateOf(LocalDate(today.year, today.month, 1)) }
  var selectedDate by remember { mutableStateOf<LocalDate?>(null) }

  val entries =
    remember(data, region) { if (data.isEmpty()) emptyList() else plannerItems(data, region) }
  val updated = remember(data) { if (data.isEmpty()) "" else plannerUpdatedDate(data) }
  val games =
    remember(entries, tab) {
      entries.filter { it.tab == tab }.map { it.game }.distinct().sorted()
    }

  Column(modifier = modifier) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Archive Planner",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text =
            if (updated.isNotBlank()) "Updated $updated · Local time"
            else "Events, redeem codes & regional resets",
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

    // Primary tabs: Events | Codes | Banners
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
            Modifier.weight(1f)
              .clip(chipShape)
              .clickable {
                tab = option
                selectedGame = ""
                showPast = false
              },
        ) {
          Text(
            text = option.name,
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
    if (failed) {
      Text(
        text =
          if (data.isBlank()) "Unable to load planner data. Tap refresh to retry."
          else "Offline · showing last loaded schedule",
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
      )
    }

    // Animated tab body
    AnimatedContent(
      targetState = tab,
      transitionSpec = { fadeIn() togetherWith fadeOut() },
      label = "plannerTabContent",
      modifier = Modifier.weight(1f),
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
            contentPadding = PaddingValues(vertical = 8.dp),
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
                onSelectDate = { d ->
                  selectedDate = if (selectedDate == d) null else d
                },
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
            } else {
              items(filtered) { item -> PlannerEventCard(item, cardShape) }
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
            contentPadding = PaddingValues(vertical = 8.dp),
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
            } else {
              items(filteredCodes, key = { it.key }) { item ->
                PlannerCodeCard(
                  entry = item,
                  cardShape = cardShape,
                  isRedeemed = redeemed[item.key] == true,
                  isExpired = item.ended(now),
                  onToggleRedeemed = {
                    if (redeemed[item.key] == true) redeemed.remove(item.key)
                    else redeemed[item.key] = true
                  },
                )
              }
            }
          }
        }

        PlannerTab.Banners -> {
          val links = LocalLinkHandler.current
          val scope = rememberCoroutineScope()
          val bannerRows =
            remember(entries, selectedGame) {
              entries.filter {
                it.tab == PlannerTab.Banners && (selectedGame.isEmpty() || it.game == selectedGame)
              }
            }
          LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
          ) {
            item(key = "reset_strip") {
              ServerResetStrip(
                selectedRegion = region,
                cardShape = cardShape,
                onSelectRegion = { region = it },
              )
            }
            item(key = "banners_open_web") {
              Surface(
                shape = cardShape,
                color = colors.primaryContainer.copy(alpha = 0.72f),
                contentColor = colors.onPrimaryContainer,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Live Banners tracker",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text =
                        if (bannerRows.isEmpty())
                          "Regional countdowns are live above. Open the full Banners page for all artwork & pity info."
                        else "${bannerRows.size} banner entries found for ${region.replaceFirstChar { it.uppercase() }}.",
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                  Button(
                    onClick = { scope.launch { links.openLink(FULL_BANNERS_URL) } },
                    shape = chipShape,
                  ) {
                    Text("Open ↗")
                  }
                }
              }
            }
            items(bannerRows) { item -> PlannerEventCard(item, cardShape) }
          }
        }
      }
    }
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
          "January", "February", "March", "April", "May", "June",
          "July", "August", "September", "October", "November", "December",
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
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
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
        TextButton(onClick = onNextMonth, modifier = Modifier.height(34.dp)) {
          Text("›", style = MaterialTheme.typography.titleMedium)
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
              Spacer(modifier = Modifier.weight(1f).height(36.dp))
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
                    .height(36.dp)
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
                    Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSelected) colors.onPrimary else Color(0xFF20D5FF)))
                  }
                  if (hasEnd) {
                    Box(Modifier.size(4.dp).clip(CircleShape).background(if (isSelected) colors.onPrimary else Color(0xFFFFB74D)))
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
          Text("Start", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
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
      Text(entry.game, style = MaterialTheme.typography.labelMedium, color = colors.primary)
      Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      val dates =
        listOf(entry.start, entry.end)
          .filter { it.isNotEmpty() }
          .distinct()
          .joinToString(" – ") { localTime(it) }
      if (dates.isNotEmpty()) {
        Text(dates, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      }
      if (entry.detail.isNotEmpty()) {
        Text(entry.detail, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (links.canCreateCalendarEvent && calendar != null) {
          TextButton(
            onClick = {
              links.createCalendarEvent(
                "${entry.game} · ${entry.title}",
                listOfNotNull(entry.detail, entry.link).joinToString("
").trim(),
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
          TextButton(onClick = { scope.launch { links.openLink(url) } }) {
            Text("Source ↗")
          }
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
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(entry.game, style = MaterialTheme.typography.labelMedium, color = colors.primary, modifier = Modifier.weight(1f))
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
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = colors.surfaceContainerHighest,
            ) {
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
        Text("Expires ${entry.expires}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
      } else if (entry.checked.isNotBlank()) {
        Text("Checked ${entry.checked}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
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
            Icon(if (copied) TwineIcons.Check else TwineIcons.Copy, null, modifier = Modifier.size(16.dp))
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
  selectedRegion: String,
  cardShape: RoundedCornerShape,
  onSelectRegion: (String) -> Unit,
) {
  val colors = AppTheme.colorScheme
  var nowEpochSec by remember { mutableStateOf(Clock.System.now().epochSeconds) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(1000L)
      nowEpochSec = Clock.System.now().epochSeconds
    }
  }
  val servers =
    listOf(
      Triple("america", "America (UTC-5)", 9),
      Triple("europe", "Europe (UTC+1)", 3),
      Triple("asia", "Asia (UTC+8)", 20),
    )
  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    servers.forEach { (id, label, resetUtcHour) ->
      val daySec = 86_400L
      val secOfDay = ((nowEpochSec % daySec) + daySec) % daySec
      val targetSec = resetUtcHour * 3_600L
      val remaining = if (targetSec > secOfDay) targetSec - secOfDay else daySec - secOfDay + targetSec
      val hh = remaining / 3_600L
      val mm = (remaining % 3_600L) / 60L
      val ss = remaining % 60L
      val formatted =
        "${hh.toString().padStart(2, '0')}:${mm.toString().padStart(2, '0')}:${ss.toString().padStart(2, '0')}"
      val isSelected = selectedRegion == id
      Surface(
        shape = cardShape,
        color = if (isSelected) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.weight(1f).clickable { onSelectRegion(id) },
      ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
          Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(
            formatted,
            style = MaterialTheme.typography.titleSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
          )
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
