package fixture.nested

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun Nested(rows: List<Row>) {
    LazyColumn {
        items(rows, options(key = { it.id }, contentType = { "row" })) { row -> RowView(row) }
    }
}
