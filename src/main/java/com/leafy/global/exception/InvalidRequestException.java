package com.leafy.global.exception;

/** 요청 형식은 맞지만 업무 규칙상 받아들일 수 없다 (예: 상태를 SICK 으로 직접 변경). 400 으로 응답한다. */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
