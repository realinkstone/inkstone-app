package moe.boundless.data.servers

import moe.boundless.data.local.localDataModule
import moe.boundless.data.sources.runtime.BuiltInSourcePart
import org.koin.core.annotation.KoinInternalApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Local Files and the reader's servers each bind a [BuiltInSourcePart]. Two bindings under the same key replace each other
 * and the first part is lost (3.6.0 lost Local Files this way), so each must keep its own key when the modules are joined.
 */
@OptIn(KoinInternalApi::class)
class BuiltInPartsBindingTest {
    @Test
    fun `local files and servers parts both stay bound`() {
        val keys =
            (localDataModule.mappings + serversDataModule.mappings)
                .filterValues { it.beanDefinition.primaryType == BuiltInSourcePart::class }
                .keys
        assertEquals(2, keys.size, "built in parts replaced each other: $keys")
        assertTrue(localDataModule.mappings.any { it.value.beanDefinition.primaryType == BuiltInSourcePart::class })
        assertTrue(serversDataModule.mappings.any { it.value.beanDefinition.primaryType == BuiltInSourcePart::class })
    }
}
