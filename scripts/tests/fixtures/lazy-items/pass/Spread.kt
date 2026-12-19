package fixture.pass

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item

@Composable
fun Spread(header: Header) {
    LazyColumn {
        item(
            key = "header-${header.id}",
            contentType = "header",
        ) {
            HeaderView(header)
        }
    }
}
