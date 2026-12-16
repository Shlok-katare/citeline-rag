package com.enterprise.rag.exception;

/**
 * Thrown when attempting to create a resource that violates a uniqueness constraint.
 */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}
