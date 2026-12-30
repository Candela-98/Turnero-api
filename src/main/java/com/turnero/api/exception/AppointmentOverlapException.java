package com.turnero.api.exception;

public class AppointmentOverlapException extends RuntimeException {
    private final String code;

    public AppointmentOverlapException(String message) {
        this(message, "CONFLICT");
    }

    public AppointmentOverlapException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
