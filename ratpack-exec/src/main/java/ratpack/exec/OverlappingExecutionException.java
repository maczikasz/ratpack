/*
 * Copyright 2014 the original author or authors.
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

package ratpack.exec;

import java.util.Arrays;

/**
 * An instance of this exception will be logged when execution overlaps.
 */
public class OverlappingExecutionException extends RuntimeException {

  private static final long serialVersionUID = 0;

  private final StackTraceElement[] firstFulfillmentStack;

  /**
   * Constructor.
   *
   * @param message exception message
   */
  public OverlappingExecutionException(String message) {
    super(message);
    this.firstFulfillmentStack = null;
  }

  /**
   * Constructor.
   *
   * @param message exception message
   * @param cause the exception thrown during overlapping execution
   */
  public OverlappingExecutionException(String message, Throwable cause) {
    super(message, cause);
    this.firstFulfillmentStack = null;
  }

  /**
   * Constructor.
   *
   * @param message exception message
   * @param cause the exception thrown during overlapping execution
   * @param firstFulfillmentStack the stack trace captured at the time of the original (first) fulfillment,
   *                              or {@code null} if it was not captured. The intended use is to diagnose
   *                              double-fulfillment races: the stack of the first fulfillment reveals
   *                              the original caller fleet-wide.
   * @since 1.10
   */
  public OverlappingExecutionException(String message, Throwable cause, StackTraceElement[] firstFulfillmentStack) {
    super(message, cause);
    this.firstFulfillmentStack = firstFulfillmentStack;
  }

  /**
   * The stack trace captured at the time of the original (first) fulfillment, if available.
   *
   * @return the first-fulfillment stack, or {@code null} if it was not captured
   * @since 1.10
   */
  public StackTraceElement[] getFirstFulfillmentStack() {
    return firstFulfillmentStack;
  }

  @Override
  public String getMessage() {
    StackTraceElement[] stack = firstFulfillmentStack;
    if (stack == null || stack.length == 0) {
      return super.getMessage();
    }
    StringBuilder sb = new StringBuilder();
    sb.append(super.getMessage());
    sb.append("\n\tFirst fulfillment was at:");
    for (StackTraceElement element : stack) {
      sb.append("\n\t\tat ").append(element);
    }
    return sb.toString();
  }

  static String formatFirstStack(StackTraceElement[] stack) {
    return stack == null ? "null" : Arrays.toString(stack);
  }
}
