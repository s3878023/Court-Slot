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

import java.math.BigDecimal;
import java.util.List;

@Service
public class OwnerFacilityService {
    public static final int MAX_COURTS_PER_FACILITY = 100;

    private final AppUserRepository users;
    private final FacilityRepository facilities;
    private final CourtRepository courts;
    private final BookingRepository bookings;

    public OwnerFacilityService(AppUserRepository users, FacilityRepository facilities,
                                CourtRepository courts, BookingRepository bookings) {
        this.users = users;
        this.facilities = facilities;
        this.courts = courts;
        this.bookings = bookings;
    }

    @Transactional
    public Facility create(String ownerUsername, String name, String sport, String address,
                           BigDecimal hourlyRate, int courtCount) {
        AppUser owner = requireOwner(ownerUsername);
        String cleanedName = name == null ? "" : name.trim();
        String cleanedSport = sport == null ? "" : sport.trim();
        String cleanedAddress = address == null ? "" : address.trim();
        if (cleanedName.isEmpty() || cleanedName.length() > 120
                || cleanedSport.isEmpty() || cleanedSport.length() > 60
                || cleanedAddress.isEmpty() || cleanedAddress.length() > 240
                || hourlyRate == null || hourlyRate.signum() < 0
                || hourlyRate.scale() > 2 || hourlyRate.precision() > 10
                || courtCount < 1 || courtCount > MAX_COURTS_PER_FACILITY) {
            throw new OwnerFacilityException("Enter valid facility details, a rate, and 1 to 100 courts.");
        }

        Facility facility = facilities.save(
                new Facility(cleanedName, cleanedSport, cleanedAddress, hourlyRate, owner));
        for (int number = 1; number <= courtCount; number++) {
            courts.save(new Court(facility, "Court " + number));
        }
        return facility;
    }

    @Transactional
    public Court addCourt(Long facilityId, String ownerUsername) {
        requireOwner(ownerUsername);
        Facility facility = facilities.findByIdForUpdate(facilityId)
                .orElseThrow(() -> new OwnerFacilityException(HttpStatus.NOT_FOUND, "Facility not found."));
        requireFacilityOwner(facility, ownerUsername);

        List<Court> existingCourts = courts.findAllByFacilityIdOrderByIdAsc(facilityId);
        if (existingCourts.size() >= MAX_COURTS_PER_FACILITY) {
            throw new OwnerFacilityException("A facility can have up to 100 courts.");
        }
        int nextNumber = existingCourts.stream()
                .mapToInt(court -> parseCourtNumber(court.getName()))
                .max()
                .orElse(0) + 1;
        return courts.save(new Court(facility, "Court " + nextNumber));
    }

    @Transactional
    public void removeCourt(Long courtId, String ownerUsername) {
        requireOwner(ownerUsername);
        Court court = courts.findByIdForUpdate(courtId)
                .orElseThrow(() -> new OwnerFacilityException(HttpStatus.NOT_FOUND, "Court not found."));
        requireFacilityOwner(court.getFacility(), ownerUsername);
        if (bookings.existsByCourtId(courtId)) {
            throw new OwnerFacilityException(court.getName() + " has booking history and cannot be removed.");
        }
        if (courts.countByFacilityId(court.getFacility().getId()) <= 1) {
            throw new OwnerFacilityException("A facility must keep at least one court.");
        }
        courts.delete(court);
    }

    private AppUser requireOwner(String username) {
        AppUser owner = users.findById(username)
                .orElseThrow(() -> new OwnerFacilityException(HttpStatus.UNAUTHORIZED, "Account not found."));
        if (owner.getRole() != AppUser.Role.OWNER) {
            throw new OwnerFacilityException(HttpStatus.FORBIDDEN, "Only facility owners can manage facilities.");
        }
        return owner;
    }

    private void requireFacilityOwner(Facility facility, String username) {
        if (!facility.getOwner().getUsername().equals(username)) {
            throw new OwnerFacilityException(HttpStatus.FORBIDDEN,
                    "You can only manage your own facilities.");
        }
    }

    private int parseCourtNumber(String name) {
        if (!name.startsWith("Court ")) {
            return 0;
        }
        try {
            return Integer.parseInt(name.substring("Court ".length()));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    public static final class OwnerFacilityException extends RuntimeException {
        private final HttpStatus status;

        public OwnerFacilityException(String message) {
            this(HttpStatus.BAD_REQUEST, message);
        }

        public OwnerFacilityException(HttpStatus status, String message) {
            super(message);
            this.status = status;
        }

        public HttpStatus getStatus() {
            return status;
        }
    }
}
