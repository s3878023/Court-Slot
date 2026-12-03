package com.courtslot.repository;

import com.courtslot.domain.Booking;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    boolean existsByCourtIdAndDateAndStartTime(Long courtId, LocalDate date, LocalTime startTime);

    boolean existsByCourtIdAndDateAndStartTimeAndStatusIn(
            Long courtId, LocalDate date, LocalTime startTime, List<Booking.Status> statuses);

    @EntityGraph(attributePaths = {"court", "player"})
    List<Booking> findByFacilityIdAndDateOrderByStartTime(Long facilityId, LocalDate date);

    @EntityGraph(attributePaths = {"facility", "player", "court"})
    List<Booking> findByFacilityOwnerUsernameOrderByDateAscStartTimeAsc(String username);

    @EntityGraph(attributePaths = {"facility", "court"})
    List<Booking> findByPlayerUsernameOrderByDateAscStartTimeAsc(String username);

    @EntityGraph(attributePaths = "facility")
    List<Booking> findByCourtIsNull();

    boolean existsByCourtId(Long courtId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select booking from Booking booking where booking.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);
}
