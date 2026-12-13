package net.gmmhub.batch.rating

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.popup.JBPopupFactory

class GitHubLinksAction : DumbAwareAction() {
    private val links = linkedMapOf(
        "Star on GitHub" to RatingPrompt.REPO_URL,
        "Report an issue" to "${RatingPrompt.REPO_URL}/issues/new/choose",
        "Ask in Discussions" to "${RatingPrompt.REPO_URL}/discussions",
        "Rate on JetBrains Marketplace" to RatingPrompt.REVIEW_URL,
    )

    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    override fun actionPerformed(e: AnActionEvent) {
        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(links.keys.toList())
            .setTitle("Batch & CMD Script Support")
            .setItemChosenCallback { BrowserUtil.browse(links.getValue(it)) }
            .createPopup()
            .showInBestPositionFor(e.dataContext)
    }
}
