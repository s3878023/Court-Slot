package com.courtslot;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    @EntityGraph(attributePaths = "sender")
    List<ChatMessage> findByFacilityIdAndPlayerUsernameOrderByCreatedAtAsc(Long facilityId, String playerUsername);
}
