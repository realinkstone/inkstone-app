package moe.boundless.data.backup.json

/** What the tokenizer throws. Callers turn it into an [moe.boundless.core.common.AppError] at the edge of the module. */
internal sealed class JsonReadException(
    message: String,
) : Exception(message)

/** The text is not JSON, or ends early. */
internal class JsonSyntaxException(
    message: String,
) : JsonReadException(message)

/** The text is JSON but holds more than a backup may: too deep, a string or an array too long. */
internal class JsonLimitException(
    message: String,
) : JsonReadException(message)
