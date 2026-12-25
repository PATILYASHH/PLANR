package com.exosynk.planr.data

import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.FakeFolder
import com.exosynk.planr.PlanrApp
import com.exosynk.planr.settle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Which changes are in the last backup, and which another phone's data would replace unsaved. */
@RunWith(RobolectricTestRunner::class)
@Config(application = PlanrApp::class)
class AutoBackupTest {
    private val app get() = ApplicationProvider.getApplicationContext<PlanrApp>()

    @Before fun ready() {
        app.settle()
        FakeFolder.install()
        app.settings.edit { it.copy(autoBackupFolder = FakeFolder.TREE.toString()) }
    }

    @After fun leave() = runBlocking { AutoBackup.keepMine(app) }

    /** Whether something is said to be missing from the backup when another phone's data turns up. */
    private suspend fun unsaved(): Boolean {
        val theirs = """{"format":"planr-backup","version":3,"exportedAt":${System.currentTimeMillis() + 60_000},"device":"other"}"""
        FakeFolder.put(AutoBackup.fileName(LocalDate.now()), theirs)
        AutoBackup.runIfDue(app)
        return AutoBackup.remote.value!!.localChangesPending
    }

    @Test fun aBackupHoldsWhatChangedBeforeIt() = runBlocking {
        AutoBackup.markDirty(app)
        assertEquals(null, AutoBackup.runIfDue(app, force = true))
        assertEquals(false, unsaved())
    }

    @Test fun whatChangesWhileItIsWrittenIsStillUnsaved() = runBlocking {
        AutoBackup.markDirty(app)
        FakeFolder.whileWriting = { AutoBackup.markDirty(app) }
        assertEquals(null, AutoBackup.runIfDue(app, force = true))
        assertEquals(true, unsaved())
    }

    @Test fun nothingIsSavedWhenItFails() = runBlocking {
        AutoBackup.markDirty(app)
        FakeFolder.whileWriting = { error("no room") }
        AutoBackup.runIfDue(app, force = true)
        FakeFolder.whileWriting = {}
        assertEquals(true, unsaved())
    }
}
