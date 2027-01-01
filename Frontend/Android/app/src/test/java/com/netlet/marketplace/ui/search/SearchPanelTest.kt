package com.netlet.marketplace.ui.search

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netlet.marketplace.model.SearchDepartment
import com.netlet.marketplace.model.SearchResult
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchPanelTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun theDepartmentsOfASearchDecodeAndAnOlderServersAnswerStillDoes() {
        val found = json.decodeFromString<SearchResult>("""{"products":[],"total":9,"departments":[{"slug":"baby","count":4},{"slug":"style","count":2}]}""")
        assertEquals(listOf(SearchDepartment("baby", 4), SearchDepartment("style", 2)), found.departments)
        assertNull(json.decodeFromString<SearchResult>("""{"products":[],"total":9}""").departments)
    }

    @Test
    fun aTileHasRoomWhateverTheScreen() {
        // 320, 360 and 411 wide phones, a tablet and a sideways one, less the page's 16 each side.
        assertEquals(listOf(3, 4, 4, 6, 6), listOf(288, 328, 379, 768, 812).map { departmentsAcross(it.dp) })
    }

    @Test
    fun theWordsSearchedForAreBold() {
        fun bold(title: String, term: String) = highlighted(title, term).let { text ->
            text.spanStyles.filter { it.item.fontWeight == FontWeight.ExtraBold }.map { text.text.substring(it.start, it.end) }
        }
        assertEquals(listOf("Smart", "watch"), bold("Smart watch with GPS", "watch smart"))
        assertEquals(emptyList<String>(), bold("Brass lamp", "(ba"))
        assertEquals(listOf("(ba"), bold("Rod (bar) end", "(ba"))
    }
}
