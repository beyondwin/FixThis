@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.domain.session

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS
import io.github.beyondwin.fixthis.compose.core.domain.common.SessionId

@Deprecated(UNUSED_BY_FIXTHIS)
interface SessionRepository {
    suspend fun find(id: SessionId): Session?
    suspend fun save(session: Session): Session
}
