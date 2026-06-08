package com.chat.im.chatgroup;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupCheckInRepository extends JpaRepository<GroupCheckIn, Long> {

    Optional<GroupCheckIn> findTopByGroupIdAndUserIdOrderByCheckInDateDesc(Long groupId, Long userId);

    boolean existsByGroupIdAndUserIdAndCheckInDate(Long groupId, Long userId, LocalDate checkInDate);

    List<GroupCheckIn> findByGroupIdAndCheckInDateOrderByCheckInTimeAsc(Long groupId, LocalDate checkInDate);
}
