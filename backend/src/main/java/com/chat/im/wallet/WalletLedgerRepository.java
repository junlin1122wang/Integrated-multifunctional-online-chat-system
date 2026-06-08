package com.chat.im.wallet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletLedgerRepository extends JpaRepository<WalletLedger, Long> {

    List<WalletLedger> findTop20ByUserIdOrderByCreatedAtDesc(Long userId);

    List<WalletLedger> findByUserIdOrderByCreatedAtDesc(Long userId);
}
