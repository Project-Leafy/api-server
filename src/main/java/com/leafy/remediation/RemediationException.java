package com.leafy.remediation;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 관리 API 거부. reason 은 응답과 로그에 그대로 남는 고정 문자열이다. */
@Getter
public class RemediationException extends RuntimeException {

    private final HttpStatus status;
    private final String reason;

    RemediationException(HttpStatus status, String reason) {
        super(reason);
        this.status = status;
        this.reason = reason;
    }
}
