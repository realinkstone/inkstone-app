package moe.boundless.feature.security.safety

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import moe.boundless.core.model.security.SafetySurface

/**
 * The outward surfaces a platform adds to the Source Safety page. Discord presence exists on the Mac only and the home screen widget
 * on iOS only, so each joins the list when its platform says it is there, and a platform with neither lists the three every platform
 * has. A surface comes first, ahead of the fixed ones, as it does in the Flutter page.
 */
public class SafetySurfaceOffers(
    /** The surfaces on offer now and after every change. */
    public val extra: Flow<List<SafetySurface>> = flowOf(emptyList()),
)
