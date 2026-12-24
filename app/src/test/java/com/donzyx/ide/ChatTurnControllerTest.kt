package com.donzyx.ide

import com.donzyx.ide.core.data.database.ChatDao
import com.donzyx.ide.core.data.database.ChatMessageEntity
import com.donzyx.ide.core.data.database.ChatThreadEntity
import com.donzyx.ide.engine.ai.AiReply
import com.donzyx.ide.engine.ai.ChatTurnController
import com.donzyx.ide.engine.ai.ResolvedTurnConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

private class InMemoryChatDao : ChatDao {
    private val threads = MutableStateFlow<List<ChatThreadEntity>>(emptyList())
    private val messages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

    override fun observeThreads(): Flow<List<ChatThreadEntity>> = threads
    override fun observeActiveThreads(): Flow<List<ChatThreadEntity>> =
        threads.map { list -> list.filter { !it.archived } }
    override fun observeActiveThreadsForProject(projectId: String): Flow<List<ChatThreadEntity>> =
        threads.map { list -> list.filter { !it.archived && it.projectId == projectId } }
    override fun observeArchivedThreads(): Flow<List<ChatThreadEntity>> =
        threads.map { list -> list.filter { it.archived } }
    override suspend fun getThreadById(threadId: String): ChatThreadEntity? =
        threads.value.firstOrNull { it.id == threadId }
    override suspend fun setArchived(threadId: String, archived: Boolean, updatedAtMs: Long) {
        threads.value = threads.value.map { if (it.id == threadId) it.copy(archived = archived, updatedAtMs = updatedAtMs) else it }
    }
    override fun observeMessages(threadId: String): Flow<List<ChatMessageEntity>> =
        messages.map { list -> list.filter { it.threadId == threadId } }
    override suspend fun getMessagesOnce(threadId: String): List<ChatMessageEntity> =
        messages.value.filter { it.threadId == threadId }
    override suspend fun upsertThread(thread: ChatThreadEntity) {
        threads.value = threads.value.filterNot { it.id == thread.id } + thread
    }
    override suspend fun upsertMessage(message: ChatMessageEntity) {
        messages.value = messages.value.filterNot { it.id == message.id } + message
    }
    override suspend fun deleteThread(threadId: String) {
        threads.value = threads.value.filterNot { it.id == threadId }
    }
    override suspend fun deleteMessagesForThread(threadId: String) {
        messages.value = messages.value.filterNot { it.threadId == threadId }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatTurnControllerTest {

    @Test
    fun freshChatStartsWithDraftIdentity_andBindsToRealThread() = runTest {
        val dao = InMemoryChatDao()
        val tmpDir = Files.createTempDirectory("dz_oc_test").toFile()
        val disp = StandardTestDispatcher(testScheduler)
        val scope = TestScope(disp)
        val controller = ChatTurnController(dao, tmpDir, scope, disp, disp)

        assertTrue(controller.state.value.isDraft)
        assertTrue(controller.state.value.draftTurnId.startsWith("draft-"))

        var completedThreadId: String? = null
        controller.dispatchPrompt(
            promptText = "Hello Donzyx",
            projectId = "p1",
            modelId = "gemini-3.5-flash-lite",
            imagesCount = 0,
            prepareAttachments = { emptyList() },
            syncProvidersAndPermissions = {
                ResolvedTurnConfig("http://127.0.0.1:11434/v1", "gemini-3.5-flash-lite", null, "OPENAI_COMPAT", "sys")
            },
            historyProvider = { id -> dao.getMessagesOnce(id).map { it.role to it.content } },
            desiredOpenCodeJson = """{"model":"gemini-3.5-flash-lite"}""",
            executeStream = { _, _, _, onToken ->
                onToken("Hi ")
                Result.success(AiReply("Hi there"))
            },
            onCompleted = { realId, reply, _ ->
                completedThreadId = realId
                dao.upsertMessage(ChatMessageEntity("a1", realId, "assistant", reply.content))
            }
        )

        // Optimistic user message appears immediately before pre-stream setup completes
        assertEquals(1, controller.state.value.optimisticMessages.size)
        assertEquals("Hello Donzyx", controller.state.value.optimisticMessages.first().content)

        scope.advanceUntilIdle()
        assertNotNull(completedThreadId)
        assertTrue(completedThreadId!!.startsWith("thread-"))
        assertFalse(controller.state.value.isDraft)
        assertFalse(controller.state.value.sending)
        assertTrue(controller.state.value.optimisticMessages.isEmpty())
        assertEquals(2, dao.getMessagesOnce(completedThreadId!!).size)
        tmpDir.deleteRecursively()
    }

    @Test
    fun setupFailureClearsStreamingAndProvidesRetry() = runTest {
        val dao = InMemoryChatDao()
        val tmpDir = Files.createTempDirectory("dz_oc_fail").toFile()
        val disp = StandardTestDispatcher(testScheduler)
        val scope = TestScope(disp)
        val controller = ChatTurnController(dao, tmpDir, scope, disp, disp)

        controller.dispatchPrompt(
            promptText = "Test failure",
            projectId = null,
            modelId = "m1",
            imagesCount = 0,
            prepareAttachments = { error("Attachment read failed") },
            syncProvidersAndPermissions = {
                ResolvedTurnConfig("http://127.0.0.1:11434/v1", "m1", null, "OPENAI_COMPAT", "sys")
            },
            historyProvider = { emptyList() },
            desiredOpenCodeJson = null,
            executeStream = { _, _, _, _ -> Result.success(AiReply("ok")) },
            onCompleted = { _, _, _ -> }
        )
        scope.advanceUntilIdle()

        assertFalse(controller.state.value.sending)
        assertEquals("Attachment read failed", controller.state.value.turnError)
        assertEquals("Test failure", controller.state.value.lastFailedPrompt)
        tmpDir.deleteRecursively()
    }

    @Test
    fun openCodeConfigSkipAvoidsRedundantWrite() = runTest {
        val dao = InMemoryChatDao()
        val tmpDir = Files.createTempDirectory("dz_oc_cfg").toFile()
        val disp = StandardTestDispatcher(testScheduler)
        val controller = ChatTurnController(dao, tmpDir, TestScope(disp), disp, disp)
        val json = """{"model":"gemini-3.5-flash-lite","permissionMode":"Turbo"}"""

        assertTrue(controller.syncOpenCodeConfigIfChanged(json))
        assertFalse(controller.syncOpenCodeConfigIfChanged(json))
        assertTrue(controller.syncOpenCodeConfigIfChanged("""{"model":"gemini-3.5-flash-lite","permissionMode":"Default"}"""))
        tmpDir.deleteRecursively()
    }
}
