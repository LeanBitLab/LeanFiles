package org.leanbitlab.files2.host

import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

/** Runs [task] on this executor; false when it was refused because the executor was shut down (the task never ran). */
internal fun Executor.tryExecute(task: Runnable): Boolean = try {
    execute(task)
    true
} catch (_: RejectedExecutionException) {
    false
}
