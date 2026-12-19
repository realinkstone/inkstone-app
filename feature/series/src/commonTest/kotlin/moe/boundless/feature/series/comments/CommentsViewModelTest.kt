package moe.boundless.feature.series.comments

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.data.account.AccountProfile
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountSession
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.DiscordLinkCode
import moe.boundless.data.account.ProfileChanges
import moe.boundless.data.account.ProfileImageKind
import moe.boundless.data.account.RegisterInput
import moe.boundless.data.account.RegisterResult
import moe.boundless.data.comments.Comment
import moe.boundless.data.comments.CommentAuthor
import moe.boundless.data.comments.CommentDraft
import moe.boundless.data.comments.CommentReaction
import moe.boundless.data.comments.CommentTarget
import moe.boundless.data.comments.CommentThread
import moe.boundless.data.comments.CommentsRepository
import moe.boundless.data.comments.GifItem
import moe.boundless.data.comments.GifPage
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.series.CountingDispatcher
import moe.boundless.feature.series.MANGA_ID
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SOURCE_ID
import moe.boundless.feature.series.TestLanes
import moe.boundless.feature.series.chaptersOf
import moe.boundless.feature.series.host
import moe.boundless.feature.series.runScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun comment(
    id: String,
    parentId: String? = null,
    chapter: Double? = null,
    status: String = "visible",
    body: String? = "text $id",
    blocked: Boolean = false,
) = Comment(
    id = id,
    parentId = parentId,
    depth = if (parentId == null) 0 else 1,
    body = body,
    isSpoiler = false,
    chapterLabel = null,
    chapterNumber = chapter,
    rating = null,
    gifUrl = null,
    status = status,
    createdAtMillis = 1_000,
    blockedAuthor = blocked,
    author = CommentAuthor("u$id", "u$id", "User $id", "https://x/$id.png", verified = false, roleLabel = null),
    score = 3,
    reactions = emptyList(),
)

private class FakeComments(
    var thread: Outcome<CommentThread> = Outcome.Success(CommentThread("t1", "Title m1", null, "manga", locked = false)),
    var list: Outcome<List<Comment>> = Outcome.Success(emptyList()),
) : CommentsRepository {
    val targets = mutableListOf<CommentTarget>()
    val asked = mutableListOf<String>()

    override suspend fun thread(target: CommentTarget): Outcome<CommentThread> {
        targets += target
        return thread
    }

    var preview: Outcome<CommentThread> = Outcome.Success(CommentThread("t9", "Linked title", null, "novel", locked = false))
    val previewed = mutableListOf<String>()

    override suspend fun preview(threadId: String): Outcome<CommentThread> {
        previewed += threadId
        return preview
    }

    var postAnswer: Outcome<Comment>? = null
    var writeAnswer: Outcome<Unit> = Outcome.Success(Unit)
    var reactAnswer: Outcome<List<CommentReaction>> = Outcome.Success(emptyList())
    val tokens = mutableListOf<String?>()
    val drafts = mutableListOf<CommentDraft>()
    val votes = mutableListOf<Pair<String, Int?>>()
    val reacts = mutableListOf<Triple<String, String, Boolean>>()
    val deleted = mutableListOf<String>()
    val reports = mutableListOf<Pair<String, String>>()
    val blocks = mutableListOf<Pair<String, Boolean>>()
    val gifAsks = mutableListOf<Triple<String, String, String?>>()
    var gifHandler: (String, String?) -> Outcome<GifPage> = { _, _ -> Outcome.Success(GifPage(emptyList(), null)) }

    override suspend fun gifs(
        accessToken: String,
        query: String,
        cursor: String?,
    ): Outcome<GifPage> {
        gifAsks += Triple(accessToken, query, cursor)
        return gifHandler(query, cursor)
    }

    override suspend fun comments(
        threadId: String,
        accessToken: String?,
    ): Outcome<List<Comment>> {
        asked += threadId
        tokens += accessToken
        return list
    }

    override suspend fun post(
        accessToken: String,
        draft: CommentDraft,
    ): Outcome<Comment> {
        drafts += draft
        return postAnswer ?: Outcome.Success(comment("new", parentId = draft.parentId))
    }

    override suspend fun delete(
        accessToken: String,
        commentId: String,
    ): Outcome<Unit> {
        deleted += commentId
        return writeAnswer
    }

    override suspend fun vote(
        accessToken: String,
        commentId: String,
        value: Int?,
    ): Outcome<Unit> {
        votes += commentId to value
        return writeAnswer
    }

    override suspend fun react(
        accessToken: String,
        commentId: String,
        emoji: String,
        add: Boolean,
    ): Outcome<List<CommentReaction>> {
        reacts += Triple(commentId, emoji, add)
        return reactAnswer
    }

    override suspend fun report(
        accessToken: String,
        commentId: String,
        reason: String,
    ): Outcome<Unit> {
        reports += commentId to reason
        return writeAnswer
    }

    override suspend fun block(
        accessToken: String,
        userId: String,
        blocked: Boolean,
    ): Outcome<Unit> {
        blocks += userId to blocked
        return writeAnswer
    }
}

private val ANN = AccountSession("tok", "r", 9_999_999, "uc3", "ann@example.com", isAnonymous = false)

/** An account that is signed in, or not, and gives its token when it is. */
private class StubAccounts(
    signedIn: Boolean,
    canAnimate: Boolean = false,
) : AccountRepository {
    private val profile =
        AccountProfile(
            id = "uc3",
            email = "ann@example.com",
            username = "ann",
            displayName = "Ann",
            bio = "",
            role = null,
            tags = emptyList(),
            verified = false,
            accent = "",
            avatarUrl = "",
            bannerUrl = null,
            patreonLabel = null,
            advancedContentUnlocked = false,
            discordLinked = false,
            rank = null,
            canAnimate = canAnimate,
        )
    private val current = MutableStateFlow<AccountState>(if (signedIn) AccountState.SignedIn(ANN, profile) else AccountState.SignedOut)
    override val state: StateFlow<AccountState> = current
    override val signedIn: StateFlow<Boolean> = MutableStateFlow(signedIn)

    override suspend fun restore() = Unit

    override suspend fun signIn(
        identifier: String,
        password: String,
        captchaToken: String,
    ): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun signOut() {
        current.value = AccountState.SignedOut
    }

    override suspend fun accessToken(): String? = (current.value as? AccountState.SignedIn)?.session?.accessToken

    override suspend fun refreshProfile(): Outcome<AccountProfile> = Outcome.Failure(AppError.InvalidInput("unused"))

    override suspend fun redeemUnrestrictedCode(code: String): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun register(input: RegisterInput): Outcome<RegisterResult> = Outcome.Success(RegisterResult.SignedIn)

    override suspend fun deleteAccount(password: String): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun updateProfile(changes: ProfileChanges): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun setProfileImage(
        kind: ProfileImageKind,
        bytes: ByteArray,
        mime: String,
    ): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun removeProfileImage(kind: ProfileImageKind): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun requestDiscordLinkCode(): Outcome<DiscordLinkCode> = Outcome.Failure(AppError.InvalidInput("unused"))

    override suspend fun unlinkDiscord(): Outcome<Unit> = Outcome.Success(Unit)
}

@OptIn(ExperimentalCoroutinesApi::class)
private class CommentsFixture(
    private val dispatcher: kotlinx.coroutines.test.TestDispatcher,
    val comments: FakeComments,
    openChapterId: String?,
    medium: SourceMedium,
    accounts: AccountRepository? = null,
    request: CommentsRequest? = null,
) {
    val client =
        FakeSourceClient(sourceId = SOURCE_ID).also {
            it.detailsHandler =
                { Outcome.Success(testManga(MANGA_ID, "Solo Swordmaster")) }
        }
    val readMarks = FakeReadMarks()
    private val lane = CountingDispatcher(dispatcher.scheduler)
    private val store = ViewModelStore()
    val viewModel: CommentsViewModel =
        store.host {
            CommentsViewModel(
                request ?: CommentsRequest(SERIES, openChapterId),
                FakeSourceRuntime().also { it.clients[SOURCE_ID] = client },
                FakeInstalledSourceRepository(listOf(testInstalled(id = SOURCE_ID, medium = medium))),
                comments,
                readMarks,
                TestLanes(dispatcher, lane),
                accounts,
            )
        }

    init {
        client.chaptersHandler = { Outcome.Success(chaptersOf(30)) }
    }

    val state: CommentsUiState get() = viewModel.state.value

    val ids: List<String> get() = state.rows.filterIsInstance<CommentRow.Item>().map { it.comment.id }

    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    fun send(event: CommentsEvent) {
        viewModel.onEvent(event)
        settle()
    }

    fun leave() = store.clear()
}

private fun runCommentsTest(
    list: List<Comment> = emptyList(),
    openChapterId: String? = null,
    medium: SourceMedium = SourceMedium.Comics,
    comments: FakeComments = FakeComments(list = Outcome.Success(list)),
    accounts: AccountRepository? = null,
    request: CommentsRequest? = null,
    block: suspend CommentsFixture.() -> Unit,
) = runScreenTest { dispatcher ->
    val fixture = CommentsFixture(dispatcher, comments, openChapterId, medium, accounts, request)
    try {
        fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}

class CommentsViewModelTest {
    private val thread =
        listOf(
            comment("c3", chapter = 3.0),
            comment("c10", chapter = 10.0),
            comment("c20", chapter = 20.0),
            comment("whole"),
            comment("r1", parentId = "c10"),
        )

    @Test
    fun `the room of the title is asked with its name medium and cover then its comments`() =
        runCommentsTest(list = thread, medium = SourceMedium.Novel) {
            val target = comments.targets.single()

            assertEquals(SOURCE_ID, target.sourceId)
            assertEquals(MANGA_ID, target.mangaId)
            assertEquals("Solo Swordmaster", target.title)
            assertEquals("novel", target.medium)
            assertEquals(listOf("t1"), comments.asked)
            assertEquals(CommentsPhase.Ready, state.phase)
            assertEquals("Solo Swordmaster", state.title)
        }

    @Test
    fun `a thread a link names is read by its id alone and its comments by the id the server answers with`() =
        runCommentsTest(list = thread, request = CommentsRequest(series = null, threadId = "t0")) {
            assertEquals(listOf("t0"), comments.previewed)
            assertTrue(comments.targets.isEmpty(), "no room is asked for by title: the link names no source")
            assertEquals(listOf("t9"), comments.asked)
            assertEquals(CommentsPhase.Ready, state.phase)
            assertEquals("Linked title", state.title)
            assertEquals(listOf(CommentFilter.All), state.filters)
            assertNull(state.progress)
            val blurred =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .filter { it.comment.blurredFrom != null }
                    .map { it.comment.id }
            assertEquals(listOf("c3", "c10", "r1", "c20"), blurred)
        }

    @Test
    fun `a thread a link names that is gone says so and a retry asks again`() {
        val linked = FakeComments(list = Outcome.Success(thread))
        linked.preview = Outcome.Failure(AppError.Http(404, "Thread not found."))
        runCommentsTest(comments = linked, request = CommentsRequest(series = null, threadId = "gone")) {
            val failed = assertIs<CommentsPhase.Failed>(state.phase)
            assertEquals("Thread not found.", failed.error.message)
            assertTrue(comments.asked.isEmpty())

            comments.preview = Outcome.Success(CommentThread("gone", "Back again", null, "manga", locked = false))
            send(CommentsEvent.Retry)

            assertEquals(CommentsPhase.Ready, state.phase)
            assertEquals(listOf("gone", "gone"), comments.previewed)
            assertEquals(listOf("gone"), comments.asked)
        }
    }

    @Test
    fun `a comics source asks for a manga room`() =
        runCommentsTest(list = thread) {
            assertEquals("manga", comments.targets.single().medium)
        }

    @Test
    fun `the thread shows in server order with replies under their root`() =
        runCommentsTest(list = thread) {
            assertEquals(listOf("c3", "c10", "r1", "c20", "whole"), ids)
            val reply =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "r1" }
                    .comment
            assertTrue(reply.isReply)
            assertEquals("User r1", reply.authorName)
            assertEquals(3, reply.score)
        }

    @Test
    fun `nothing read means up to progress has no spoilers and comments past it are blurred`() =
        runCommentsTest(list = thread) {
            assertNull(state.progress)
            assertEquals(CommentFilter.All, state.filter)
            assertEquals(listOf(CommentFilter.UpToProgress, CommentFilter.All), state.filters)
            val blurred =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .filter { it.comment.blurredFrom != null }
                    .map { it.comment.id }

            assertEquals(listOf("c3", "c10", "r1", "c20"), blurred)

            send(CommentsEvent.SelectFilter(CommentFilter.UpToProgress))

            assertEquals(listOf("whole"), ids)
            assertEquals(4, state.hiddenCount)
        }

    @Test
    fun `reading a chapter marks the progress and lifts the blur up to it`() =
        runCommentsTest(list = thread) {
            readMarks.set(SERIES, ReadState(readChapterIds = setOf("c10", "c2")))
            settle()

            assertEquals("10", state.progress)
            val byId = state.rows.filterIsInstance<CommentRow.Item>().associate { it.comment.id to it.comment.blurredFrom }
            assertNull(byId["c3"])
            assertNull(byId["c10"])
            assertEquals("Ch. 20", byId["c20"])
        }

    @Test
    fun `where the reader last stopped counts as progress too`() =
        runCommentsTest(list = thread) {
            readMarks.set(SERIES, ReadState(anchor = ReadingAnchor("c20", 20.0, "Chapter 20", 19, 0.5, 0)))
            settle()

            assertEquals("20", state.progress)
        }

    @Test
    fun `a reply under a blurred root is blurred from the root's chapter`() =
        runCommentsTest(list = thread) {
            val reply =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "r1" }
                    .comment

            assertEquals("Ch. 10", reply.blurredFrom)
        }

    @Test
    fun `revealing a comment shows its text and switching protection off shows all`() =
        runCommentsTest(list = thread) {
            send(CommentsEvent.Reveal("c20"))

            assertNull(
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "c20" }
                    .comment.blurredFrom,
            )

            send(CommentsEvent.SetSpoilerProtection(false))

            assertTrue(state.rows.filterIsInstance<CommentRow.Item>().all { it.comment.blurredFrom == null })
            assertEquals(false, state.spoilerProtection)
        }

    @Test
    fun `opened from a chapter this chapter is offered and the chapter counts as read`() =
        runCommentsTest(list = thread, openChapterId = "c10") {
            assertEquals(listOf(CommentFilter.ThisChapter, CommentFilter.UpToProgress, CommentFilter.All), state.filters)
            assertEquals("10", state.openChapter)
            assertEquals("10", state.progress)

            send(CommentsEvent.SelectFilter(CommentFilter.ThisChapter))

            assertEquals(listOf("c10", "r1"), ids)
            assertEquals(CommentFilter.ThisChapter, state.filter)
        }

    @Test
    fun `this chapter without an open chapter falls back to all`() =
        runCommentsTest(list = thread) {
            send(CommentsEvent.SelectFilter(CommentFilter.ThisChapter))

            assertEquals(CommentFilter.All, state.filter)
            assertEquals(5, ids.size)
        }

    @Test
    fun `more than three replies collapse until expanded`() =
        runCommentsTest(list = listOf(comment("root")) + (1..5).map { comment("r$it", parentId = "root") }) {
            assertEquals(listOf("root", "r1", "r2"), ids)
            assertEquals(CommentRow.MoreReplies("root", 3), state.rows.last())

            send(CommentsEvent.ExpandReplies("root"))

            assertEquals(listOf("root", "r1", "r2", "r3", "r4", "r5"), ids)
        }

    @Test
    fun `a deleted removed or blocked comment has no text and says why`() =
        runCommentsTest(
            list =
                listOf(
                    comment("d", status = "deleted", body = null),
                    comment("m", status = "removed", body = null),
                    comment("b", blocked = true, body = null),
                    comment("ok"),
                ),
        ) {
            val byId = state.rows.filterIsInstance<CommentRow.Item>().associate { it.comment.id to it.comment }

            assertEquals(CommentRedaction.Deleted, byId.getValue("d").redaction)
            assertEquals(CommentRedaction.Removed, byId.getValue("m").redaction)
            assertEquals(CommentRedaction.Blocked, byId.getValue("b").redaction)
            assertNull(byId.getValue("ok").redaction)
            assertNull(byId.getValue("d").body)
        }

    @Test
    fun `a failed thread is a screen error that Retry asks again`() =
        runCommentsTest(comments = FakeComments(thread = Outcome.Failure(AppError.Network("offline")))) {
            assertIs<CommentsPhase.Failed>(state.phase)

            comments.thread = Outcome.Success(CommentThread("t1", "x", null, "manga", locked = true))
            comments.list = Outcome.Success(listOf(comment("a")))
            send(CommentsEvent.Retry)

            assertEquals(CommentsPhase.Ready, state.phase)
            assertEquals(listOf("a"), ids)
            assertTrue(state.locked)
        }

    @Test
    fun `a title with no details is a failure too`() =
        runCommentsTest {
            client.detailsHandler = { Outcome.Failure(AppError.Source("gone")) }
            send(CommentsEvent.Retry)

            assertIs<CommentsPhase.Failed>(state.phase)
        }

    @Test
    fun `a refresh that fails keeps the comments on screen`() =
        runCommentsTest(list = thread) {
            comments.list = Outcome.Failure(AppError.Network("offline"))
            send(CommentsEvent.Refresh)

            assertEquals(CommentsPhase.Ready, state.phase)
            assertEquals(5, ids.size)
            assertEquals(false, state.isRefreshing)
        }

    @Test
    fun `a source that cannot list chapters still shows the thread with no progress`() =
        runCommentsTest(list = thread) {
            client.chaptersHandler = { Outcome.Failure(AppError.Source("no chapters")) }
            send(CommentsEvent.Refresh)

            assertEquals(5, ids.size)
            assertNull(state.progress)
        }
}

class CommentsWritingTest {
    private val list = listOf(comment("c3", chapter = 3.0), comment("mine"))

    @Test
    fun `signed out the room only reads and a write says to sign in and sends nothing`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = false)) {
            assertEquals(false, state.signedIn)

            send(CommentsEvent.Post("hello"))

            assertEquals("Sign in to post a comment.", state.message?.text)
            assertTrue(comments.drafts.isEmpty())
        }

    @Test
    fun `a signed in read carries the token and marks the readers own comments`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            assertEquals(listOf<String?>("tok"), comments.tokens)
            assertEquals(true, state.signedIn)
            val own =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "mine" }
                    .comment
            assertEquals(false, own.isOwn, "the fixture authors are not the signed in reader")
        }

    @Test
    fun `a post goes out trimmed with the room and shows the stored comment under its parent`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            send(CommentsEvent.Post("  hello  ", parentId = "c3", isSpoiler = true))

            val draft = comments.drafts.single()
            assertEquals("t1", draft.threadId)
            assertEquals("hello", draft.body)
            assertEquals("c3", draft.parentId)
            assertTrue(draft.isSpoiler)
            assertEquals(null, draft.rating, "a reply takes no rating")
            assertTrue("new" in ids)
            assertEquals(false, state.isPosting)
        }

    @Test
    fun `a rating counts only on a new top level comment about the whole title`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            send(CommentsEvent.Post("great", rating = 5))
            send(CommentsEvent.Post("great", rating = 9))

            assertEquals(listOf<Int?>(5, null), comments.drafts.map { it.rating })
        }

    @Test
    fun `a refused post shows the server's words and adds nothing`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            comments.postAnswer = Outcome.Failure(AppError.Http(403, "This thread is locked."))

            send(CommentsEvent.Post("hello"))

            assertEquals("This thread is locked.", state.message?.text)
            assertEquals(false, state.isPosting)
            assertTrue("new" !in ids)
        }

    @Test
    fun `a vote shows at once the same direction again takes it back and a refusal puts it right`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            send(CommentsEvent.Vote("c3", 1))
            val up =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "c3" }
                    .comment
            assertEquals(1, up.viewerVote)
            assertEquals(4, up.score)

            send(CommentsEvent.Vote("c3", 1))
            val back =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "c3" }
                    .comment
            assertEquals(null, back.viewerVote)
            assertEquals(3, back.score)
            assertEquals(listOf<Pair<String, Int?>>("c3" to 1, "c3" to null), comments.votes)

            comments.writeAnswer = Outcome.Failure(AppError.Http(500, "boom"))
            send(CommentsEvent.Vote("c3", -1))
            val kept =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "c3" }
                    .comment
            assertEquals(null, kept.viewerVote)
            assertEquals(3, kept.score)
            assertEquals("boom", state.message?.text)
        }

    @Test
    fun `a reaction adds or takes back by what the reader already did and shows the server's counts`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            comments.reactAnswer = Outcome.Success(listOf(CommentReaction("\uD83D\uDD25", 2, true)))

            send(CommentsEvent.React("c3", "\uD83D\uDD25"))
            val reacted =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "c3" }
                    .comment
            assertEquals(listOf(CommentReactionView("\uD83D\uDD25", 2, true)), reacted.reactions)

            send(CommentsEvent.React("c3", "\uD83D\uDD25"))

            assertEquals(listOf(Triple("c3", "\uD83D\uDD25", true), Triple("c3", "\uD83D\uDD25", false)), comments.reacts)
        }

    @Test
    fun `a delete empties the comment at once and a refusal brings it back`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            send(CommentsEvent.Delete("c3"))
            val gone =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "c3" }
                    .comment
            assertEquals(CommentRedaction.Deleted, gone.redaction)

            comments.writeAnswer = Outcome.Failure(AppError.Http(403, "Not yours."))
            send(CommentsEvent.Delete("mine"))

            val kept =
                state.rows
                    .filterIsInstance<CommentRow.Item>()
                    .first { it.comment.id == "mine" }
                    .comment
            assertEquals(null, kept.redaction)
            assertEquals("Not yours.", state.message?.text)
        }

    @Test
    fun `a report is trimmed and thanked and a block reads the room again`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = true)) {
            send(CommentsEvent.Report("c3", "  spam  "))
            send(CommentsEvent.Report("c3", "   "))

            assertEquals(listOf("c3" to "spam"), comments.reports)
            assertEquals("Reported. Thanks for flagging it.", state.message?.text)

            send(CommentsEvent.SetBlocked("uc3", true))

            assertEquals(listOf("uc3" to true), comments.blocks)
            assertEquals(2, comments.asked.size, "the room is read again so the server can hide the blocked author")
        }

    @Test
    fun `a notice is shown once`() =
        runCommentsTest(list = list, accounts = StubAccounts(signedIn = false)) {
            send(CommentsEvent.Post("hello"))
            val id = state.message!!.id

            send(CommentsEvent.MessageShown(id))

            assertNull(state.message)
        }
}

class CommentsBodyKindTest {
    private fun view(
        body: String,
        state: CommentsUiState,
    ) = state.rows
        .filterIsInstance<CommentRow.Item>()
        .first { it.comment.body == body }
        .comment

    @Test
    fun `a comment of only emoji is shown large and one of words is not`() =
        runCommentsTest(list = listOf(comment("a", body = "\uD83D\uDD25"), comment("b", body = "so good \uD83D\uDD25"))) {
            assertTrue(view("\uD83D\uDD25", state).jumboEmoji)
            assertEquals(false, view("so good \uD83D\uDD25", state).jumboEmoji)
        }

    @Test
    fun `a comment that is only a link to a picture shows the picture instead of the link`() =
        runCommentsTest(
            list =
                listOf(
                    comment("a", body = "https://media.tenor.com/x/cat.gif"),
                    comment("b", body = "see https://media.tenor.com/x/cat.gif"),
                ),
        ) {
            val only = view("https://media.tenor.com/x/cat.gif", state)
            assertEquals("https://media.tenor.com/x/cat.gif", only.gifUrl)
            assertTrue(only.bodyIsImageLink)
            val mixed = view("see https://media.tenor.com/x/cat.gif", state)
            assertNull(mixed.gifUrl)
            assertEquals(false, mixed.bodyIsImageLink)
        }
}

class CommentsGifPickerTest {
    private val thread = listOf(comment("c3", chapter = 3.0), comment("whole"))

    private fun gif(id: String) = GifItem(id, "gif $id", "https://x/$id.webp", 320, 240, "https://x/$id.gif")

    private fun pageOf(
        vararg ids: String,
        next: String? = null,
    ) = Outcome.Success(GifPage(ids.map(::gif), next))

    @Test
    fun `the GIF picker is offered only to an account that may animate`() {
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            assertTrue(state.canAttachGif)
        }
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true)) {
            assertEquals(false, state.canAttachGif)
            send(CommentsEvent.OpenGifPicker)
            assertNull(state.gifPicker, "it does not open for an account that may not animate")
            assertTrue(comments.gifAsks.isEmpty())
        }
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = false)) {
            send(CommentsEvent.OpenGifPicker)
            assertNull(state.gifPicker)
        }
    }

    @Test
    fun `opening the picker asks for the popular GIFs with the token`() =
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            comments.gifHandler = { _, _ -> pageOf("a", "b", next = "g:2") }

            send(CommentsEvent.OpenGifPicker)

            assertEquals(listOf(Triple<String, String, String?>("tok", "", null)), comments.gifAsks)
            val picker = state.gifPicker!!
            assertEquals(GifPickerPhase.Ready, picker.phase)
            assertEquals(listOf("a", "b"), picker.tiles.map { it.id })
            assertTrue(picker.hasMore)
        }

    @Test
    fun `typing searches a moment after the last keystroke and only for the last query`() =
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            comments.gifHandler = { query, _ -> if (query == "cat") pageOf("c1") else pageOf("other") }
            send(CommentsEvent.OpenGifPicker)
            comments.gifAsks.clear()

            viewModel.onEvent(CommentsEvent.SearchGifs("c"))
            viewModel.onEvent(CommentsEvent.SearchGifs("ca"))
            viewModel.onEvent(CommentsEvent.SearchGifs("cat"))
            settle()

            assertEquals(listOf("cat"), comments.gifAsks.map { it.second }, "the earlier keystrokes were replaced, not searched")
            assertEquals("cat", state.gifPicker!!.query)
            assertEquals(listOf("c1"), state.gifPicker!!.tiles.map { it.id })
        }

    @Test
    fun `scrolling to the end loads the next page and keeps each GIF once`() =
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            comments.gifHandler = { _, cursor -> if (cursor == null) pageOf("a", "b", next = "g:2") else pageOf("b", "c") }
            send(CommentsEvent.OpenGifPicker)

            send(CommentsEvent.LoadMoreGifs)

            assertEquals(listOf("a", "b", "c"), state.gifPicker!!.tiles.map { it.id })
            assertEquals(false, state.gifPicker!!.hasMore)
            assertEquals("g:2", comments.gifAsks.last().third)
            send(CommentsEvent.LoadMoreGifs)
            assertEquals(2, comments.gifAsks.size, "the last page has no next, so nothing more is asked")
        }

    @Test
    fun `a failure shows the server's words and asking again recovers`() =
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            comments.gifHandler = { _, _ -> Outcome.Failure(AppError.Http(403, "Animated GIFs are not available on this account.")) }
            send(CommentsEvent.OpenGifPicker)
            assertEquals(GifPickerPhase.Failed("Animated GIFs are not available on this account."), state.gifPicker!!.phase)

            comments.gifHandler = { _, _ -> pageOf("a") }
            send(CommentsEvent.RetryGifs)

            assertEquals(GifPickerPhase.Ready, state.gifPicker!!.phase)
            assertEquals(listOf("a"), state.gifPicker!!.tiles.map { it.id })
        }

    @Test
    fun `a chosen GIF closes the picker and rides the next post alone or with words`() =
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            comments.gifHandler = { _, _ -> pageOf("a", "b") }
            send(CommentsEvent.OpenGifPicker)

            send(CommentsEvent.AttachGif("b"))

            assertNull(state.gifPicker)
            assertEquals(AttachedGif("https://x/b.gif", "https://x/b.webp", "gif b"), state.attachedGif)

            send(CommentsEvent.Post(body = "  "))

            val draft = comments.drafts.single()
            assertEquals("https://x/b.gif", draft.gifUrl)
            assertEquals("https://x/b.gif", draft.body, "a GIF alone carries its own address as the text the server needs")
            assertNull(state.attachedGif, "sent, so it is off the composer")

            send(CommentsEvent.OpenGifPicker)
            send(CommentsEvent.AttachGif("a"))
            send(CommentsEvent.Post(body = "so true"))
            assertEquals("so true", comments.drafts.last().body)
            assertEquals("https://x/a.gif", comments.drafts.last().gifUrl)
        }

    @Test
    fun `a GIF can be taken off and a failed post keeps it for another try`() =
        runCommentsTest(list = thread, accounts = StubAccounts(signedIn = true, canAnimate = true)) {
            comments.gifHandler = { _, _ -> pageOf("a") }
            send(CommentsEvent.OpenGifPicker)
            send(CommentsEvent.AttachGif("a"))
            send(CommentsEvent.RemoveGif)
            assertNull(state.attachedGif)
            send(CommentsEvent.Post(body = ""))
            assertTrue(comments.drafts.isEmpty(), "nothing to send once the GIF is off and there is no text")

            send(CommentsEvent.OpenGifPicker)
            send(CommentsEvent.AttachGif("a"))
            comments.postAnswer = Outcome.Failure(AppError.Http(400, "nope"))
            send(CommentsEvent.Post(body = ""))
            assertEquals("https://x/a.gif", state.attachedGif?.url, "still there after the failed post")
        }

    @Test
    fun `a comment whose text is only its own GIF shows the picture and not the address`() =
        runCommentsTest(
            list =
                listOf(
                    comment("g1", body = "https://x/b.gif").copy(gifUrl = "https://x/b.gif"),
                    comment("g2", body = "look").copy(gifUrl = "https://x/b.gif"),
                ),
        ) {
            val rows = state.rows.filterIsInstance<CommentRow.Item>().associate { it.comment.id to it.comment }

            assertTrue(rows.getValue("g1").bodyIsImageLink)
            assertEquals(false, rows.getValue("g2").bodyIsImageLink, "text with a GIF keeps its text")
        }
}
