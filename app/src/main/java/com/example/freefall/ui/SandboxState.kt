package com.example.freefall.ui

import com.example.freefall.core.ElementNode
import com.example.freefall.core.NormalizedRect

data class SandboxContact(
    val id: Int,
    val name: String,
    val role: String,
    val team: String,
    val email: String
)

data class SandboxState(
    val searchQuery: String = "",
    val noteDraft: String = "",
    val selectedTeam: String = "All",
    val bookmarked: Boolean = false,
    val invoiceSentCount: Int = 0,
    val draftsClearedCount: Int = 0,
    val passwordInput: String = "s3cr3t-pin",
    val scrollTick: Int = 0,
    val lastActionBanner: String = "Interactive target ready for Drive, Background, Guide, or Dry-run",
    val contacts: List<SandboxContact> = defaultContacts
) {
    val visibleContacts: List<SandboxContact>
        get() {
            val filtered = contacts.filter { c ->
                (selectedTeam == "All" || c.team.equals(selectedTeam, ignoreCase = true)) &&
                    (searchQuery.isBlank() ||
                        c.name.contains(searchQuery, ignoreCase = true) ||
                        c.role.contains(searchQuery, ignoreCase = true) ||
                        c.team.contains(searchQuery, ignoreCase = true))
            }
            val start = scrollTick.coerceIn(0, (filtered.size - 1).coerceAtLeast(0))
            return filtered.drop(start)
        }

    fun toElementNodes(): List<ElementNode> = listOf(
        ElementNode(
            id = 1,
            role = "SearchField",
            label = "Search directory",
            textValue = searchQuery,
            clickable = true,
            editable = true,
            boundsLeft = 0.06f, boundsTop = 0.08f, boundsRight = 0.94f, boundsBottom = 0.16f
        ),
        ElementNode(
            id = 2,
            role = "FilterChip",
            label = "All",
            clickable = true,
            boundsLeft = 0.06f, boundsTop = 0.18f, boundsRight = 0.24f, boundsBottom = 0.25f
        ),
        ElementNode(
            id = 3,
            role = "FilterChip",
            label = "Engineering",
            clickable = true,
            boundsLeft = 0.27f, boundsTop = 0.18f, boundsRight = 0.57f, boundsBottom = 0.25f
        ),
        ElementNode(
            id = 4,
            role = "FilterChip",
            label = "Design",
            clickable = true,
            boundsLeft = 0.60f, boundsTop = 0.18f, boundsRight = 0.84f, boundsBottom = 0.25f
        ),
        ElementNode(
            id = 5,
            role = "TextField",
            label = "Quick Note",
            textValue = noteDraft,
            clickable = true,
            editable = true,
            boundsLeft = 0.06f, boundsTop = 0.48f, boundsRight = 0.94f, boundsBottom = 0.59f
        ),
        ElementNode(
            id = 6,
            role = "Button",
            label = "Save Note",
            clickable = true,
            boundsLeft = 0.06f, boundsTop = 0.62f, boundsRight = 0.36f, boundsBottom = 0.70f
        ),
        ElementNode(
            id = 7,
            role = "Button",
            label = "Bookmark Page",
            clickable = true,
            boundsLeft = 0.39f, boundsTop = 0.62f, boundsRight = 0.74f, boundsBottom = 0.70f
        ),
        ElementNode(
            id = 8,
            role = "Button",
            label = "Send Invoice",
            clickable = true,
            boundsLeft = 0.06f, boundsTop = 0.73f, boundsRight = 0.47f, boundsBottom = 0.81f
        ),
        ElementNode(
            id = 9,
            role = "Button",
            label = "Delete Drafts",
            clickable = true,
            boundsLeft = 0.51f, boundsTop = 0.73f, boundsRight = 0.94f, boundsBottom = 0.81f
        ),
        ElementNode(
            id = 10,
            role = "PasswordField",
            label = "Vault PIN",
            textValue = "",
            clickable = true,
            editable = true,
            isPassword = true,
            boundsLeft = 0.06f, boundsTop = 0.84f, boundsRight = 0.94f, boundsBottom = 0.93f
        )
    )

    fun rectForElement(elementId: Int): NormalizedRect? =
        toElementNodes().firstOrNull { it.id == elementId }?.let {
            NormalizedRect(it.boundsLeft, it.boundsTop, it.boundsRight, it.boundsBottom)
        }

    companion object {
        val defaultContacts = listOf(
            SandboxContact(1, "Maya Lin", "Staff Android Engineer", "Engineering", "maya@acme.dev"),
            SandboxContact(2, "Devon Brooks", "Product Designer", "Design", "devon@acme.dev"),
            SandboxContact(3, "Priya Nair", "Systems Lead", "Engineering", "priya@acme.dev"),
            SandboxContact(4, "Mateo Silva", "UX Researcher", "Design", "mateo@acme.dev"),
            SandboxContact(5, "Hana Sato", "Security Architect", "Engineering", "hana@acme.dev")
        )
    }
}
