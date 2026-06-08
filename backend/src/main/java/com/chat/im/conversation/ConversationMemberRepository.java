package com.chat.im.conversation;

import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMemberRepository extends JpaRepository<ConversationMember, Long> {

    List<ConversationMember> findByUserOrderByConversationLastMessageTimeDesc(User user);

    @EntityGraph(attributePaths = "user")
    List<ConversationMember> findByConversationId(Long conversationId);

    Optional<ConversationMember> findByConversationIdAndUser(Long conversationId, User user);

    void deleteByConversationIdAndUserId(Long conversationId, Long userId);

    void deleteByConversationId(Long conversationId);
}
