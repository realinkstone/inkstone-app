package fixture.commentkey

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun Commented(rows: List<Row>) {
    LazyColumn {
        items(
            rows,
            // key = { it.id },
            contentType = { "row" },
        ) { row -> RowView(row) }
    }
}
