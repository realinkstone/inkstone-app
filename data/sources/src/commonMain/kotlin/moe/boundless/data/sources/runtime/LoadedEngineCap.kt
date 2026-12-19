package moe.boundless.data.sources.runtime

/** Source engines kept loaded at once. Background work that visits many sources reads it to keep its open set below it. */
public const val MAX_LOADED_SOURCE_ENGINES: Int = 6
