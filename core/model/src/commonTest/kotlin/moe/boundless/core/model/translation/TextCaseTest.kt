package moe.boundless.core.model.translation

import kotlin.test.Test
import kotlin.test.assertEquals

class TextCaseTest {
    @Test
    fun `shouted text goes to sentence case`() {
        assertEquals("Bien sûr.", TextCase.calmShouting("BIEN SÛR."))
        assertEquals("Wait! Stop it!", TextCase.calmShouting("WAIT! STOP IT!"))
    }

    @Test
    fun `mixed case is left alone`() {
        assertEquals("Hello There", TextCase.calmShouting("Hello There"))
        assertEquals("I told you NO", TextCase.calmShouting("I told you NO"))
    }

    @Test
    fun `a short run of capitals is not shouting`() {
        assertEquals("OK", TextCase.calmShouting("OK"))
        assertEquals("BAM", TextCase.calmShouting("BAM"))
    }

    @Test
    fun `english keeps the pronoun in capitals`() {
        assertEquals("Yes, I know. I am here.", TextCase.calmShouting("YES, I KNOW. I AM HERE.", language = "en"))
    }

    @Test
    fun `no letters stays as it is`() {
        assertEquals("...!!", TextCase.calmShouting("...!!"))
    }
}
