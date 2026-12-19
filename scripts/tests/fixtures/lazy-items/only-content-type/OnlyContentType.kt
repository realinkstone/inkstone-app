package fixture.onlycontenttype

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun OnlyContentType(rows: List<Row>) {
    LazyColumn {
        items(
            rows,
            contentType = { "row" },
        ) { row -> RowView(row) }
    }
}
