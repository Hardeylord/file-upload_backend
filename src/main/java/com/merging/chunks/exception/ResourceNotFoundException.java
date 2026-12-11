package com.merging.chunks.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends RuntimeException{

    HttpStatus status;
    public ResourceNotFoundException(String message,HttpStatus status) {
        super(message);
        this.status=status;
    }
}
