package com.example

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.junit.runners.model.TestTimedOutException

/**
 * Enforces a per-test execution timeout without moving test execution off the caller/main Looper
 * thread (unlike JUnit's built-in Timeout rule, which runs tests on a background thread and breaks
 * Robolectric's ShadowPausedLooper and Compose UI rules).
 */
class MainThreadTimeoutRule(
  private val timeoutSeconds: Long = 30L,
) : TestRule {
  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        val targetThread = Thread.currentThread()
        val timedOut = AtomicBoolean(false)
        val executor =
          Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "test-timeout-watchdog").apply { isDaemon = true }
          }
        val watchdog =
          executor.schedule(
            {
              timedOut.set(true)
              targetThread.interrupt()
            },
            timeoutSeconds,
            TimeUnit.SECONDS,
          )
        try {
          base.evaluate()
          if (timedOut.get()) {
            throw TestTimedOutException(timeoutSeconds, TimeUnit.SECONDS)
          }
        } catch (t: Throwable) {
          if (timedOut.get()) {
            throw TestTimedOutException(timeoutSeconds, TimeUnit.SECONDS).apply { initCause(t) }
          }
          throw t
        } finally {
          watchdog.cancel(false)
          executor.shutdownNow()
          Thread.interrupted()
        }
      }
    }
}
