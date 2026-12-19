package moe.boundless.core.model.text

import kotlin.test.Test
import kotlin.test.assertEquals

class NaturalSortTest {
    @Test
    fun `numbers compare as numbers`() {
        assertEquals(listOf("Chapter 2", "Chapter 10", "Chapter 100"), NaturalSort.sorted(listOf("Chapter 100", "Chapter 2", "Chapter 10")))
    }

    @Test
    fun `a name without a number comes after every numbered one`() {
        assertEquals(listOf("Chapter 1", "Chapter 2", "Bonus"), NaturalSort.sorted(listOf("Bonus", "Chapter 2", "Chapter 1")))
    }

    @Test
    fun `letters compare ignoring case`() {
        assertEquals(listOf("a 1", "B 1", "c 1"), NaturalSort.sorted(listOf("c 1", "B 1", "a 1")))
    }

    @Test
    fun `decimal chapters sit between whole ones`() {
        assertEquals(listOf("c1", "c1.5", "c2"), NaturalSort.sorted(listOf("c2", "c1.5", "c1")))
    }

    @Test
    fun `pages in folders keep each folder together`() {
        val names = listOf("b/2.jpg", "a/10.jpg", "a/2.jpg", "b/1.jpg")
        assertEquals(listOf("a/2.jpg", "a/10.jpg", "b/1.jpg", "b/2.jpg"), NaturalSort.sorted(names))
    }

    @Test
    fun `equal names keep the order they came in`() {
        val names = listOf("x 1", "x 1")
        assertEquals(names, NaturalSort.sorted(names))
    }

    @Test
    fun `a word that reads as a number is still a word`() {
        assertEquals(listOf("1 Infinity", "NaN 1"), NaturalSort.sorted(listOf("NaN 1", "1 Infinity")))
    }
}
