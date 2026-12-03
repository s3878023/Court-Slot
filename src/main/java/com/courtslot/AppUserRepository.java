package com.courtslot;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AppUserRepository extends JpaRepository<com.courtslot.AppUser, String> {
}
