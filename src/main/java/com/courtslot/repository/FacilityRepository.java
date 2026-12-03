package com.courtslot.repository;

import com.courtslot.domain.Facility;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FacilityRepository extends JpaRepository<Facility, Long> {
    List<Facility> findByOwnerUsername(String username);

    @EntityGraph(attributePaths = "owner")
    Optional<Facility> findWithOwnerById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select facility from Facility facility where facility.id = :id")
    Optional<Facility> findByIdForUpdate(@Param("id") Long id);
}
