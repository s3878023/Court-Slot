package com.courtslot.service;

import com.courtslot.domain.AppUser;
import com.courtslot.domain.Booking;
import com.courtslot.domain.Court;
import com.courtslot.domain.Facility;
import com.courtslot.repository.AppUserRepository;
import com.courtslot.repository.BookingRepository;
import com.courtslot.repository.CourtRepository;
import com.courtslot.repository.FacilityRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class BookingService {
    public record RequestedSlot(Long courtId, Integer hour) {
    }

    public static final int FIRST_BOOKING_HOUR = 8;
    public static final int LAST_BOOKING_HOUR = 21;
    private static final int MAX_SELECTED_SLOTS = 50;
    private static final List<Booking.Status> OCCUPYING_STATUSES =
            List.of(Booking.Status.PENDING, Booking.Status.APPROVED);

    private final AppUserRepository users;
    private final FacilityRepository facilities;
    private final CourtRepository courts;
    private final BookingRepository bookings;

    public BookingService(AppUserRepository users, FacilityRepository facilities,
                          CourtRepository courts, BookingRepository bookings) {
        this.users = users;
        this.facilities = facilities;
        this.courts = courts;
        this.bookings = bookings;
    }

    @Transactional
    public List<Booking> requestBookings(Long facilityId, String username, LocalDate date,
                                         List<RequestedSlot> selections) {
        if (date == null || date.isBefore(LocalDate.now()) || selections == null
                || selections.isEmpty() || selections.size() > MAX_SELECTED_SLOTS
                || selections.stream().anyMatch(selection -> selection == null)) {
            throw new BookingException(HttpStatus.BAD_REQUEST,
                    "Choose a future date and up to 50 available court sessions.");
        }

        Set<RequestedSlot> uniqueSelections = new HashSet<>(selections);
        if (uniqueSelections.size() != selections.size()) {
            throw new BookingException(HttpStatus.BAD_REQUEST, "A session can only be selected once.");
        }

        LocalTime now = LocalTime.now();
        boolean invalidTime = selections.stream().anyMatch(selection ->
                selection.courtId() == null || selection.hour() == null
                        || selection.hour() < FIRST_BOOKING_HOUR || selection.hour() > LAST_BOOKING_HOUR
                        || date.equals(LocalDate.now()) && selection.hour() <= now.getHour());
        if (invalidTime) {
            throw new BookingException(HttpStatus.BAD_REQUEST,
                    "One or more selected sessions are not available.");
        }

        Facility facility = facilities.findWithOwnerById(facilityId)
                .orElseThrow(() -> new BookingException(HttpStatus.NOT_FOUND, "Facility not found."));
        AppUser player = users.findById(username)
                .orElseThrow(() -> new BookingException(HttpStatus.UNAUTHORIZED, "Account not found."));
        if (player.getRole() != AppUser.Role.PLAYER) {
            throw new BookingException(HttpStatus.FORBIDDEN, "Only player accounts can request bookings.");
        }

        Map<Long, Court> lockedCourts = new HashMap<>();
        for (Long courtId : selections.stream().map(RequestedSlot::courtId).distinct().sorted().toList()) {
            Court court = courts.findByIdForUpdate(courtId)
                    .orElseThrow(() -> new BookingException(HttpStatus.BAD_REQUEST,
                            "One or more selected courts are not available."));
            if (!court.getFacility().getId().equals(facilityId)) {
                throw new BookingException(HttpStatus.BAD_REQUEST,
                        "One or more selected courts do not belong to this facility.");
            }
            lockedCourts.put(courtId, court);
        }

        for (RequestedSlot selection : selections) {
            boolean unavailable = bookings.existsByCourtIdAndDateAndStartTimeAndStatusIn(
                    selection.courtId(), date, LocalTime.of(selection.hour(), 0), OCCUPYING_STATUSES);
            if (unavailable) {
                throw new BookingException(HttpStatus.CONFLICT,
                        "One or more selected sessions were just booked. Please choose another time.");
            }
        }

        List<Booking> requests = new ArrayList<>();
        for (RequestedSlot selection : selections) {
            requests.add(new Booking(facility, lockedCourts.get(selection.courtId()), player,
                    date, LocalTime.of(selection.hour(), 0)));
        }
        return bookings.saveAll(requests);
    }

    @Transactional
    public Booking changeStatus(Long bookingId, String ownerUsername, Booking.Status status) {
        Booking booking = bookings.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BookingException(HttpStatus.NOT_FOUND, "Booking not found."));
        if (!booking.getFacility().getOwner().getUsername().equals(ownerUsername)) {
            throw new BookingException(HttpStatus.FORBIDDEN,
                    "You can only manage booking requests for your facilities.");
        }
        if (booking.getStatus() != Booking.Status.PENDING) {
            throw new BookingException(HttpStatus.CONFLICT, "That booking request has already been handled.");
        }
        booking.setStatus(status);
        return bookings.save(booking);
    }

    public static final class BookingException extends RuntimeException {
        private final HttpStatus status;

        public BookingException(HttpStatus status, String message) {
            super(message);
            this.status = status;
        }

        public HttpStatus getStatus() {
            return status;
        }
    }
}
