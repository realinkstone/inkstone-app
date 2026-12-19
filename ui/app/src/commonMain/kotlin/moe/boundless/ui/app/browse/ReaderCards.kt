package moe.boundless.ui.app.browse

import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.browse.catalog.CatalogCard

// The Reader's cards carry no year: the shared Browse leaves it out. A logo and a wide still come on the card when a source sends them.

internal val TitleCard.genre: String? get() = genres.firstOrNull()

internal val TitleCard.year: String? get() = null

internal val CatalogCard.year: Int? get() = null
