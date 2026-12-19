package fixture.pass

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed

@Composable
fun Indexed(rows: List<Row>) {
    LazyColumn {
        itemsIndexed(
            rows,
            key = { _, row -> row.id },
            contentType = { index, _ -> if (index == 0) "first (special)" else "row" },
        ) { index, row -> RowView(index, row) }
    }
}
