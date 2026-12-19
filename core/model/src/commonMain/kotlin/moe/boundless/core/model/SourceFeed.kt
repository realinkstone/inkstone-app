package moe.boundless.core.model

/** One browse section a source declares (Trending, Popular, Latest). Its [id] is what the source reads as `feed`. */
public data class SourceFeed(
    val id: String,
    val name: String,
)
