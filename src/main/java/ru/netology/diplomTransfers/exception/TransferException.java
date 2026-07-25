package ru.netology.diplomTransfers.exception;

import lombok.Getter;

@Getter
public class TransferException extends RuntimeException {
    private final int statusCode;

    public TransferException(String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }
}
