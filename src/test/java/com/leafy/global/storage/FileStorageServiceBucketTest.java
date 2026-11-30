package com.leafy.global.storage;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 앱 전용 MinIO 계정 배포(manage-bucket=false)에서는 기동 시 버킷·정책을 건드리지 않는다. */
class FileStorageServiceBucketTest {

    @Test
    void doesNotTouchBucketPolicyWhenDisabled() {
        S3Client s3 = mock(S3Client.class);
        new FileStorageService(s3, "leafy", "/files", false).init();
        verifyNoInteractions(s3);
    }

    @Test
    void keepsExistingBehaviourByDefault() {
        S3Client s3 = mock(S3Client.class);
        new FileStorageService(s3, "leafy", "/files", true).init();
        verify(s3).putBucketPolicy(any(PutBucketPolicyRequest.class));
    }
}
