package com.schemesathi.cli.service;

/** A business-rule failure with a message that is safe to show to the user as-is. */
public class ValidationException extends Exception {

    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}