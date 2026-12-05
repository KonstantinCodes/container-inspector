package codes.konstantin.containerinspector.ui

import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.project.Project
import com.intellij.pom.Navigatable
import com.intellij.util.concurrency.AppExecutorUtil
import com.jetbrains.php.PhpIndex

/**
 * Helper for navigating to PHP classes from service definitions
 */
object NavigationHelper {

    /**
     * Navigate to a PHP class by fully qualified name.
     * Safe to call from any thread: the index lookup runs in a non-blocking read action
     * on a background thread (once indexes are ready), and navigation happens on the EDT.
     */
    fun navigateToClass(project: Project, className: String) {
        ReadAction.nonBlocking<Navigatable?> {
            val classes = PhpIndex.getInstance(project).getClassesByFQN(className)
            classes.firstOrNull() as? Navigatable
        }
            .inSmartMode(project)
            .expireWhen { project.isDisposed }
            .finishOnUiThread(ModalityState.defaultModalityState()) { navigatable ->
                navigatable?.navigate(true)
            }
            .submit(AppExecutorUtil.getAppExecutorService())
    }
}
