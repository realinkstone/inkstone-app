package moe.boundless.data.sources.http

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultRateLaneAcquireTest {
    private val clock = FakeClock(Instant.parse("2026-09-27T12:00:00Z"))
    private val lane = DefaultRateLane(clock)

    private fun rfc1123(at: Instant): String {
        val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val date = at.toString() // 2026-09-27T12:00:07Z
        val weekday = days[((at.epochSeconds / 86_400 + 3) % 7).toInt()]
        val month = months[date.substring(5, 7).toInt() - 1]
        return "$weekday, ${date.substring(8, 10)} $month ${date.substring(0, 4)} ${date.substring(11, 19)} GMT"
    }

    @Test
    fun `acquire waits for its slot in virtual time`() =
        runTest {
            val timed = DefaultRateLane(SchedulerClock(testScheduler))
            timed.configure(requestsPerSecond = 2.0, requestsPerMinute = null)
            val times = mutableListOf<Long>()

            repeat(3) {
                launch {
                    timed.acquire()
                    times += testScheduler.currentTime
                }
            }
            testScheduler.advanceUntilIdle()

            assertEquals(listOf(0L, 500L, 1000L), times)
        }

    @Test
    fun `acquire hands out slots in call order`() =
        runTest {
            val timed = DefaultRateLane(SchedulerClock(testScheduler))
            timed.configure(requestsPerSecond = 10.0, requestsPerMinute = null)
            val order = mutableListOf<Int>()

            for (caller in 0 until 5) {
                launch {
                    timed.acquire()
                    order += caller
                }
            }
            testScheduler.advanceUntilIdle()

            assertEquals(listOf(0, 1, 2, 3, 4), order)
        }

    @Test
    fun `acquire waits out a pause`() =
        runTest {
            val timed = DefaultRateLane(SchedulerClock(testScheduler))
            timed.backOff("3")
            var arrived = -1L

            launch {
                timed.acquire()
                arrived = testScheduler.currentTime
            }
            testScheduler.advanceUntilIdle()

            assertEquals(3_000L, arrived)
        }

    @Test
    fun `acquire on an idle lane returns at once`() =
        runTest {
            val timed = DefaultRateLane(SchedulerClock(testScheduler))

            timed.acquire()

            assertEquals(0L, testScheduler.currentTime)
        }

    @Test
    fun `an acquire cancelled while waiting keeps its slot reserved`() =
        runTest {
            val timed = DefaultRateLane(SchedulerClock(testScheduler))
            timed.configure(requestsPerSecond = 1.0, requestsPerMinute = null)
            timed.acquire()
            val waiting = launch { timed.acquire() }
            runCurrent()

            waiting.cancel()
            runCurrent()

            assertEquals(2.seconds, timed.reserve())
        }
}
