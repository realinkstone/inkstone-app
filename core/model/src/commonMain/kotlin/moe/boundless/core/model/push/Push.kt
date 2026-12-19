package moe.boundless.core.model.push

/** The platform a device token belongs to, as the `device_tokens` table spells it (a lowercase check constraint). */
public enum class DevicePlatform(
    public val storedName: String,
) {
    Android("android"),
    Ios("ios"),
    Macos("macos"),
}

/** Inkstone has no push server, so there is no project to name. Kept empty for the code that still reads it. */
public object PushProject {
    public const val PROJECT_ID: String = ""
    public const val SENDER_ID: String = ""
    public const val ANDROID_API_KEY: String = ""
    public const val ANDROID_APP_ID: String = ""
    public const val APPLE_API_KEY: String = ""
    public const val APPLE_APP_ID: String = ""
}

/** The channel a pushed message shows in. */
public object PushChannel {
    public const val ID: String = "push_messages"
    public const val NAME: String = "Notifications"
    public const val DESCRIPTION: String = "Messages Inkstone sends you, like a reply to your comment."
}

/** What a pushed message says and where a tap on it goes. */
public data class PushMessage(
    val title: String?,
    val body: String?,
    /** A link into the app, already checked by [PushLinks.safe]. */
    val link: String?,
)

/** Which links a pushed message may carry into the app. The server chooses the link, so only the app's own are followed. */
public object PushLinks {
    /** The `link` data field of a message when it is one of this app's links, else null. */
    public fun safe(link: String?): String? {
        val text = link?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val lower = text.lowercase()
        return when {
            lower.startsWith("boundless://") -> text
            lower.startsWith("https://boundless.moe/") || lower == "https://boundless.moe" -> text
            else -> null
        }
    }

    /** The message from the three fields a push carries: its notification title and body, and its data. */
    public fun message(
        title: String?,
        body: String?,
        data: Map<String, String>,
    ): PushMessage = PushMessage(title?.takeIf(String::isNotBlank), body?.takeIf(String::isNotBlank), safe(data["link"]))
}
