package moe.boundless.kmp.perf

import java.util.Collections

/** A [SectionSink] that remembers every call, from any thread, instead of writing to the system trace. */
internal class RecordingSectionSink : SectionSink {
    /** One call: `begin` or `end`, the section name and its cookie. */
    data class Call(
        val kind: String,
        val name: String,
        val cookie: Int,
    )

    private val recorded = Collections.synchronizedList(mutableListOf<Call>())

    val calls: List<Call> get() = synchronized(recorded) { recorded.toList() }

    val begins: List<Call> get() = calls.filter { it.kind == "begin" }

    val ends: List<Call> get() = calls.filter { it.kind == "end" }

    override fun begin(
        name: String,
        cookie: Int,
    ) {
        recorded += Call("begin", name, cookie)
    }

    override fun end(
        name: String,
        cookie: Int,
    ) {
        recorded += Call("end", name, cookie)
    }
}
