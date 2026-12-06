package com.leafy.journal.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CreateGrowthRecordRequest(
    @NotNull(message = "기록 날짜는 필수입니다.") LocalDate recordDate,
    String photoUrl, // 선택. 앱은 사진 없이도 일지를 쓸 수 있다 (V3)
    String memo,
    Boolean watered,
    Boolean fertilized,
    Boolean pruned,
    Boolean repotted,
    String waterAmountType,
    String fertilizerType
) {}
