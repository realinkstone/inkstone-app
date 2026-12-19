package fixture.itembrace

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item

@Composable
fun ItemBrace(header: Header) {
    LazyColumn {
        item { HeaderView(header) }
    }
}
