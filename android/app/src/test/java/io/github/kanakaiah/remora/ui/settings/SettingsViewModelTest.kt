package io.github.kanakaiah.remora.ui.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var bibleDbHelper: BibleDatabaseHelper
    private lateinit var userDbHelper: UserDatabaseHelper
    private lateinit var repository: BibleRepository
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        context.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
        val prefs = context.getSharedPreferences("user_db_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        bibleDbHelper = BibleDatabaseHelper(context)
        userDbHelper = UserDatabaseHelper(context)
        repository = BibleRepository(bibleDbHelper, userDbHelper, testDispatcher)
        viewModel = SettingsViewModel(context as Application, repository, testDispatcher)
    }

    @After
    fun tearDown() {
        if (::bibleDbHelper.isInitialized) bibleDbHelper.close()
        if (::userDbHelper.isInitialized) userDbHelper.close()
        context.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        context.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
        Dispatchers.resetMain()
    }

    @Test
    fun restoreRequiresPreviewAndCancelLeavesDataUntouched() = runTest(testDispatcher) {
        advanceUntilIdle()
        userDbHelper.addUserVerse(1, 1, 1, endVerse = 3, keyword = "Beginning")
        val backup = userDbHelper.exportUserDataJson()
        userDbHelper.addUserVerse(43, 3, 16)
        val before = userDbHelper.getUserVerses()
        viewModel.prepareRestore(backup)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.backupPreview?.verses)
        assertEquals(before, userDbHelper.getUserVerses())
        viewModel.cancelRestorePreview()
        viewModel.confirmPreparedRestore { throw AssertionError("Canceled backup must not restore") }
        advanceUntilIdle()
        assertEquals(before, userDbHelper.getUserVerses())
        viewModel.prepareRestore(backup)
        advanceUntilIdle()
        var completions = 0
        viewModel.confirmPreparedRestore { success -> assertTrue(success); completions++ }
        viewModel.confirmPreparedRestore { completions++ }
        assertTrue(viewModel.uiState.value.isRestoring)
        advanceUntilIdle()
        assertEquals(1, completions)
        assertEquals(2, userDbHelper.getUserVerses().size)
        assertNull(viewModel.uiState.value.backupPreview)
    }

    @Test
    fun invalidBackupCannotBeConfirmed() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.prepareRestore("{\"formatVersion\":999,\"verses\":[]}")
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.backupPreview)
        assertNotNull(viewModel.uiState.value.backupError)
        viewModel.confirmPreparedRestore { throw AssertionError("Invalid backup must not restore") }
    }

    @Test
    fun failedSettingsWriteRollsBackAllFieldsAndReloadsSavedValues() = runTest(testDispatcher) {
        advanceUntilIdle()
        val before = repository.getAppSettings()
        userDbHelper.writableDatabase.execSQL("CREATE TRIGGER reject_settings BEFORE INSERT ON user_stats WHEN NEW.key = 'setting_fontSize' BEGIN SELECT RAISE(ABORT, 'test failure'); END")
        val revision = viewModel.uiState.value.settingsRevision
        viewModel.setTheme("sepia")
        advanceUntilIdle()
        assertEquals(before, repository.getAppSettings())
        assertEquals(before, viewModel.uiState.value.settings)
        assertEquals(revision, viewModel.uiState.value.settingsRevision)
        assertNotNull(viewModel.uiState.value.toastMessage)
    }

    @Test
    fun successiveChangesAndReaderPreferencesSurviveViewModelRecreation() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.setTheme("white")
        viewModel.setFontSize(1.28f)
        viewModel.updateSettings { it.copy(fontFamily = "atkinson", lineSpacing = "roomy", bionicIntensity = "strong") }
        viewModel.setChapterDisplayPreset("clean")
        advanceUntilIdle()
        val restored = SettingsViewModel(context as Application, repository, testDispatcher)
        advanceUntilIdle()
        val settings = restored.uiState.value.settings
        assertEquals("white", settings.theme)
        assertEquals(1.28f, settings.fontSize)
        assertEquals("atkinson", settings.fontFamily)
        assertEquals("roomy", settings.lineSpacing)
        assertEquals("strong", settings.bionicIntensity)
        assertEquals("clean", readingPreset(settings))
    }

    @Test
    fun themeChangeIsPublishedAfterPersistenceAndReloadDoesNotRepublish() = runTest(testDispatcher) {
        advanceUntilIdle()
        val revision = viewModel.uiState.value.settingsRevision
        viewModel.setTheme("sepia")
        assertEquals(revision, viewModel.uiState.value.settingsRevision)
        advanceUntilIdle()
        assertEquals("sepia", repository.getAppSettings().theme)
        assertEquals(revision + 1, viewModel.uiState.value.settingsRevision)
        viewModel.loadSettings()
        advanceUntilIdle()
        assertEquals(revision + 1, viewModel.uiState.value.settingsRevision)
    }

    @Test
    fun testLoadAndSaveSettings() = runTest(testDispatcher) {
        viewModel.loadSettings()
        advanceUntilIdle()

        assertEquals("black", viewModel.uiState.value.settings.theme)
        assertEquals(1.0f, viewModel.uiState.value.settings.fontSize)

        viewModel.setTheme("sepia")
        viewModel.setFontSize(1.15f)
        viewModel.setBibleVersion("IRV-TE")
        viewModel.setAnchorReveal("always")
        viewModel.setDailyChapterTarget(5)
        viewModel.setTtsEnabled(false)
        advanceUntilIdle()

        val state = viewModel.uiState.value.settings
        assertEquals("sepia", state.theme)
        assertEquals(1.15f, state.fontSize)
        assertEquals("IRV-TE", state.bibleVersion)
        assertEquals("always", state.anchorReveal)
        assertEquals(5, state.dailyChapterTarget)
        assertFalse(state.ttsEnabled)

        // Verify reloaded from repository
        val reloaded = repository.getAppSettings()
        assertEquals("sepia", reloaded.theme)
        assertEquals(1.15f, reloaded.fontSize)
        assertEquals("IRV-TE", reloaded.bibleVersion)
        assertEquals("always", reloaded.anchorReveal)
        assertEquals(5, reloaded.dailyChapterTarget)
        assertFalse(reloaded.ttsEnabled)
    }

    @Test
    fun testChapterDisplayPresets() = runTest(testDispatcher) {
        viewModel.loadSettings()
        advanceUntilIdle()

        // Clean preset
        viewModel.setChapterDisplayPreset("clean")
        advanceUntilIdle()
        var s = viewModel.uiState.value.settings
        assertFalse(s.showSectionHeadings)
        assertFalse(s.showVerseNumbers)
        assertFalse(s.showParagraphMarks)
        assertFalse(s.showCrossRefMarkers)

        // Reading preset
        viewModel.setChapterDisplayPreset("reading")
        advanceUntilIdle()
        s = viewModel.uiState.value.settings
        assertTrue(s.showSectionHeadings)
        assertTrue(s.showVerseNumbers)
        assertFalse(s.showParagraphMarks)
        assertFalse(s.showCrossRefMarkers)

        // Study preset
        viewModel.setChapterDisplayPreset("study")
        advanceUntilIdle()
        s = viewModel.uiState.value.settings
        assertTrue(s.showSectionHeadings)
        assertTrue(s.showVerseNumbers)
        assertTrue(s.showParagraphMarks)
        assertTrue(s.showCrossRefMarkers)
    }

    @Test
    fun testExportAndRestoreBackup() = runTest(testDispatcher) {
        // Add a test verse to user library
        repository.addUserVerse(1, 1, 1)
        advanceUntilIdle()

        assertEquals(1, repository.getUserMemoryVerses().size)

        var exportedJson: String? = null
        viewModel.generateBackup { json ->
            exportedJson = json
        }
        advanceUntilIdle()

        assertNotNull(exportedJson)
        val json = requireNotNull(exportedJson)
        assertTrue(json.contains("\"verses\""))
        assertTrue(json.contains("\"book_id\": 1"))

        // Clear all data
        var cleared = false
        viewModel.clearAllData {
            cleared = true
        }
        advanceUntilIdle()

        assertTrue(cleared)
        assertTrue(repository.getUserMemoryVerses().isEmpty())

        // Restore from exported backup
        var restored = false
        viewModel.restoreBackup(json) { success ->
            restored = success
        }
        advanceUntilIdle()

        assertTrue(restored)
        assertEquals(1, repository.getUserMemoryVerses().size)
        assertEquals(1, repository.getUserMemoryVerses()[0].bookId)
    }
}
