package com.leafy.global.exception;

/** 로그인은 했지만 대상에 접근할 권한이 없다 (예: 남의 식물). 403 으로 응답한다. */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
