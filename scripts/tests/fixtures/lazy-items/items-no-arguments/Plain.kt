package fixture.noargs

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

@Composable
fun Plain(rows: List<Row>) {
    LazyColumn {
        items(rows) { row -> RowView(row) }
    }
}
