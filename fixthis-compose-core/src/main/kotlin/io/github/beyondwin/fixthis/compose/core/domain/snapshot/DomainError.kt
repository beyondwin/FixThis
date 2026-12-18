package io.github.beyondwin.fixthis.compose.core.domain.snapshot

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS

@Deprecated(UNUSED_BY_FIXTHIS)
data class DomainError(
    val code: String,
    val message: String,
    val details: Map<String, String> = emptyMap(),
)
