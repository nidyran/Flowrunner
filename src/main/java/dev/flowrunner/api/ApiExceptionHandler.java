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
package dev.flowrunner.api;

import dev.flowrunner.execution.InvalidDimensionPathException;
import dev.flowrunner.handlers.FlowNotFoundException;
import dev.flowrunner.script.ScriptAccessException;
import dev.flowrunner.validation.FlowConfigurationValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.NoSuchElementException;

/**
 * Explains rejected calls in the {@code detail} of a problem response.
 */
@RestControllerAdvice(basePackages = "dev.flowrunner")
public class ApiExceptionHandler {

    @ExceptionHandler({InvalidDimensionPathException.class, IllegalArgumentException.class,
            FlowConfigurationValidationException.class})
    public ResponseEntity<ProblemDetail> onInvalidRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler({FlowNotFoundException.class, NoSuchElementException.class})
    public ResponseEntity<ProblemDetail> onNotFound(RuntimeException exception) {
        return problem(HttpStatus.NOT_FOUND, exception);
    }

    @ExceptionHandler(ScriptAccessException.class)
    public ResponseEntity<ProblemDetail> onForbidden(RuntimeException exception) {
        return problem(HttpStatus.FORBIDDEN, exception);
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, RuntimeException exception) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ProblemDetail.forStatusAndDetail(status, exception.getMessage()));
    }
}
