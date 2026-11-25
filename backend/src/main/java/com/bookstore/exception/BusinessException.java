package com.bookstore.exception;

public class BusinessException extends RuntimeException {
    public final String code;

    public final int status;

    public BusinessException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
