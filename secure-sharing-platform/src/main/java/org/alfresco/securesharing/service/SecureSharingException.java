package org.alfresco.securesharing.service;

/**
 * Typed exception hierarchy for secure sharing error cases.
 */
public class SecureSharingException extends RuntimeException {

    private final ErrorCode errorCode;

    public enum ErrorCode {
        NOT_FOUND,
        EXPIRED,
        ALREADY_USED,
        ACCESS_DENIED,
        INVALID_REQUEST
    }

    public SecureSharingException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
