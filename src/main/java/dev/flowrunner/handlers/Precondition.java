/*
 * Copyright (c) 2026 Nidhal Ben Yarou
 * 
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * 
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * 
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 * 
 */
package dev.flowrunner.handlers;

import java.util.Map;

/**
 * Checked before a flow runs. When it isn't met, it may adjust the target system and is checked once more. A
 * precondition that is still not met, or that throws, is logged as a warning and the flow runs anyway, unless
 * {@link #skipsFlowWhenNotMet()}.
 */
@FunctionalInterface
public interface Precondition {

    boolean isMet(Map<String, String> parameters);

    /**
     * Changes the target system so that {@link #isMet(Map)} can pass. Does nothing by default.
     */
    default void adjust(Map<String, String> parameters) {
    }

    /**
     * Whether {@link #adjust(Map)} is only allowed on paths whose {@code brave} attribute is true.
     */
    default boolean requiresBraveMode() {
        return false;
    }

    default boolean skipsFlowWhenNotMet() {
        return false;
    }

    /**
     * Whether changes made to the session are kept for the flow. By default the precondition works on a copy.
     */
    default boolean preparesFlowState() {
        return false;
    }

    /**
     * First version supported, inclusive. A precondition not supporting the version of the path is not checked.
     */
    default int sinceVersion() {
        return 0;
    }

    /**
     * First version no longer supported, exclusive.
     */
    default int untilVersion() {
        return Integer.MAX_VALUE;
    }

    default String friendlyName() {
        return FriendlyNames.of(this, "Precondition");
    }

    default String description() {
        return "";
    }
}
