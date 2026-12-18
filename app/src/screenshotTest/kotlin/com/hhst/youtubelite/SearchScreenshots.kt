package com.hhst.youtubelite

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.search.data.FixtureSearchRepository
import com.hhst.youtubelite.search.domain.SearchContent
import com.hhst.youtubelite.search.domain.SearchPage
import com.hhst.youtubelite.search.domain.SearchUiState
import com.hhst.youtubelite.search.presentation.SearchResultsScreen

private const val QUERY = "open movie"

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Preview(name = "Tablet", widthDp = 1280, heightDp = 800)
@Preview(name = "Large text", widthDp = 390, heightDp = 844, fontScale = 1.5f)
@Composable
fun SearchResultsScreenshot() = ScreenshotHost {
    SearchResultsScreen(SearchUiState(query = QUERY,
        content = SearchContent.Results(SearchPage(QUERY, FixtureSearchRepository.sampleResults()))), {}, {})
}
