package com.chat.im.chatgroup;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupPollVoteRepository extends JpaRepository<GroupPollVote, Long> {

    List<GroupPollVote> findByPollId(Long pollId);

    List<GroupPollVote> findByPollIdAndUserId(Long pollId, Long userId);

    long countByOptionId(Long optionId);

    void deleteByPollIdAndUserId(Long pollId, Long userId);
}
