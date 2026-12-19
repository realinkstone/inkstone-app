package fixture.edge

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun Edge(rows: List<Row>) {
    LazyColumn {
        items(
            items = rows.filter { it.visible(")") },
            key = { it.id }, // the id is unique, don't use the index
            contentType = { '(' },
        ) { row ->
            RowView(row)
        }
        Text("items(rows) { } is only a string")
    }
}
