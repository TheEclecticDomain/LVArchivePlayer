package theeclecticdomain.lvarchiveplayer.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogComponentReadiness
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadinessPhase
import theeclecticdomain.lvarchiveplayer.data.catalog.CatalogReadinessState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogReadinessBannerTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun preparingStateShowsStatusAndProgressCopy() {
        composeRule.setContent {
            MaterialTheme {
                CatalogReadinessBanner(
                    state = CatalogReadinessState(
                        phase = CatalogReadinessPhase.Preparing,
                        message = "Preparing Book Text catalog…",
                        audiobooks = CatalogComponentReadiness.Ready,
                        books = CatalogComponentReadiness.Preparing,
                    )
                )
            }
        }

        composeRule.onNodeWithText("Catalogs preparing").assertIsDisplayed()
        composeRule.onNodeWithText("Preparing Book Text catalog…").assertIsDisplayed()
        composeRule.onNodeWithText("Audiobooks: ready").assertIsDisplayed()
        composeRule.onNodeWithText("Books: preparing").assertIsDisplayed()
    }

    @Test
    fun failedStateShowsRetryAndErrorCopy() {
        composeRule.setContent {
            MaterialTheme {
                CatalogReadinessBanner(
                    state = CatalogReadinessState(
                        phase = CatalogReadinessPhase.Failed,
                        message = "LibriVox catalog could not be prepared.",
                        audiobooks = CatalogComponentReadiness.Failed,
                        books = CatalogComponentReadiness.Waiting,
                        error = "catalog.db missing",
                    ),
                    onRetry = {},
                )
            }
        }

        composeRule.onNodeWithText("Catalog preparation failed").assertIsDisplayed()
        composeRule.onNodeWithText("LibriVox catalog could not be prepared.").assertIsDisplayed()
        composeRule.onNodeWithText("catalog.db missing").assertIsDisplayed()
        composeRule.onNodeWithText("Retry catalog prep").assertIsDisplayed()
    }

    @Test
    fun readyStateRendersNoBannerCopy() {
        composeRule.setContent {
            MaterialTheme {
                CatalogReadinessBanner(
                    state = CatalogReadinessState(
                        phase = CatalogReadinessPhase.Ready,
                        message = "Offline catalogs ready.",
                        audiobooks = CatalogComponentReadiness.Ready,
                        books = CatalogComponentReadiness.Ready,
                    )
                )
            }
        }

        assertTextDoesNotExist("Catalogs ready")
        assertTextDoesNotExist("Offline catalogs ready.")
    }

    private fun assertTextDoesNotExist(text: String) {
        assertTrue(
            "Expected no node with text: $text",
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty(),
        )
    }
}
