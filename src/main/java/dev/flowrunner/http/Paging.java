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
package dev.flowrunner.http;

import lombok.Builder;

/**
 * How an API is asked for its pages.
 *
 * @param pageParameter query parameter with the number of the page
 * @param sizeParameter query parameter with the number of items per page
 * @param firstPage     number of the first page, 0 or 1 for most APIs
 * @param maxPages      pages read at most
 */
@Builder
public record Paging(String pageParameter, String sizeParameter, int firstPage, int pageSize, int maxPages) {

    /**
     * Completed by Lombok, with these default values. Declared here because Javadoc reads the sources without Lombok.
     */
    public static class PagingBuilder {
        private String pageParameter = "page";
        private String sizeParameter = "size";
        private int pageSize = 50;
        private int maxPages = 20;
    }

    public Paging {
        if (pageSize < 1 || maxPages < 1) {
            throw new IllegalArgumentException("The page size and the maximum of pages must be at least 1");
        }
    }
}
