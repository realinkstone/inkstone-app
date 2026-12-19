package moe.boundless.core.model

/** What a source publishes. A listing that declares no medium is a comics source. */
public enum class SourceMedium {
    Comics,
    Novel,
    Both,

    /** Episodes of video: anime, series, movies. */
    Video,
}

/** The kinds of source an app lists. Inkstone lists every kind: comics, novels and video. */
public object SupportedMediums {
    public var allowed: Set<SourceMedium> = SourceMedium.entries.toSet()
}
