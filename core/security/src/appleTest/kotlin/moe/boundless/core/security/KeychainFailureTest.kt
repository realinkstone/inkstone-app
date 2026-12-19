package moe.boundless.core.security

import moe.boundless.core.common.AppError
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertIs

class KeychainFailureTest {
    @Test
    fun `a locked keychain asks the reader to unlock`() {
        val error = assertIs<AppError.Storage>(keychainFailure(-25308).error)

        assertContains(error.message, "Unlock")
    }

    @Test
    fun `any other refusal is a storage failure that names its code`() {
        val error = assertIs<AppError.Storage>(keychainFailure(-34018).error)

        assertContains(error.message, "-34018")
        assertFalse(error.message.contains("Unlock"))
    }
}
