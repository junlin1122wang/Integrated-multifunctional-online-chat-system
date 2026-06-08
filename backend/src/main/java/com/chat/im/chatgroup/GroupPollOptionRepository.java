package com.chat.im.chatgroup;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupPollOptionRepository extends JpaRepository<GroupPollOption, Long> {

    List<GroupPollOption> findByPollIdOrderBySortOrderAscIdAsc(Long pollId);
}
