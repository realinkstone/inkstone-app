package moe.boundless.core.model.reader.curl

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageCurlTest {
    private fun close(
        expected: Double,
        actual: Double,
        by: Double = 1e-6,
    ) = assertTrue(abs(expected - actual) <= by, "expected $expected but was $actual")

    @Test
    fun theSheetFoldStartsPastTheLiftingEdgeAndEndsClearOfTheFarEdge() {
        val width = 400.0
        val height = 800.0
        val start = SheetCurl.poseAt(0.0, width, height, rtl = false, tilt = 0.0)
        val end = SheetCurl.poseAt(1.0, width, height, rtl = false, tilt = 0.0)
        assertEquals(40.0, start.radius)
        close(width + 40.0 * 1.5, start.fold)
        close(0.0 - 40.0 * 3.5, end.fold)
        close(1.0, start.shadow)
        close(0.0, end.shadow)
    }

    @Test
    fun aPageInsideALargerViewIsRolledByItsOwnSizeAndEdges() {
        val whole = SheetCurl.poseAt(0.3, 400.0, 600.0, rtl = false, tilt = 0.0)
        close(whole.fold, SheetCurl.poseAt(0.3, Rect(0.0, 0.0, 400.0, 600.0), rtl = false, tilt = 0.0).fold)
        val inset = SheetCurl.poseAt(0.0, Rect(100.0, 50.0, 500.0, 650.0), rtl = false, tilt = 0.0)
        close(40.0, inset.radius)
        // At rest the fold sits past the page's own lifting edge, 100 pixels in from the view's.
        close(500.0 + 40.0 * 1.5, inset.fold)
    }

    @Test
    fun aMangaPageLiftsFromTheLeft() {
        val pose = SheetCurl.poseAt(0.5, 400.0, 800.0, rtl = true, tilt = 0.0)
        assertEquals(-1.0, pose.dirX)
        assertEquals(0.0, pose.dirY)
    }

    @Test
    fun aTiltLiftsACornerFirst() {
        val flat = SheetCurl.poseAt(0.0, 400.0, 800.0, rtl = false, tilt = 0.0)
        val tilted = SheetCurl.poseAt(0.0, 400.0, 800.0, rtl = false, tilt = 0.2)
        assertTrue(tilted.dirY > 0.0)
        assertTrue(tilted.fold > flat.fold)
    }

    @Test
    fun theShadowHoldsUntilSeventyPercentThenEasesOut() {
        close(1.0, SheetCurl.poseAt(0.7, 400.0, 800.0, false, 0.0).shadow)
        val late = SheetCurl.poseAt(0.9, 400.0, 800.0, false, 0.0).shadow
        assertTrue(late < 1.0 && late > 0.0)
    }

    @Test
    fun spineHalvesSplitOnThePixelGridAndTheLeafGetsTheWiderHalf() {
        val odd = SpineGeometry(width = 401.0, height = 800.0, pixelRatio = 1.0, leafOnRight = true)
        assertEquals(200.0, odd.spine)
        assertEquals(201.0, odd.leaf.width)
        val rtl = SpineGeometry(width = 401.0, height = 800.0, pixelRatio = 1.0, leafOnRight = false)
        assertEquals(201.0, rtl.spine)
        assertEquals(201.0, rtl.leaf.width)
    }

    @Test
    fun aLeafThatDoesNotFillItsHalfIsThePageAndTheSpineItsInnerEdge() {
        val page = Rect(600.0, 20.0, 1000.0, 780.0)
        val ltr = SpineGeometry(1200.0, 800.0, 1.0, leafOnRight = true, page = page)
        assertEquals(600.0, ltr.spine)
        assertEquals(page, ltr.leaf)
        val rtl = SpineGeometry(1200.0, 800.0, 1.0, leafOnRight = false, page = Rect(200.0, 20.0, 600.0, 780.0))
        assertEquals(600.0, rtl.spine)
        assertEquals(400.0, rtl.leaf.width)
    }

    @Test
    fun theFoldOfAPageSizedLeafStartsAtThePageEdgeAndEndsAtTheSpine() {
        val page = Rect(600.0, 20.0, 1000.0, 780.0)
        val geometry = SpineGeometry(1200.0, 800.0, 1.0, leafOnRight = true, page = page)
        val start = SpineCurl.poseAt(0.0, geometry, 0.0)
        val end = SpineCurl.poseAt(1.0, geometry, 0.0)
        close(page.right, start.fold)
        close(page.left, end.fold)
        // The roll is sized by the page, not by the half of the screen it sits in.
        assertTrue(SpineCurl.poseAt(0.5, geometry, 0.0).radius <= 0.12 * page.width + 1e-9)
    }

    @Test
    fun theSpineLeafRollsUpAtTheMiddleAndIsFlatAtTheEnds() {
        val geometry = SpineGeometry(800.0, 600.0, 2.0, leafOnRight = true)
        assertEquals(0.0, SpineCurl.poseAt(0.0, geometry, 0.0).radius)
        assertEquals(0.0, SpineCurl.poseAt(1.0, geometry, 0.0).radius)
        val middle = SpineCurl.poseAt(0.5, geometry, 0.0)
        assertTrue(middle.radius > 15.0)
        assertTrue(middle.paintBounds.width <= geometry.width)
    }

    @Test
    fun easingIsAnchoredAndMonotone() {
        assertEquals(0.0, Easing.EaseInOutCubic.transform(0.0))
        assertEquals(1.0, Easing.EaseInOutCubic.transform(1.0))
        close(0.5, Easing.EaseInOutCubic.transform(0.5), 0.02)
        var last = 0.0
        for (i in 0..20) {
            val v = Easing.EaseIn.transform(i / 20.0)
            assertTrue(v >= last - 1e-9)
            last = v
        }
        assertTrue(Easing.EaseIn.transform(0.5) < 0.5)
    }

    @Test
    fun theSpringReachesItsTargetWithoutOvershooting() {
        val from = 0.4
        val to = 1.0
        var previous = from
        for (i in 0..100) {
            val state = CurlSpring.at(from, to, 0.0, i * 0.02)
            assertTrue(state.position <= to + 1e-9)
            assertTrue(state.position >= previous - 1e-9)
            previous = state.position
        }
        close(1.0, CurlSpring.at(from, to, 0.0, 3.0).position, 1e-4)
        assertTrue(CurlSpring.duration(from, to, 0.0) in 0.1..2.0)
    }

    @Test
    fun aFlickHelpsTheSpringAlong() {
        val slow = CurlSpring.at(0.2, 1.0, 0.0, 0.1).position
        val fast = CurlSpring.at(0.2, 1.0, 4.0, 0.1).position
        assertTrue(fast > slow)
    }

    // ---- the drag

    private val width = 400.0
    private val height = 800.0
    private val canTurn: (CurlDirection) -> Boolean = { true }

    @Test
    fun aShortDragStartsNothing() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        assertEquals(CurlMove.None, gesture.move(-3.0, width, height, canTurn))
    }

    @Test
    fun draggingLeftInLeftToRightReadingTurnsForwardAndFollowsTheFinger() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        val begin = gesture.move(-10.0, width, height, canTurn)
        assertIs<CurlMove.Begin>(begin)
        assertEquals(CurlDirection.Forward, begin.direction)
        assertEquals(0.0, begin.tilt)
        val first = gesture.beganOk()
        assertEquals(10.0 / width, (first as CurlMove.Progress).progress, 1e-9)
        val next = gesture.move(-190.0, width, height, canTurn) as CurlMove.Progress
        assertEquals(0.5, next.progress, 1e-9)
    }

    @Test
    fun aDragStartedLowTiltsTheCorner() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(700.0)
        val begin = gesture.move(-10.0, width, height, canTurn) as CurlMove.Begin
        assertEquals(((700.0 / 800.0) - 0.5) * 0.5, begin.tilt, 1e-9)
    }

    @Test
    fun draggingRightGoesBackAndStartsFromTheFullyTurnedSide() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        val begin = gesture.move(20.0, width, height, canTurn) as CurlMove.Begin
        assertEquals(CurlDirection.Back, begin.direction)
        val progress = gesture.beganOk() as CurlMove.Progress
        assertEquals(1.0 - 20.0 / width, progress.progress, 1e-9)
    }

    @Test
    fun mangaReadingMovesTheOtherWay() {
        val gesture = CurlGesture(rtl = true)
        gesture.begin(400.0)
        val begin = gesture.move(30.0, width, height, canTurn) as CurlMove.Begin
        assertEquals(CurlDirection.Forward, begin.direction)
    }

    @Test
    fun releasingPastAThirdCompletesAndShortOfItCancels() {
        val far = CurlGesture(rtl = false)
        far.begin(400.0)
        far.move(-10.0, width, height, canTurn)
        far.beganOk()
        far.move(-150.0, width, height, canTurn)
        val done = far.end(velocityX = 0.0, width = width) as CurlRelease.Settle
        assertTrue(done.completed)
        assertEquals(1.0, done.target)

        val near = CurlGesture(rtl = false)
        near.begin(400.0)
        near.move(-10.0, width, height, canTurn)
        near.beganOk()
        near.move(-60.0, width, height, canTurn)
        val back = near.end(velocityX = 0.0, width = width) as CurlRelease.Settle
        assertEquals(false, back.completed)
        assertEquals(0.0, back.target)
    }

    @Test
    fun aFastFlickCompletesEvenFromTheEdge() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        gesture.move(-10.0, width, height, canTurn)
        gesture.beganOk()
        gesture.move(-20.0, width, height, canTurn)
        val release = gesture.end(velocityX = -800.0, width = width) as CurlRelease.Settle
        assertTrue(release.completed)
    }

    @Test
    fun aFlickTheOtherWayCancelsEvenPastAThird() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        gesture.move(-10.0, width, height, canTurn)
        gesture.beganOk()
        gesture.move(-200.0, width, height, canTurn)
        val release = gesture.end(velocityX = 800.0, width = width) as CurlRelease.Settle
        assertEquals(false, release.completed)
    }

    @Test
    fun goingBackCompletesWhenTheLeafIsMostlyDown() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        gesture.move(10.0, width, height, canTurn)
        gesture.beganOk()
        gesture.move(200.0, width, height, canTurn)
        val release = gesture.end(velocityX = 0.0, width = width) as CurlRelease.Settle
        assertTrue(release.completed)
        assertEquals(0.0, release.target)
    }

    @Test
    fun aFirmDragPastTheLastPageFiresTheEdgeOnce() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        val none: (CurlDirection) -> Boolean = { false }
        assertEquals(CurlMove.None, gesture.move(-60.0, width, height, none))
        assertEquals(CurlMove.Edge(forward = true), gesture.move(-20.0, width, height, none))
        assertEquals(CurlMove.None, gesture.move(-50.0, width, height, none))
    }

    @Test
    fun withEdgeOnReleaseEasingBackBeforeLiftingCancels() {
        val none: (CurlDirection) -> Boolean = { false }
        val firm = CurlGesture(rtl = false, edgeOnRelease = true)
        firm.begin(400.0)
        firm.move(-80.0, width, height, none)
        assertEquals(CurlRelease.Edge(forward = true, distance = 80.0), firm.end(0.0, width))

        val eased = CurlGesture(rtl = false, edgeOnRelease = true)
        eased.begin(400.0)
        eased.move(-80.0, width, height, none)
        eased.move(70.0, width, height, none)
        assertEquals(CurlRelease.None, eased.end(0.0, width))
    }

    @Test
    fun theEdgeDragIsReadableWhileTheFingerIsDown() {
        val none: (CurlDirection) -> Boolean = { false }
        val gesture = CurlGesture(rtl = false, edgeOnRelease = true)
        gesture.begin(400.0)
        assertNull(gesture.edgeDrag())
        gesture.move(-30.0, width, height, none)
        assertEquals(CurlEdgePull(forward = true, distance = 30.0), gesture.edgeDrag())
        gesture.move(-50.0, width, height, none)
        assertEquals(CurlEdgePull(forward = true, distance = 80.0), gesture.edgeDrag())
        gesture.move(100.0, width, height, none)
        assertEquals(CurlEdgePull(forward = false, distance = 20.0), gesture.edgeDrag())
    }

    @Test
    fun easingAllTheWayBackGivesThePullBackAndLiftingFiresNothing() {
        val none: (CurlDirection) -> Boolean = { false }
        val gesture = CurlGesture(rtl = false, edgeOnRelease = true)
        gesture.begin(400.0)
        gesture.move(-90.0, width, height, none)
        gesture.move(88.0, width, height, none)
        assertNull(gesture.edgeDrag())
        assertEquals(CurlRelease.None, gesture.end(0.0, width))
    }

    @Test
    fun aGrazeOfTheEdgeFiresNothing() {
        val none: (CurlDirection) -> Boolean = { false }
        val gesture = CurlGesture(rtl = false, edgeOnRelease = true)
        gesture.begin(400.0)
        gesture.move(-12.0, width, height, none)
        assertEquals(CurlRelease.None, gesture.end(0.0, width))
    }

    @Test
    fun aFlickPastTheEdgeSaysSoAndKeepsItsRealLength() {
        val none: (CurlDirection) -> Boolean = { false }
        val gesture = CurlGesture(rtl = false, edgeOnRelease = true)
        gesture.begin(400.0)
        gesture.move(-30.0, width, height, none)
        assertEquals(
            CurlRelease.Edge(forward = true, distance = 30.0, flick = true),
            gesture.end(velocityX = -800.0, width = width),
        )
    }

    @Test
    fun pullingBackwardInMangaReadingAtTheFirstPageReportsAPreviousChapterPull() {
        val none: (CurlDirection) -> Boolean = { false }
        val gesture = CurlGesture(rtl = true, edgeOnRelease = true)
        gesture.begin(400.0)
        gesture.move(-60.0, width, height, none)
        assertEquals(CurlEdgePull(forward = false, distance = 60.0), gesture.edgeDrag())
        assertEquals(CurlRelease.Edge(forward = false, distance = 60.0), gesture.end(0.0, width))
    }

    @Test
    fun whenTheCurlCannotStartTheSameRuleTurnsThePageFlat() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        gesture.move(-10.0, width, height, canTurn)
        gesture.beginFailed()
        gesture.move(-140.0, width, height, canTurn)
        gesture.beginFailed()
        assertEquals(CurlRelease.FlatTurn(CurlDirection.Forward), gesture.end(0.0, width))
    }

    @Test
    fun aTurnAbandonedAfterItBeganFinishesAsAFlatTurn() {
        val gesture = CurlGesture(rtl = false)
        gesture.begin(400.0)
        gesture.move(-10.0, width, height, canTurn)
        gesture.beganOk()
        gesture.move(-150.0, width, height, canTurn)
        gesture.abandon()
        assertEquals(CurlRelease.FlatTurn(CurlDirection.Forward), gesture.end(0.0, width))
    }
}
