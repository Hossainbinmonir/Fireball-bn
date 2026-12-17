package com.example.freefall.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.freefall.core.LocalStrings
import com.example.freefall.core.SixClocks
import com.example.freefall.core.TaskRecord
import com.example.freefall.ui.theme.FreefallColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HistoryScreen(
    records: List<TaskRecord>,
    onReplayDryRun: (TaskRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    var search by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

    val filtered = remember(records, search) {
        if (search.isBlank()) records
        else records.filter {
            it.prompt.contains(search, ignoreCase = true) ||
                it.outcome.contains(search, ignoreCase = true) ||
                it.modelName.contains(search, ignoreCase = true)
        }
    }

    val grouped = remember(filtered, s) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val yesterday = today.minusDays(1)
        filtered.groupBy { rec ->
            val d = Instant.ofEpochMilli(rec.startedAtEpochMs).atZone(zone).toLocalDate()
            when (d) {
                today -> s.today
                yesterday -> s.yesterday
                else -> s.earlier
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 640.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(s.searchHistoryHint) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_field")
            )
            Spacer(Modifier.height(12.dp))

            if (filtered.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(s.emptyHistoryTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            s.emptyHistorySub,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    grouped.forEach { (section, itemsInSection) ->
                        item(key = "header_$section") {
                            Text(
                                text = section,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(itemsInSection, key = { it.id }) { rec ->
                            HistoryTaskCard(
                                record = rec,
                                onReplay = { onReplayDryRun(rec) },
                                onCopy = {
                                    val txt = "${rec.prompt}\n[${rec.outcome}] ${rec.mode} (${rec.modelName})\n" +
                                        rec.steps.joinToString("\n") { "- ${it.command}: ${it.status} (${it.detail})" }
                                    clipboard.setText(AnnotatedString(txt))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTaskCard(
    record: TaskRecord,
    onReplay: () -> Unit,
    onCopy: () -> Unit
) {
    val s = LocalStrings.current
    var expanded by remember { mutableStateOf(false) }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val timeText = remember(record.startedAtEpochMs) {
        Instant.ofEpochMilli(record.startedAtEpochMs)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(timeFmt)
    }

    val outcomeColor = when (record.outcome) {
        "Landed" -> FreefallColors.Landed
        "Cutaway", "Error" -> FreefallColors.Cutaway
        else -> FreefallColors.Hold
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = record.prompt,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = if (expanded) 5 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse task details" else "Expand task details"
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = outcomeColor.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        record.outcome,
                        style = MaterialTheme.typography.labelSmall,
                        color = outcomeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "$timeText · ${record.mode} · ${record.modelName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            SixClocksBar(clocks = record.clocks)

            if (expanded) {
                if (record.answerText.isNotBlank()) {
                    Text(
                        text = record.answerText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                record.steps.forEach { step ->
                    Text(
                        text = "• ${step.command} → ${step.status} (${step.durationMs}ms)",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onReplay, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.replayDryRun)
                    }
                    OutlinedButton(onClick = onCopy, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.copyLog)
                    }
                }
            }
        }
    }
}

@Composable
private fun SixClocksBar(clocks: SixClocks) {
    val total = clocks.activeTotalMs.toFloat()
    val segments = listOf(
        clocks.seeMs to Color(0xFF5E9BFF),
        clocks.sendMs to Color(0xFF8B7BFF),
        clocks.thinkMs to Color(0xFFFF6233),
        clocks.actMs to Color(0xFF1FA971),
        clocks.appMs to Color(0xFF28B5B5),
        clocks.checkMs to Color(0xFF8D96A8)
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        ) {
            var x = 0f
            for ((ms, color) in segments) {
                val w = (ms / total) * size.width
                if (w > 0f) {
                    drawRect(color = color, topLeft = Offset(x, 0f), size = Size(w, size.height))
                    x += w
                }
            }
        }
        Text(
            text = "See ${clocks.seeMs}ms · Send ${clocks.sendMs}ms · Think ${clocks.thinkMs}ms · Act ${clocks.actMs}ms" +
                if (clocks.waitedMs > 0) " · Waited ${clocks.waitedMs}ms" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
