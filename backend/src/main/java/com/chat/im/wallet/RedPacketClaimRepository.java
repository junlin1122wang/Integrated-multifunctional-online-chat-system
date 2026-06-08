package com.chat.im.wallet;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RedPacketClaimRepository extends JpaRepository<RedPacketClaim, Long> {

    boolean existsByRedPacketOrderIdAndClaimerId(Long redPacketOrderId, Long claimerUserId);

    List<RedPacketClaim> findByRedPacketOrderIdOrderByClaimedAtAscIdAsc(Long redPacketOrderId);
}
