package moe.boundless.kmp.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens

/** The spinner at the end of a list while the next page loads. In a grid, give its item a full width span. */
@Composable
internal fun LoadingFooter(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.common_loading)
    Box(
        modifier = modifier.fillMaxWidth().padding(Dimens.spaceL).tag(CommonTags.LOADING_FOOTER),
        contentAlignment = Alignment.Center,
    ) {
        AppSpinner(
            modifier = Modifier.size(24.dp).semantics { contentDescription = label },
            strokeWidth = 2.dp,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoadingFooterPreview() {
    BoundlessTheme { LoadingFooter() }
}
