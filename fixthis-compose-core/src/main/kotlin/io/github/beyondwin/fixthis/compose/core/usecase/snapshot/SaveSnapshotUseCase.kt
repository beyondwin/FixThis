@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.usecase.snapshot

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS
import io.github.beyondwin.fixthis.compose.core.domain.snapshot.Snapshot
import io.github.beyondwin.fixthis.compose.core.domain.snapshot.SnapshotRepository

@Deprecated(UNUSED_BY_FIXTHIS)
class SaveSnapshotUseCase(
    private val snapshots: SnapshotRepository,
) {
    suspend operator fun invoke(snapshot: Snapshot): Snapshot = snapshots.save(snapshot)
}
