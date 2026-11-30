package com.leafy.remediation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RemediationAccountStateRepository extends JpaRepository<RemediationAccountState, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from RemediationAccountState s where s.userId = :userId")
    Optional<RemediationAccountState> findForUpdate(@Param("userId") Long userId);
}
