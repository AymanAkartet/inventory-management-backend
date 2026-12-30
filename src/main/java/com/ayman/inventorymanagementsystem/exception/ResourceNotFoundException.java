package com.ayman.inventorymanagementsystem.exception;
//type dyal eror li bghina
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}