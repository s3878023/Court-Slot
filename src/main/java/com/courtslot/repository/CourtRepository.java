package com.courtslot.repository;

import com.courtslot.domain.Court;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CourtRepository extends JpaRepository<Court, Long> {
    List<Court> findAllByFacilityIdOrderByIdAsc(Long facilityId);

    long countByFacilityId(Long facilityId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select court from Court court where court.id = :id")
    Optional<Court> findByIdForUpdate(@Param("id") Long id);
}
