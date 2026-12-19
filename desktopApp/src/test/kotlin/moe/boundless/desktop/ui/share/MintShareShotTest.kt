package moe.boundless.desktop.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.community.ShareSkip
import moe.boundless.core.model.community.ShareSkipReason
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.shares.ShareFriendRow
import moe.boundless.feature.social.shares.ShareSendUiState
import moe.boundless.ui.app.share.ShareSendSheet
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test

/** Share with a friend in Mint at phone size, picking and after a send, into `build/ui-shots`. */
@OptIn(ExperimentalTestApi::class)
class MintShareShotTest {
    private val draft = ShareDraft(SeriesRef("s", "m"), "Asura Scans", "Solo Leveling", null, "", false, null, 200)

    private fun person(
        user: String,
        name: String,
    ) = Person(user, name, null, null, null)

    private val picking =
        ShareSendUiState(
            phase = SocialPhase.Ready,
            draft = draft,
            friends =
                listOf(
                    ShareFriendRow(person("mika", "Mika"), true),
                    ShareFriendRow(person("ren", "Ren"), false),
                    ShareFriendRow(person("sora", "Sora"), true),
                ),
            selectedCount = 2,
            line = ShareLine.Peak,
            canSend = true,
        )

    private fun draw(
        name: String,
        state: ShareSendUiState,
    ) = runSkikoComposeUiTest(Size(402f, 874f)) {
        setContent {
            MintTheme {
                Box(Modifier.fillMaxSize().background(MintColors.Page)) {
                    ShareSendSheet(state, {}, {}, animate = false)
                }
            }
        }
        waitForIdle()
        shot(name)
    }

    @Test
    fun `share picking`() = draw("mint-share-pick", picking)

    @Test
    fun `share result`() =
        draw(
            "mint-share-result",
            picking.copy(result = ShareSendResult(listOf("mika"), listOf(ShareSkip("sora", ShareSkipReason.NotAccepting)))),
        )
}
