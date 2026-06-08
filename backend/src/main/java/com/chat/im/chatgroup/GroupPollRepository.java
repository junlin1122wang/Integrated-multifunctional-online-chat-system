package com.chat.im.chatgroup;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupPollRepository extends JpaRepository<GroupPoll, Long> {

    List<GroupPoll> findByGroupIdOrderByCreatedAtDesc(Long groupId);
}
