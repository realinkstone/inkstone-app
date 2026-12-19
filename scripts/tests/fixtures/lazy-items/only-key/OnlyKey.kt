package fixture.onlykey

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun OnlyKey(rows: List<Row>) {
    LazyColumn {
        items(rows, key = { it.id }) { row -> RowView(row) }
    }
}
