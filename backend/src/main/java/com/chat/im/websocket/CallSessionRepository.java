package com.chat.im.websocket;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CallSessionRepository extends JpaRepository<CallSession, Long> {

    Optional<CallSession> findBySessionId(String sessionId);
}
