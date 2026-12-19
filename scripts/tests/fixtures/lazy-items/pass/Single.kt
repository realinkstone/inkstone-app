package fixture.pass

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun Single(rows: List<Row>) {
    LazyColumn {
        items(rows, key = { it.id }, contentType = { "row" }) { row -> RowView(row) }
    }
}
