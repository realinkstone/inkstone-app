package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals

class BackgroundArtworkTest {
    @Test
    fun aLevelIsClampedAndSnappedToStepsOfFive() {
        assertEquals(0, normalizeArtworkLevel(-10))
        assertEquals(60, normalizeArtworkLevel(62))
        assertEquals(65, normalizeArtworkLevel(63))
        assertEquals(100, normalizeArtworkLevel(400))
    }

    @Test
    fun theStylesAndSourcesReadTheirFlutterNamesAndFallBackToTheDefault() {
        assertEquals(BackgroundStyle.Gallery, BackgroundStyle.parse("gallery"))
        assertEquals(BackgroundStyle.Standard, BackgroundStyle.parse("unknown"))
        assertEquals(ArtworkSource.LastAdded, ArtworkSource.parse("lastAdded"))
        assertEquals(ArtworkSource.LastRead, ArtworkSource.parse("custom"))
        assertEquals(ArtworkSource.LastRead, ArtworkSource.parse(null))
    }

    @Test
    fun settingsNormalizeTheArtworkLevels() {
        val settings = AppearanceSettings(artworkOpacity = 62, artworkOverlay = 18, artworkBlur = 99).normalized()

        assertEquals(60, settings.artworkOpacity)
        assertEquals(20, settings.artworkOverlay)
        assertEquals(100, settings.artworkBlur)
    }
}
