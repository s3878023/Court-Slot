package com.courtslot.config;

import com.courtslot.domain.Booking;
import com.courtslot.domain.Court;
import com.courtslot.domain.Facility;
import com.courtslot.domain.FacilityImage;
import com.courtslot.repository.BookingRepository;
import com.courtslot.repository.CourtRepository;
import com.courtslot.repository.FacilityImageRepository;
import com.courtslot.repository.FacilityRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Configuration
public class DataInitializer {
    @Bean
    CommandLineRunner initializeDatabase(FacilityRepository facilities, CourtRepository courts,
                                        BookingRepository bookings, FacilityImageRepository images,
                                        JdbcTemplate jdbcTemplate) {
        return args -> {
            removeLegacyFacilityBookingConstraint(jdbcTemplate);
            initializeCourts(facilities, courts, bookings);
            migrateLegacyFacilityImages(facilities, images);
        };
    }

    private void migrateLegacyFacilityImages(FacilityRepository facilities, FacilityImageRepository images) {
        for (Facility facility : facilities.findAll()) {
            String legacyPreviewUrl = facility.getPreviewImageUrl();
            if (legacyPreviewUrl != null && !legacyPreviewUrl.isBlank()
                    && !images.existsByFacilityIdAndImageUrl(facility.getId(), legacyPreviewUrl)) {
                images.save(new FacilityImage(facility, legacyPreviewUrl));
            }
            if (legacyPreviewUrl != null) {
                facility.setPreviewImageUrl(null);
                facilities.save(facility);
            }
        }
    }

    private void initializeCourts(FacilityRepository facilities, CourtRepository courts,
                                  BookingRepository bookings) {
        for (Facility facility : facilities.findAll()) {
            if (courts.countByFacilityId(facility.getId()) == 0) {
                createCourts(facility, courts);
            }
        }

        List<Booking> legacyBookings = bookings.findByCourtIsNull();
        List<Booking> migratedBookings = new ArrayList<>();
        for (Booking booking : legacyBookings) {
            List<Court> facilityCourts = courts.findAllByFacilityIdOrderByIdAsc(booking.getFacility().getId());
            if (!facilityCourts.isEmpty()) {
                booking.assignCourt(facilityCourts.get(0));
                booking.setStatus(Booking.Status.APPROVED);
                migratedBookings.add(booking);
            }
        }
        bookings.saveAll(migratedBookings);
    }

    private void createCourts(Facility facility, CourtRepository courts) {
        for (int number = 1; number <= 10; number++) {
            courts.save(new Court(facility, "Court " + number));
        }
    }

    private void removeLegacyFacilityBookingConstraint(JdbcTemplate jdbcTemplate) {
        List<String> constraints = jdbcTemplate.query(
                "SELECT CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                        + "WHERE TABLE_SCHEMA = CURRENT_SCHEMA() AND TABLE_NAME = 'BOOKINGS' "
                        + "AND CONSTRAINT_TYPE = 'UNIQUE'",
                (resultSet, rowNumber) -> resultSet.getString("CONSTRAINT_NAME"));
        Set<String> legacyColumns = Set.of("FACILITY_ID", "BOOKING_DATE", "START_TIME");
        for (String constraint : constraints) {
            List<String> columns = jdbcTemplate.query(
                    "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE "
                            + "WHERE CONSTRAINT_SCHEMA = CURRENT_SCHEMA() AND CONSTRAINT_NAME = ? "
                            + "ORDER BY ORDINAL_POSITION",
                    (resultSet, rowNumber) -> resultSet.getString("COLUMN_NAME"), constraint);
            if (new HashSet<>(columns).equals(legacyColumns)) {
                jdbcTemplate.execute("ALTER TABLE bookings DROP CONSTRAINT \"" + constraint.replace("\"", "\"\"") + "\"");
            }
        }
    }
}
