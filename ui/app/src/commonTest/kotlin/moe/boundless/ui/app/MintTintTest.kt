package moe.boundless.ui.app

import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.ui.mint.MintAccents
import kotlin.test.Test
import kotlin.test.assertEquals

class MintTintTest {
    @Test
    fun `the model keeps every Mint accent the screens draw`() {
        for (accent in MintAccents.all) {
            assertEquals(accent.color.toArgb() and 0xFFFFFF, AccentPalettes.mintTint(accent.id), accent.id)
        }
    }

    @Test
    fun `an unknown or missing id is the seal red`() {
        assertEquals(AccentPalettes.MINT_SEAL, AccentPalettes.mintTint(null))
        assertEquals(AccentPalettes.MINT_SEAL, AccentPalettes.mintTint("boundless"))
    }
}
