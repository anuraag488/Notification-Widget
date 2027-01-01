package com.anu.dashboardwidget.service

import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationCallInfo
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.NotificationProgressInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPipelineTest {

    private fun item(
        key: String = "k",
        pkg: String = "com.example",
        title: String = "Title",
        text: String = "Body",
        postTime: Long = 1000L,
        isMedia: Boolean = false,
        isPinned: Boolean = false,
        isPromoted: Boolean = false,
        hasCall: Boolean = false,
        progress: NotificationProgressInfo? = null
    ) = ActiveNotificationItem(
        key = key,
        packageName = pkg,
        appName = "App",
        title = title,
        text = text,
        postTime = postTime,
        isClearable = true,
        isOngoing = false,
        isMedia = isMedia,
        isRulePinned = isPinned,
        isPromotedOngoing = isPromoted,
        callInfo = if (hasCall) NotificationCallInfo() else null,
        progress = progress
    )

    @Test
    fun isDownloadProgressItem_detectsActiveDownloadsAndExcludesCompletedOrUploads() {
        val activeDownload = item(
            title = "Downloading file.zip",
            text = "12.4 MB of 50 MB",
            progress = NotificationProgressInfo(progress = 25, max = 100)
        )
        assertTrue(NotificationContentExtractor.isDownloadProgressItem(activeDownload))

        val completedDownload = item(
            title = "Download complete",
            text = "file.zip",
            progress = NotificationProgressInfo(progress = 100, max = 100)
        )
        assertFalse(NotificationContentExtractor.isDownloadProgressItem(completedDownload))

        val uploadProgress = item(
            title = "Uploading photos",
            text = "4.2 MB/s",
            progress = NotificationProgressInfo(progress = 50, max = 100)
        )
        assertFalse(NotificationContentExtractor.isDownloadProgressItem(uploadProgress))
    }

    @Test
    fun extractRuleMatchText_prefersNewestIncomingMessageOverOlderOrSelf() {
        val messages = listOf(
            NotificationMessageItem(sender = "Alice", text = "Old OTP 111111", isFromSelf = false),
            NotificationMessageItem(sender = "Alice", text = "Latest text", isFromSelf = false),
            NotificationMessageItem(sender = "You", text = "Thanks", isFromSelf = true)
        )
        assertEquals("Latest text", NotificationContentExtractor.extractRuleMatchText(messages, "fallback"))
    }

    @Test
    fun formatConversationMessages_handlesGroupAndOneToOneSenders() {
        val messages = listOf(
            NotificationMessageItem(sender = "Alice", text = "Hey"),
            NotificationMessageItem(sender = "You", text = "Hi", isFromSelf = true),
            NotificationMessageItem(sender = "Bob", text = "", attachmentLabel = "Photo")
        )
        val groupText = NotificationContentExtractor.formatConversationMessages(messages, "Team", isGroupConversation = true)
        assertEquals("Alice: Hey\nYou: Hi\nBob: [Photo]", groupText)

        val directText = NotificationContentExtractor.formatConversationMessages(
            listOf(NotificationMessageItem(sender = "Alice", text = "Hey")),
            title = "Alice",
            isGroupConversation = false
        )
        assertEquals("Hey", directText)
    }

    @Test
    fun notificationComparator_ordersCallsPinnedMediaPromotedThenRecency() {
        val regularOld = item(key = "reg-old", postTime = 100L)
        val regularNew = item(key = "reg-new", postTime = 200L)
        val promoted = item(key = "promo", postTime = 50L, isPromoted = true)
        val media = item(key = "media", postTime = 40L, isMedia = true)
        val pinned = item(key = "pinned", postTime = 30L, isPinned = true)
        val call = item(key = "call", postTime = 10L, hasCall = true)

        val ordered = listOf(regularOld, promoted, regularNew, media, call, pinned)
            .sortedWith(NotificationHub.NOTIFICATION_COMPARATOR)
            .map { it.key }
        assertEquals(listOf("call", "pinned", "media", "promo", "reg-new", "reg-old"), ordered)
    }
}
