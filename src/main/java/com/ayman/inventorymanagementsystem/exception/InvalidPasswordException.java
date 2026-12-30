package com.ayman.inventorymanagementsystem.exception;

public class InvalidPasswordException extends RuntimeException {

    public static final String MESSAGE = "Password must be between 8 and 72 UTF-8 bytes";

    public InvalidPasswordException() {
        super(MESSAGE);
    }
}
