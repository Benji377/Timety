package io.github.benji377.timety.data.model.task

import java.time.Instant

/** What a logged round, see [io.github.benji377.timety.data.local.dao.RecurringTaskDao.logRound], changed, so an Undo action can revert it. */
data class RecurringCompletionUndo(
    val occurrenceId: Long,
    val previousDueDate: Instant,
    /** The task as stored after completion, i.e. with the advanced due date. */
    val advancedTask: RecurringTaskEntity,
    /** The checklist as it was before completion unticked it, so Undo can tick it back. */
    val subtasksBefore: List<RecurringSubtaskEntity> = emptyList(),
)
