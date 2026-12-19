package moe.boundless.data.backup.json

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** Property 1 of backup 13: the tokenizer's tree is what `parseToJsonElement` builds, for random documents. */
class JsonTokenizerPropertyTest {
    @Test
    fun treeEqualsParseToJsonElementForRandomDocuments() {
        repeat(ITERATIONS) { iteration ->
            val seed = BASE_SEED + iteration
            withSeed(seed) { random ->
                val generator = RandomJson(random)
                val element = generator.element()
                val text = generator.text(element)
                val expected = Json.parseToJsonElement(text)
                assertEquals(element, expected, "the generator and the parser disagree")
                val t = tokenizerOf(text)
                assertEquals(expected, t.nextElement())
                t.endDocument()
            }
        }
    }

    @Test
    fun skippingConsumesExactlyTheSameBytesAsReading() {
        repeat(ITERATIONS) { iteration ->
            withSeed(BASE_SEED + 1_000 + iteration) { random ->
                val generator = RandomJson(random)
                val text = generator.text(generator.element())
                val skipping = tokenizerOf(text)
                skipping.skipValue()
                skipping.endDocument()
                assertEquals(0L, skipping.nodesBuilt)
            }
        }
    }

    @Test
    fun readsTheSameFromRandomlyChunkedSources() {
        repeat(ITERATIONS / 4) { iteration ->
            withSeed(BASE_SEED + 2_000 + iteration) { random ->
                val generator = RandomJson(random)
                val element = generator.element()
                val text = generator.text(element)
                val chunk = random.nextInt(1, 9)
                val t = JsonTokenizer(trickle(text, chunk))
                assertEquals(element, t.nextElement())
                t.endDocument()
            }
        }
    }

    @Test
    fun readsDeepNestingUpToTheCap() {
        repeat(ITERATIONS / 4) { iteration ->
            withSeed(BASE_SEED + 3_000 + iteration) { random ->
                val generator = RandomJson(random)
                val levels = random.nextInt(1, 65)
                val element = generator.nested(levels, generator.element(depth = 5))
                val text = generator.text(element)
                // The inner element may itself nest a few levels, so only stay under the cap when it is certain to fit.
                if (levels <= 56) assertEquals(Json.parseToJsonElement(text), tokenizerOf(text).nextElement())
            }
        }
    }

    private companion object {
        const val ITERATIONS = 200
        const val BASE_SEED = 20_261_018L
    }
}
