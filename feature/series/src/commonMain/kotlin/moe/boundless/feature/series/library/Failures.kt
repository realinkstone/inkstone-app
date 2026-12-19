package moe.boundless.feature.series.library

import moe.boundless.core.common.AppError
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.UserMessage

/** The error of a failed outcome, whatever it would have carried. */
internal fun Outcome<*>.failureOrNull(): AppError? = (this as? Outcome.Failure)?.error

/** The notice a failed write leaves for the reader: the error's own sentence, which is safe to show as written. */
internal fun AppError.toMessage(ids: IdSequence): UserMessage = UserMessage(id = ids.next(), text = message, isError = true)
