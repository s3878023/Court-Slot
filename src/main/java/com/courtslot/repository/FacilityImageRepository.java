package com.courtslot.repository;

import com.courtslot.domain.FacilityImage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FacilityImageRepository extends JpaRepository<FacilityImage, Long> {
    List<FacilityImage> findAllByFacilityIdOrderByIdAsc(Long facilityId);

    boolean existsByFacilityIdAndImageUrl(Long facilityId, String imageUrl);
}
