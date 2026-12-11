package com.merging.chunks.exception;

import org.springframework.http.HttpStatus;

public class UserNotFound extends RuntimeException {

    HttpStatus status;
    public UserNotFound(String message, HttpStatus status) {
        super(message);
        this.status=status;
    }
}
