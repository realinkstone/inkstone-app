package fixture.notcalls

import androidx.compose.material3.NavigationBarItem

/**
 * Words in a doc comment are not calls: items(list) { } and item { } both appear here.
 */
@Composable
fun NotCalls(state: State) {
    val items = state.rows
    var item = items.firstOrNull()
    // items(items) { } in a line comment
    /* item { } in a block comment */
    /*
    itemsIndexed(items) { _, _ -> }
    */
    NavigationBarItem(selected = true, onClick = {}, icon = {})
    val total = state.items(3) + items.size
    val label = "items(list) and item { } in a string"
    val raw =
        """
        items(list) { }
        """.trimIndent()
    for (row in items) {
        item = row
    }
    Text(text = label + raw + total + item)
}
