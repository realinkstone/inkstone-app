package moe.boundless.core.security

import moe.boundless.core.testing.FakeSecretStore

class InMemorySecretStoreTest : SecretStoreContract() {
    override fun newStore(): SecretStore = InMemorySecretStore()
}

/** The fake obeys the same contract as the real stores, so a test built on it describes real behaviour. */
class FakeSecretStoreTest : SecretStoreContract() {
    override fun newStore(): SecretStore = FakeSecretStore()
}
