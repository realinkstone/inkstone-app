package moe.boundless.ui.app.face

/**
 * Two finders fill each other's gaps: YuNet knows faces drawn like photographs and the anime cascade knows faces drawn like anime,
 * and a cover can be either. Their boxes are pooled, boxes of the same face are joined, and a joined box is as sure as the finders
 * that saw it add up to (checked on 72 real covers: 46 of 66 faces found, against 20 for the cascade alone and 39 for YuNet alone).
 */
internal object FaceMerge {
    /** A joined box this sure is a face: YuNet alone at 0.45, the cascade alone only when many windows agree, or both a little. */
    const val KEEP = 0.45f

    /** What the cascade adds: a few windows agreeing is a hint, many a good sign. */
    private const val CASCADE_SOME = 0.3f
    private const val CASCADE_MANY = 0.5f
    private const val MANY_VOTES = 5
    private const val SAME_FACE = 0.3f
    private const val NESTED_AREA = 1.5f
    private const val NESTED_SURE = 0.8f
    private const val NESTED_SHARE = 0.8f

    fun merge(
        yunet: List<Hit>,
        cascade: List<Face>,
    ): List<Hit> {
        class Source(
            val box: Hit,
            val finder: Int,
            val weight: Float,
        )

        val pool =
            yunet.map { Source(it, 0, it.confidence) } +
                cascade.map {
                    val weight = if (it.votes >= MANY_VOTES) CASCADE_MANY else CASCADE_SOME
                    Source(Hit(it.x.toFloat(), it.y.toFloat(), it.size.toFloat(), it.size.toFloat(), weight), 1, weight)
                }
        val joined = mutableListOf<Pair<Hit, MutableMap<Int, Float>>>()
        for (source in pool.sortedByDescending { it.box.w * it.box.h }) {
            val home = joined.firstOrNull { YuNet.overlap(it.first, source.box) > SAME_FACE }
            if (home == null) {
                joined += source.box to mutableMapOf(source.finder to source.weight)
            } else if (source.weight > (home.second[source.finder] ?: 0f)) {
                home.second[source.finder] = source.weight
            }
        }
        val sure = joined.map { (box, seen) -> box.copy(confidence = seen.values.sum()) }.filter { it.confidence >= KEEP }
        return sure.filterNot { small -> sure.any { it !== small && isInside(small, it) } }
    }

    // A small box lying inside a bigger one that is about as sure is the same face found twice (an eye, a nose), not another face.
    private fun isInside(
        small: Hit,
        big: Hit,
    ): Boolean {
        if (big.w * big.h < small.w * small.h * NESTED_AREA || big.confidence < small.confidence * NESTED_SURE) return false
        val ix = maxOf(0f, minOf(small.x + small.w, big.x + big.w) - maxOf(small.x, big.x))
        val iy = maxOf(0f, minOf(small.y + small.h, big.y + big.h) - maxOf(small.y, big.y))
        return ix * iy >= small.w * small.h * NESTED_SHARE
    }
}
