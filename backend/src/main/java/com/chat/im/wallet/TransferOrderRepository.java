package com.chat.im.wallet;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface TransferOrderRepository extends JpaRepository<TransferOrder, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TransferOrder> findWithLockById(Long id);

    List<TransferOrder> findByStatusAndExpiresAtLessThanEqual(String status, LocalDateTime expiresAt);
}
