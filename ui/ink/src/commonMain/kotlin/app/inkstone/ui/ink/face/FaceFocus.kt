package app.inkstone.ui.ink.face

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.IntSize
import app.inkstone.ui.ink.resources.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Who is on a cover: the middle of the strong faces together, and how tall they stand together, as fractions of the picture, so a
 * crop can keep all of them in view and not only the biggest.
 */
internal data class Subject(
    val at: Offset,
    val spread: Float,
    val faces: Int,
)

/** Where the faces of a cover are, as fractions of its width and height, so a crop can keep them in view. */
internal object FaceFocus {
    private val lock = Mutex()
    private var cascade: FaceCascade? = null
    private var net: YuNet? = null

    // What was found per source. A no-face answer read off a small tile is asked again of a bigger picture.
    private val found = FaceSpots()
    private var store: FaceSpotStore? = null
    private var saving: Job? = null
    private val saver = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun keepIn(place: FaceSpotStore) {
        if (store != null) return
        store = place
        val bytes = runCatching { place.load() }.getOrNull()
        // Read at once when nothing is framing yet, so the first screen already knows its covers.
        if (lock.tryLock()) {
            try {
                if (!found.dirty) found.decode(bytes)
            } finally {
                lock.unlock()
            }
        } else {
            saver.launch { lock.withLock { if (!found.dirty) found.decode(bytes) } }
        }
    }

    /** What is already known of [key], at once, so a cover seen before is framed from its first frame. */
    fun known(
        group: String,
        key: String,
    ): Remembered? = found.known(group, key)

    /** The subject of [picture], remembered under [key] in [group]; null when there is no face to be found. */
    suspend fun of(
        group: String,
        key: String,
        picture: ImageBitmap,
    ): Subject? =
        withContext(Dispatchers.Default) {
            lock.withLock {
                found.take(group, key)?.let { old ->
                    if (old.subject != null || picture.width <= old.width * BIGGER) return@withContext old.subject
                }
                var failed = false
                val subject =
                    try {
                        val detector = cascade ?: FaceCascade.parse(Res.readBytes(CASCADE).decodeToString()).also { cascade = it }
                        val network =
                            net ?: YuNet.parse(Res.readBytes(NET_LAYERS).decodeToString(), Res.readBytes(NET_WEIGHTS)).also { net = it }
                        locate(detector, network, colour(picture))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // A picture that cannot be read is cropped without a focus, and tried again next time.
                        failed = true
                        null
                    }
                if (!failed) {
                    found.put(group, key, Remembered(subject, picture.width))
                    saveSoon()
                }
                subject
            }
        }

    // Many covers are framed together as a page opens: one write a moment after the last of them.
    private fun saveSoon() {
        val place = store ?: return
        if (saving?.isActive == true) return
        saving =
            saver.launch {
                delay(SAVE_AFTER_MS)
                val bytes = lock.withLock { found.encode() }
                runCatching { place.save(bytes) }
            }
    }

    internal fun locate(
        detector: FaceCascade,
        network: YuNet,
        image: ColorImage,
    ): Subject? {
        val hits = FaceMerge.merge(network.detect(image), detector.detect(image.grey().equalised()))
        return subjectOf(hits, image.width, image.height)
    }

    /**
     * The strong faces among [hits] taken together: those at least half as strong as the best (sureness cubed times area, so the main
     * character wins), up to [MAX_FACES], so a second character on the cover is framed with the first. A cover is a portrait: a hit
     * in the lower part of it is lava, cloth or armour, not a face (the painted site covers had every false hit there), so it is
     * dropped first.
     */
    internal fun subjectOf(
        hits: List<Hit>,
        width: Int,
        height: Int,
    ): Subject? {
        // Sureness counts cubed, so a big weak box (a torso) never outranks a small sure face.
        fun strength(hit: Hit) = hit.confidence * hit.confidence * hit.confidence * hit.w * hit.h
        val likely =
            hits
                .filter { it.confidence >= FaceMerge.KEEP && it.centreY / height <= LOWEST_FACE && it.w / width >= SMALLEST_FACE }
                .sortedByDescending(::strength)
        val best = likely.firstOrNull() ?: return null
        val kept = likely.filter { strength(it) * 2 >= strength(best) }.take(MAX_FACES)
        // A box may reach past the picture; the group is what lies on it.
        val left = kept.minOf { it.x }.coerceIn(0f, width.toFloat())
        val right = kept.maxOf { it.x + it.w }.coerceIn(0f, width.toFloat())
        val top = kept.minOf { it.y }.coerceIn(0f, height.toFloat())
        val bottom = kept.maxOf { it.y + it.h }.coerceIn(0f, height.toFloat())
        return Subject(Offset((left + right) / 2f / width, (top + bottom) / 2f / height), (bottom - top) / height, kept.size)
    }

    // The picture is shrunk by the canvas first, so a large cover never has all its pixels read one by one.
    private fun colour(picture: ImageBitmap): ColorImage {
        val scale = minOf(1f, WORK_WIDTH.toFloat() / picture.width, WORK_HEIGHT.toFloat() / picture.height)
        val width = (picture.width * scale).roundToInt().coerceAtLeast(1)
        val height = (picture.height * scale).roundToInt().coerceAtLeast(1)
        val small =
            if (scale >= 1f) {
                picture
            } else {
                ImageBitmap(width, height).also {
                    Canvas(it).drawImageRect(
                        image = picture,
                        dstSize = IntSize(width, height),
                        paint = Paint().apply { filterQuality = FilterQuality.Medium },
                    )
                }
            }
        val map = small.toPixelMap()
        val red = IntArray(map.width * map.height)
        val green = IntArray(red.size)
        val blue = IntArray(red.size)
        for (y in 0 until map.height) {
            for (x in 0 until map.width) {
                val c = map[x, y]
                val at = y * map.width + x
                red[at] = (c.red * 255f).roundToInt().coerceIn(0, 255)
                green[at] = (c.green * 255f).roundToInt().coerceIn(0, 255)
                blue[at] = (c.blue * 255f).roundToInt().coerceIn(0, 255)
            }
        }
        return ColorImage(map.width, map.height, red, green, blue)
    }

    private const val CASCADE = "files/face/animeface.txt"
    private const val NET_LAYERS = "files/face/yunet.txt"
    private const val NET_WEIGHTS = "files/face/yunet.bin"
    private const val WORK_WIDTH = 360
    private const val WORK_HEIGHT = 540
    private const val SAVE_AFTER_MS = 1500L
    private const val BIGGER = 1.5f
    private const val MAX_FACES = 4

    // A face centred lower than this share of the picture is not on a portrait cover.
    private const val LOWEST_FACE = 0.62f

    // A face narrower than this share of the cover is a button or a smudge (the smallest real one checked is 0.10).
    private const val SMALLEST_FACE = 0.09f
}
