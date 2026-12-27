package com.frameforge.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditOperationDaoHistoryIsolationTest {
    @Test
    fun generalRedoPruningLeavesTimelineAndPhotoSnapshotsAlone() {
        assertTrue(GENERAL_REDO_BRANCH_DELETE_SQL.contains("operationType NOT IN ('timeline_snapshot', 'photo_snapshot', 'project_snapshot')"))
        assertTrue(GENERAL_REDO_BRANCH_DELETE_SQL.contains("isApplied = 0"))
    }

    @Test
    fun timelineRedoPruningOnlyRemovesTimelineSnapshots() {
        assertTrue(TIMELINE_REDO_BRANCH_DELETE_SQL.contains("operationType = 'timeline_snapshot'"))
        assertTrue(TIMELINE_REDO_BRANCH_DELETE_SQL.contains("isApplied = 0"))
    }

    @Test
    fun photoRedoPruningOnlyRemovesPhotoSnapshots() {
        assertTrue(PHOTO_REDO_BRANCH_DELETE_SQL.contains("operationType = 'photo_snapshot'"))
        assertTrue(PHOTO_REDO_BRANCH_DELETE_SQL.contains("isApplied = 0"))
        assertFalse(PHOTO_REDO_BRANCH_DELETE_SQL.contains("timeline_snapshot"))
    }

    @Test
    fun generalRedoPruningLeavesProjectSettingsSnapshotsAlone() {
        assertTrue(GENERAL_REDO_BRANCH_DELETE_SQL.contains("project_snapshot"))
        assertTrue(GENERAL_REDO_BRANCH_DELETE_SQL.contains("NOT IN"))
        assertTrue(PROJECT_REDO_BRANCH_DELETE_SQL.contains("operationType = 'project_snapshot'"))
        assertTrue(PROJECT_REDO_BRANCH_DELETE_SQL.contains("isApplied = 0"))
        assertFalse(PROJECT_REDO_BRANCH_DELETE_SQL.contains("timeline_snapshot"))
        assertFalse(PROJECT_REDO_BRANCH_DELETE_SQL.contains("photo_snapshot"))
    }

    @Test
    fun projectHistoryRetentionOnlyPrunesOldProjectSnapshots() {
        assertEquals(100, PROJECT_HISTORY_LIMIT)
        assertTrue(PROJECT_HISTORY_PRUNE_SQL.contains("operationType = 'project_snapshot'"))
        assertTrue(PROJECT_HISTORY_PRUNE_SQL.contains("ORDER BY sequence DESC LIMIT :maxEntries"))
        assertFalse(PROJECT_HISTORY_PRUNE_SQL.contains("timeline_snapshot"))
        assertFalse(PROJECT_HISTORY_PRUNE_SQL.contains("photo_snapshot"))
    }

    @Test
    fun timelineHistoryRetentionOnlyPrunesOldTimelineSnapshots() {
        assertEquals(100, TIMELINE_HISTORY_LIMIT)
        assertTrue(TIMELINE_HISTORY_PRUNE_SQL.contains("operationType = 'timeline_snapshot'"))
        assertTrue(TIMELINE_HISTORY_PRUNE_SQL.contains("ORDER BY sequence DESC LIMIT :maxEntries"))
        assertFalse(TIMELINE_HISTORY_PRUNE_SQL.contains("photo_snapshot"))
        assertFalse(TIMELINE_HISTORY_PRUNE_SQL.contains("project_snapshot"))
    }

    @Test
    fun photoHistoryRetentionIsBoundedAndSourceScoped() {
        assertEquals(100, PHOTO_HISTORY_LIMIT)
        assertTrue(PHOTO_HISTORY_PRUNE_SQL.contains("operationType = 'photo_snapshot'"))
        assertTrue(PHOTO_HISTORY_PRUNE_SQL.contains("ORDER BY sequence DESC LIMIT :maxEntries"))
        assertFalse(PHOTO_HISTORY_PRUNE_SQL.contains("timeline_snapshot"))
        assertTrue(PHOTO_SOURCE_HISTORY_PRUNE_SQL.contains(PHOTO_SOURCE_MATCH_SQL))
        assertTrue(PHOTO_SOURCE_HISTORY_PRUNE_SQL.contains("ORDER BY sequence DESC LIMIT :maxEntries"))
        assertFalse(PHOTO_SOURCE_HISTORY_PRUNE_SQL.contains("timeline_snapshot"))
    }

    @Test
    fun clearingPhotoHistoryDoesNotDeleteOtherOperationTypes() {
        assertTrue(PHOTO_HISTORY_DELETE_SQL.contains("operationType = 'photo_snapshot'"))
        assertFalse(PHOTO_HISTORY_DELETE_SQL.contains("timeline_snapshot"))
    }
}
