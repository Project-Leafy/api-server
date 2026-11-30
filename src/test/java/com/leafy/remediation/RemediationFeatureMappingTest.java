package com.leafy.remediation;

import com.leafy.diagnosis.controller.DiagnosisController;
import com.leafy.global.controller.ImageUploadController;
import com.leafy.plant.controller.PlantIdentificationController;
import com.leafy.recommendation.controller.RecommendationController;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 기능 게이트의 경로가 실제 업무 handler 의 POST 매핑과 같은지 확인한다(경로가 바뀌면 게이트가 조용히 빠진다). */
class RemediationFeatureMappingTest {

    @Test
    void everyFeaturePathIsARealPostHandler() {
        Set<String> posts = new HashSet<>();
        for (Class<?> type : new Class<?>[]{ImageUploadController.class, DiagnosisController.class,
                PlantIdentificationController.class, RecommendationController.class}) {
            String base = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class).value()[0];
            for (Method m : type.getDeclaredMethods()) {
                PostMapping post = AnnotatedElementUtils.findMergedAnnotation(m, PostMapping.class);
                if (post != null) {
                    String[] paths = post.value().length > 0 ? post.value() : post.path();
                    if (paths.length == 0) {
                        posts.add(base);
                    }
                    Arrays.stream(paths).forEach(p -> posts.add(base + p));
                }
            }
        }
        for (RemediationFeature feature : RemediationFeature.values()) {
            assertThat(feature.method()).isEqualTo("POST");
            assertThat(posts).as(feature.id()).contains(feature.path());
        }
    }
}
