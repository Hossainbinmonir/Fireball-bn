package com.example.freefall.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.freefall.core.DrawAnnotation
import com.example.freefall.core.LocalStrings
import com.example.freefall.ui.SandboxState
import com.example.freefall.ui.components.InkOverlayCanvas
import com.example.freefall.ui.theme.FreefallColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PracticeSandboxCard(
    sandbox: SandboxState,
    annotations: List<DrawAnnotation>,
    onSearchChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onElementClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            .testTag("practice_sandbox_card")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = s.sandboxTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (sandbox.lastActionBanner.startsWith("Interactive target")) s.sandboxReadyBanner else sandbox.lastActionBanner,
                            style = MaterialTheme.typography.labelMedium,
                            color = FreefallColors.Sky,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (sandbox.invoiceSentCount > 0 || sandbox.draftsClearedCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Sent:${sandbox.invoiceSentCount} Cleared:${sandbox.draftsClearedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = sandbox.searchQuery,
                    onValueChange = onSearchChange,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text(s.sandboxSearchLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sandbox_search_input")
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2 to "All", 3 to "Engineering", 4 to "Design").forEach { (id, team) ->
                        FilterChip(
                            selected = sandbox.selectedTeam == team,
                            onClick = { onElementClick(id) },
                            label = { Text("#$id $team") },
                            modifier = Modifier.testTag("sandbox_chip_$team")
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val shown = sandbox.visibleContacts.take(3)
                        if (shown.isEmpty()) {
                            Text(
                                text = s.sandboxNoContacts,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            shown.forEach { contact ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${contact.name} · ${contact.role}", style = MaterialTheme.typography.bodyMedium)
                                    Text(contact.team, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = sandbox.noteDraft,
                    onValueChange = onNoteChange,
                    label = { Text(s.sandboxNoteLabel) },
                    placeholder = { Text(s.sandboxNotePlaceholder) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sandbox_note_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onElementClick(6) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sandbox_save_note_button")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sandboxSaveBtn, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onElementClick(7) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sandbox_bookmark_button")
                    ) {
                        Icon(
                            if (sandbox.bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (sandbox.bookmarked) s.sandboxBookmarkedBtn else s.sandboxBookmarkBtn, maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onElementClick(8) },
                        colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Hold),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sandbox_send_invoice_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sandboxSendBtn, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onElementClick(9) },
                        colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Cutaway),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sandbox_delete_drafts_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sandboxDeleteBtn, color = Color.White, maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = sandbox.passwordInput,
                    onValueChange = {},
                    readOnly = true,
                    visualTransformation = PasswordVisualTransformation(),
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = "Protected password field") },
                    label = { Text(s.sandboxPinLabel) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Transparent)
                        .testTag("sandbox_password_field")
                )
            }

            InkOverlayCanvas(
                annotations = annotations,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}
