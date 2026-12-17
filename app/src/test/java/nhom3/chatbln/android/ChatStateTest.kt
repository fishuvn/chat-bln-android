package nhom3.chatbln.android

import com.google.gson.Gson
import nhom3.chatbln.android.data.local.SessionPreferences
import nhom3.chatbln.android.data.model.*
import org.junit.Assert.*
import org.junit.Test
import nhom3.chatbln.android.ui.viewmodel.MainChatUiState

class ChatStateTest {
    @Test fun serverChangesRequireAValidHttpAddress() {
        assertEquals("http://127.0.0.1:18088", SessionPreferences.validServerUrl("127.0.0.1:18088/api/"))
        assertEquals("https://chat.example.org", SessionPreferences.validServerUrl("chat.example.org"))
        for (bad in listOf("server name", "https://user@example.org", "ftp://example.org", "host?q=1", "host#secret")) {
            assertNull(SessionPreferences.validServerUrl(bad))
        }
    }

    @Test fun uploadingCaptionStaysRecoverableAndSeparateFromTheNextDraft() {
        val caption = Draft("Thứ bảy nhé? 👋", 11)
        val pending = MainChatUiState(drafts = mapOf(7L to caption, 8L to Draft("other")), uploads = mapOf(7L to caption))
        assertNull(pending.editorDraft(7))
        assertEquals("other", pending.editorDraft(8)?.text)
        assertEquals(caption, pending.copy(uploads = emptyMap()).editorDraft(7))
        val edited = pending.copy(drafts = pending.drafts + (7L to Draft("next")))
        assertEquals(Draft("next"), edited.editorDraft(7))
        assertEquals(Draft("next"), edited.copy(uploads = emptyMap()).editorDraft(7))
    }

    @Test fun restoreInterruptedSendWithoutLosingTheNextDraft() {
        val item = PendingMessage(7, SendMessageRequest("reply", replyToId = 42))
        val cache = ComposerCache(mapOf(7L to Draft("new"), 8L to Draft("other", 75)), listOf(item))
        val json = Gson().toJson(cache)
        val restored = Gson().fromJson(json, ComposerCache::class.java).restored()
        assertEquals(cache.drafts, restored.drafts)
        assertEquals(item.request, restored.pending.single().request)
        assertNotNull(restored.pending.single().error)
    }

    @Test fun decodeQuoteReactionAndRetry() {
        val gson = Gson()
        val request = SendMessageRequest("reply", replyToId = 12)
        assertEquals(request.clientMessageId, request.copy().clientMessageId)
        assertNotEquals(request.clientMessageId, SendMessageRequest("reply").clientMessageId)
        val page = gson.fromJson("""{"conversationId":7,"seenThroughId":13,"messages":[{"id":13,"conversationId":7,
            "sender":{"id":1,"username":"A"},"content":"reply","replyToId":12,"reactions":{"3":"👍"}}]}""",
            MessageHistoryResponse::class.java)
        assertEquals(13L, page.seenThroughId)
        assertEquals(12L, page.messages.single().replyToId)
        assertEquals("👍", page.messages.single().reactions?.get("3"))
    }

    @Test fun mergePageWithLiveMessages() {
        val first = MessageDto(1, 7, SenderDto(1, "me"), "one")
        val second = first.copy(id = 2)
        val page = MessageHistoryResponse(7, messages = listOf(second))
        assertEquals(listOf(2L, 3L), page.withRealtime(listOf(first, second, first.copy(id = 3)), setOf(1)).map { it.id })
    }

    @Test fun subscriptionsFollowTheCurrentSession() {
        val user = Gson().fromJson("""{"id":1,"username":"me","token":"fixture"}""", AuthResponse::class.java)
        val topics = sessionTopics(user.username)
        assertEquals(4, topics.distinct().size)
        assertTrue("/topic/users/me" in topics)
        assertEquals(listOf("/topic/presence"), sessionTopics("other").filter { it in topics })
    }

    @Test fun decodeAccountEvents() {
        val gson = Gson()
        val room = gson.fromJson("""{"id":7,"type":"PRIVATE","unreadCount":2}""", ConversationItemResponse::class.java)
        assertEquals(2, room.unreadCount)
        val deletion = gson.fromJson("""{"conversationId":7,"deletedIds":[41],"mode":"FOR_ME"}""", DeleteMessagesResponse::class.java)
        assertEquals(listOf(41L), deletion.deletedIds)
        val upload = gson.fromJson("""{"url":"/uploads/a","fileName":"a","fileSize":"1 KB","contentType":"text/plain","kind":"FILE"}""", UploadResponse::class.java)
        assertEquals("/uploads/a", upload.url)
        assertEquals("FILE", upload.kind)
    }
}
