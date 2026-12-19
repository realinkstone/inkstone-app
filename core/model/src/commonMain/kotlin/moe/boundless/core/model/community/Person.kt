package moe.boundless.core.model.community

/** A reader as other readers see them. [username] is the public id; no uuid or email ever reaches the app. [frame] is null for Plain. */
public data class Person(
    val username: String,
    val displayName: String,
    val accent: String?,
    val portrait: String?,
    val frame: Look?,
)
