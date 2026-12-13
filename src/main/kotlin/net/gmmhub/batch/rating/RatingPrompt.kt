package net.gmmhub.batch.rating

import com.intellij.ide.BrowserUtil
import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileDocumentManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectLocator
import net.gmmhub.batch.lang.BatchFileType
import java.time.Instant
import java.time.LocalDate

class RatingPromptState : BaseState() {
    var firstUseAt by property(0L)
    var lastUseDay by string()
    var useDays by property(0)
    var promptCount by property(0)
    var snoozedUntil by property(0L)
    var done by property(false)
}

/** Counts days on which a Batch/CMD script was saved and, rarely, asks for a rating or a GitHub star. */
@Service(Service.Level.APP)
@State(name = "GmmBatchRatingPrompt", storages = [Storage("gmmBatch.xml")])
class RatingPrompt : SimplePersistentStateComponent<RatingPromptState>(RatingPromptState()) {
    private var isFirstSession: Boolean? = null
    private var promptedThisSession = false

    @Synchronized
    fun onSuccessfulUse(project: Project?) {
        val now = Instant.now()
        if (isFirstSession == null) isFirstSession = state.firstUseAt == 0L
        val updated = RatingPromptPolicy.recordUse(current(), now, LocalDate.now())
        store(updated)
        if (!RatingPromptPolicy.shouldPrompt(updated, isFirstSession == true, promptedThisSession, now)) return
        promptedThisSession = true
        show(project)
    }

    private fun show(project: Project?) {
        var answered = false
        val notification = NotificationGroupManager.getInstance().getNotificationGroup(NOTIFICATION_GROUP)
            .createNotification(
                "Is Batch &amp; CMD Script Support useful to you? A rating or a GitHub star helps other developers find it.",
                NotificationType.INFORMATION,
            )
        fun answer(answer: RatingAnswer, notification: Notification) {
            answered = true
            answer(answer)
            notification.expire()
            when (answer) {
                RatingAnswer.RATE -> BrowserUtil.browse(REVIEW_URL)
                RatingAnswer.STAR -> BrowserUtil.browse(REPO_URL)
                else -> Unit
            }
        }
        notification
            .addAction(NotificationAction.createSimple("Rate") { answer(RatingAnswer.RATE, notification) })
            .addAction(NotificationAction.createSimple("Star on GitHub") { answer(RatingAnswer.STAR, notification) })
            .addAction(NotificationAction.createSimple("Later") { answer(RatingAnswer.LATER, notification) })
            .addAction(NotificationAction.createSimple("Don't ask again") { answer(RatingAnswer.NEVER, notification) })
            .whenExpired { if (!answered) answer(RatingAnswer.DISMISSED) }
        Notifications.Bus.notify(notification, project)
    }

    @Synchronized
    fun answer(answer: RatingAnswer) {
        store(RatingPromptPolicy.applyAnswer(current(), answer, Instant.now()))
    }

    private fun current() = RatingState(
        firstUseAt = state.firstUseAt.takeIf { it > 0 }?.let(Instant::ofEpochMilli),
        lastUseDay = state.lastUseDay?.let(LocalDate::parse),
        useDays = state.useDays,
        promptCount = state.promptCount,
        snoozedUntil = state.snoozedUntil.takeIf { it > 0 }?.let(Instant::ofEpochMilli),
        done = state.done,
    )

    private fun store(value: RatingState) {
        state.firstUseAt = value.firstUseAt?.toEpochMilli() ?: 0L
        state.lastUseDay = value.lastUseDay?.toString()
        state.useDays = value.useDays
        state.promptCount = value.promptCount
        state.snoozedUntil = value.snoozedUntil?.toEpochMilli() ?: 0L
        state.done = value.done
    }

    companion object {
        const val NOTIFICATION_GROUP = "Batch/CMD Script Support"
        const val REPO_URL = "https://github.com/JuanTorchia/gmm-batch-jetbrains"
        const val REVIEW_URL = "https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-/reviews"

        fun getInstance(): RatingPrompt = service()
    }
}

/** A saved script is the successful use: the user edited a Batch/CMD file, not just opened the IDE. */
class RatingPromptSaveListener : FileDocumentManagerListener {
    override fun beforeDocumentSaving(document: Document) {
        val file = FileDocumentManager.getInstance().getFile(document) ?: return
        if (file.fileType != BatchFileType) return
        RatingPrompt.getInstance().onSuccessfulUse(ProjectLocator.getInstance().guessProjectForFile(file))
    }
}
