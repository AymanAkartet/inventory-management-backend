package com.ayman.inventorymanagementsystem.security;

public class InvalidTokenException extends RuntimeException {

    private static final String MESSAGE = "Invalid access token";

    public InvalidTokenException() {
        super(MESSAGE, null, false, false);
    }
}
