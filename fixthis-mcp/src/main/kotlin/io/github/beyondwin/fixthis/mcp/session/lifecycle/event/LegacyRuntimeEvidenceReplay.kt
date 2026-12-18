package io.github.beyondwin.fixthis.mcp.session.lifecycle.event

import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto

/**
 * v1.4 saved evidence links only in `session.json`. v1.5 added them to the event log. Keep this
 * while sessions from v1.4 must open.
 */
internal object LegacyRuntimeEvidenceReplay {
    fun restoreSnapshotOnlyItemLinks(
        snapshot: SessionDto,
        replayed: SessionDto,
    ): SessionDto {
        val linksByItemId = snapshot.items
            .filter { it.runtimeEvidenceIds.isNotEmpty() }
            .associate { it.itemId to it.runtimeEvidenceIds }
        if (linksByItemId.isEmpty()) return replayed
        return replayed.copy(
            items = replayed.items.map { item ->
                val legacyLinks = linksByItemId[item.itemId].orEmpty()
                if (legacyLinks.isEmpty()) {
                    item
                } else {
                    item.copy(
                        runtimeEvidenceIds = (item.runtimeEvidenceIds + legacyLinks).distinct(),
                    )
                }
            },
        )
    }
}
