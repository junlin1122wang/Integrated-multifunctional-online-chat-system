package com.chat.im.chatgroup;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatSummaryRepository extends JpaRepository<GroupChatSummary, Long> {

    List<GroupChatSummary> findByGroupIdOrderByCreatedAtDescIdDesc(Long groupId);

    Optional<GroupChatSummary> findByIdAndGroupId(Long id, Long groupId);
}
