package io.github.beyondwin.fixthis.compose.core.domain.common

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS

@Deprecated(UNUSED_BY_FIXTHIS)
@JvmInline
value class AnnotationId(val value: String) {
    init {
        require(value.isNotBlank()) { "AnnotationId must not be blank" }
    }
}

@Deprecated(UNUSED_BY_FIXTHIS)
@JvmInline
value class SessionId(val value: String) {
    init {
        require(value.isNotBlank()) { "SessionId must not be blank" }
    }
}

@Deprecated(UNUSED_BY_FIXTHIS)
@JvmInline
value class SnapshotId(val value: String) {
    init {
        require(value.isNotBlank()) { "SnapshotId must not be blank" }
    }
}
