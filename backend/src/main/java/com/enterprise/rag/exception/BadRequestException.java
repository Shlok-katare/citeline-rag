package com.enterprise.rag.exception;

/**
 * Thrown for invalid client requests that fail domain validation.
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
