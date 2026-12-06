package com.leafy.remediation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RemediationFeatureStateRepository extends JpaRepository<RemediationFeatureState, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from RemediationFeatureState s where s.featureId = :featureId")
    Optional<RemediationFeatureState> findForUpdate(@Param("featureId") String featureId);
}
