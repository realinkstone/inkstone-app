package moe.boundless.data.backup.format

/**
 * A memory proxy for tests: counts the JSON tree nodes a pass builds and how many are alive, a node being alive from its
 * creation until the mapper has taken what it needs from its record. A pass that streams keeps [peakLive] at the size of
 * one record whatever the size of the file.
 */
internal class NodeGauge {
    var built: Long = 0
        private set
    var live: Long = 0
        private set
    var peakLive: Long = 0
        private set

    fun created(nodes: Long) {
        built += nodes
        live += nodes
        if (live > peakLive) peakLive = live
    }

    fun released(nodes: Long) {
        live -= nodes
    }
}
