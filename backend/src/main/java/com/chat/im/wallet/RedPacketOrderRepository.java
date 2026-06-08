package com.chat.im.wallet;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface RedPacketOrderRepository extends JpaRepository<RedPacketOrder, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RedPacketOrder> findWithLockById(Long id);

    List<RedPacketOrder> findByStatusInAndExpiresAtLessThanEqual(Collection<String> statuses, LocalDateTime expiresAt);
}
