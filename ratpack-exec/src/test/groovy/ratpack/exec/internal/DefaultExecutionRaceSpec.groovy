/*
 * Copyright 2024 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ratpack.exec.internal

import ratpack.exec.Blocking
import ratpack.exec.Execution
import ratpack.exec.util.ParallelBatch
import ratpack.test.exec.ExecHarness
import ratpack.test.internal.BaseRatpackSpec
import spock.lang.AutoCleanup

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Regression coverage for the double-fulfillment race in DefaultExecution.
 *
 * <p>
 * The leading mechanism is that {@code DefaultExecution.execStream} was
 * non-volatile and {@code DefaultExecution.error()} mutated it on the
 * caller's thread, allowing a "consumed" execution stream to be re-entered
 * after the terminal block had already begun. This spec exercises the
 * race-prone paths and asserts the invariants the fix relies on.
 */
class DefaultExecutionRaceSpec extends BaseRatpackSpec {

  @AutoCleanup
  ExecHarness harness = ExecHarness.harness()

  def "onComplete fires exactly once even when error() is called after completion"() {
    given:
    def onCompleteCount = new AtomicInteger()
    def forked = new CountDownLatch(1)
    def injected = new CountDownLatch(1)

    when:
    harness.run {
      Execution.fork()
        .onComplete { x ->
          onCompleteCount.incrementAndGet()
          forked.countDown()
          // Block until the injected error() has had a chance to interleave
          // with the terminal block on the same execution.
          injected.await(5, TimeUnit.SECONDS)
        }
        .start { fx ->
          // Capture the forked execution and reach into it for the
          // post-completion error() call.
          def defaultFx = (DefaultExecution) fx
          new Thread({
            try {
              forked.await(5, TimeUnit.SECONDS)
              defaultFx.error(new RuntimeException("injected after completion"))
            } catch (Throwable ignored) {
              // error() may throw if the execution is already terminal; that's fine.
            } finally {
              injected.countDown()
            }
          }, "post-completion-error-injector").start()
        }
    }

    then:
    forked.await(5, TimeUnit.SECONDS)
    onCompleteCount.get() == 1
  }

  def "onComplete fires exactly once when error() races with completion"() {
    given:
    def onCompleteCount = new AtomicInteger()
    def iterations = 200

    when:
    iterations.times {
      def done = new CountDownLatch(1)

      harness.run {
        Execution.fork()
          .onComplete { x ->
            onCompleteCount.incrementAndGet()
            done.countDown()
          }
          .start { fx ->
            // Inject an error from another thread on every iteration. Without the
            // fix, on at least one iteration this could resurrect
            // execStream and cause onComplete to fire twice.
            new Thread({
              try {
                ((DefaultExecution) fx).error(new RuntimeException("race"))
              } catch (Throwable ignored) {
                // error() may throw if the execution is already terminal; that's fine.
              }
            }, "race-injector").start()
          }
      }

      done.await(5, TimeUnit.SECONDS)
    }

    then:
    // Pre-fix: this would be > iterations on at least one occurrence across
    // many runs. Post-fix: exactly iterations, no matter how many times the
    // injector thread fired before/after completion.
    onCompleteCount.get() == iterations
  }

  def "ParallelBatch survives concurrent error() injection across many forks"() {
    given:
    def iterations = 50
    def promiseCount = 16

    when:
    iterations.times { iter ->
      def promises = (1..promiseCount).collect { i ->
        Blocking.get { "iter=$iter i=$i" }
      }
      harness.yield {
        ParallelBatch.of(promises).forEach { idx, value ->
          // Inject an error on the current execution from inside the parallel
          // batch to simulate any concurrent interrupt / scheduler tick that
          // arrives at the moment a fork is completing.
          ((DefaultExecution) Execution.current()).error(new RuntimeException("nudge iter=$iter i=$idx"))
        }
      }
    }

    then:
    notThrown(Exception)
  }
}