package com.gym.workload.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidWorkloadEventException extends RuntimeException {

    public InvalidWorkloadEventException(String message) {
        super(message);
    }
}
