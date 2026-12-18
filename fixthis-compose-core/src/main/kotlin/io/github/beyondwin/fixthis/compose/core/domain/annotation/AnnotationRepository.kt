@file:Suppress("DEPRECATION")

package io.github.beyondwin.fixthis.compose.core.domain.annotation

import io.github.beyondwin.fixthis.compose.core.UNUSED_BY_FIXTHIS

@Deprecated(UNUSED_BY_FIXTHIS)
interface AnnotationRepository {
    suspend fun save(annotation: Annotation): Annotation
}
