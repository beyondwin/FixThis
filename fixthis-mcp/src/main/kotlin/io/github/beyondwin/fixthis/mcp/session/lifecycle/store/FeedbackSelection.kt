package io.github.beyondwin.fixthis.mcp.session.lifecycle.store

import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationDto
import io.github.beyondwin.fixthis.mcp.session.dto.AnnotationStatusDto
import io.github.beyondwin.fixthis.mcp.session.dto.SessionDto
import io.github.beyondwin.fixthis.mcp.session.handoff.FeedbackDelivery

internal fun AnnotationDto.canHandOff(draftOnly: Boolean = false): Boolean = when (delivery) {
    FeedbackDelivery.DRAFT -> true
    FeedbackDelivery.SENT -> !draftOnly && status == AnnotationStatusDto.READY
}

internal fun selectionChanged(): Nothing = throw FeedbackSessionException("ITEM_NOT_EDITABLE: Feedback selection changed. Review the saved notes.")

internal fun SessionDto.requireSelection(ids: List<String>): List<AnnotationDto> {
    val keys = ids.toSet()
    if (keys.size != ids.size || ids.isEmpty()) selectionChanged()
    val selected = items.filter { it.itemId in keys }
    if (selected.size != keys.size) selectionChanged()
    val byId = selected.associateBy { it.itemId }
    return ids.map { byId[it] ?: selectionChanged() }
}

internal fun SessionDto.requireHandoffSelection(ids: List<String>, draftOnly: Boolean): List<AnnotationDto> {
    val selected = requireSelection(ids)
    if (selected.any { !it.canHandOff(draftOnly) }) selectionChanged()
    return selected
}
