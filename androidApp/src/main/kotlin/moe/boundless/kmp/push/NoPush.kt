package moe.boundless.kmp.push

import moe.boundless.feature.settings.notifications.NoPushClient
import moe.boundless.feature.settings.notifications.PushClient
import org.koin.dsl.module

/** Inkstone has no push service: nothing is registered with any server, and the setting stays off. */
internal val androidPushModule =
    module {
        single<PushClient> { NoPushClient }
    }
