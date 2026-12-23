package com.farm2.llm.client.exceptions;

public class CloseTalkException extends RuntimeException {
    public CloseTalkException(Throwable cause) {
        super(cause);
    }

    public CloseTalkException(String cause) {
        super(cause);
    }
}
