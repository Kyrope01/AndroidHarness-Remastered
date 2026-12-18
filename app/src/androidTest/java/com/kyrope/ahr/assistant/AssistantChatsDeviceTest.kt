package com.kyrope.ahr.assistant

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyrope.ahr.data.db.AppDatabase
import com.kyrope.ahr.data.db.SessionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantChatsDeviceTest {

    @Test fun theAssistantsOwnChatsAreKeptApartFromTheApps() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val now = System.currentTimeMillis()
            db.dao().insertSession(SessionEntity("plain", "A chat in the app", now, now))
            db.dao().insertSession(SessionEntity("assistant", "A chat in the assistant", now, now, isAssistant = true))
            val assistant = db.dao().assistantSessionsFlow().first()
            assertEquals(listOf("assistant"), assistant.map { it.id })
            // The app's own chats are untouched.
            assertEquals(2, db.dao().sessionsFlow().first().size)
            assertFalse(db.dao().session("plain")!!.isAssistant)
            assertTrue(db.dao().session("assistant")!!.isAssistant)
            // A chat can be filed into the shelf, and taken out again.
            db.dao().setSessionAssistant("plain", true)
            assertEquals(listOf("assistant", "plain"), db.dao().assistantSessionsFlow().first().map { it.id })
            db.dao().setSessionAssistant("plain", false)
            assertEquals(listOf("assistant"), db.dao().assistantSessionsFlow().first().map { it.id })
        } finally { db.close() }
    }

    @Test fun theMigrationAddsTheAssistantFlagWithoutLosingChats() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "assistant-migration-${System.nanoTime()}"
        val callback = object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(32) {
            override fun onCreate(db: SupportSQLiteDatabase) = Unit
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val configuration = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(callback)
            .build()
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(configuration)
        try {
            val db = helper.writableDatabase
            db.execSQL("""
                CREATE TABLE sessions (
                    id TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL,
                    totalInputTokens INTEGER NOT NULL, totalOutputTokens INTEGER NOT NULL,
                    totalCachedTokens INTEGER NOT NULL, totalCacheWriteTokens INTEGER NOT NULL,
                    requestCount INTEGER NOT NULL, lastInputTokens INTEGER NOT NULL, projectId TEXT,
                    compactionSummary TEXT NOT NULL, compactionBefore INTEGER NOT NULL, pendingPlan TEXT,
                    modelSelectionJson TEXT, workspaceSelectionJson TEXT, conversationJson TEXT,
                    PRIMARY KEY(id))
            """.trimIndent())
            db.execSQL("INSERT INTO sessions VALUES ('old', 'An older chat', 1, 2, 0, 0, 0, 0, 0, 0, NULL, '', 0, NULL, NULL, NULL, NULL)")
            AppDatabase.MIGRATION_32_33.migrate(db)
            db.query("SELECT title, isAssistant FROM sessions WHERE id = 'old'").use { row ->
                assertTrue(row.moveToFirst())
                assertEquals("An older chat", row.getString(0))
                // A chat from before the flag existed is an ordinary chat.
                assertEquals(0, row.getInt(1))
            }
        } finally {
            helper.close()
            context.deleteDatabase(name)
        }
    }
}
