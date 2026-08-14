package theeclecticdomain.lvarchiveplayer.viewmodel

import theeclecticdomain.lvarchiveplayer.navigation.AppPage
import theeclecticdomain.lvarchiveplayer.ui.screens.BookPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigationViewModelTest {
    @Test
    fun openTopLevelPageClearsDetailAndPlayerState() {
        val vm = AppNavigationViewModel()
        vm.selectedAuthorState.value = "Jane Austen"
        vm.selectedCollectionState.value = "Favorites"
        vm.browseValueState.value = "Fantasy"
        vm.selectedIdState.value = "lv_123"
        vm.showPlayerState.value = true
        vm.menuExpandedState.value = true

        vm.openDownloads()

        assertEquals(AppPage.DOWNLOADS, vm.currentPageState.value)
        assertNull(vm.selectedAuthorState.value)
        assertNull(vm.selectedCollectionState.value)
        assertNull(vm.browseValueState.value)
        assertNull(vm.selectedIdState.value)
        assertFalse(vm.showPlayerState.value)
        assertTrue(vm.menuExpandedState.value)
    }

    @Test
    fun resetBookRouteClearsBookSelectionStateOnly() {
        val vm = AppNavigationViewModel()
        vm.currentPageState.value = AppPage.MY_LIBRARY
        vm.selectedBookAuthorState.value = "H. G. Wells"
        vm.selectedBookIdState.value = "pg_35"
        vm.statusState.value = "keep me"

        vm.resetBookRoute(BookPage.AUTHORS)

        assertEquals(BookPage.AUTHORS, vm.currentBookPageState.value)
        assertNull(vm.selectedBookAuthorState.value)
        assertNull(vm.selectedBookIdState.value)
        assertEquals(AppPage.MY_LIBRARY, vm.currentPageState.value)
        assertEquals("keep me", vm.statusState.value)
    }

    @Test
    fun favoriteRevisionCanBeBumped() {
        val vm = AppNavigationViewModel()
        val before = vm.resultFavoriteRevisionState.value

        vm.bumpResultFavoriteRevision()

        assertEquals(before + 1, vm.resultFavoriteRevisionState.value)
    }
}
