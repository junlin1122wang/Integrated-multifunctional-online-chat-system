package com.chat.im.message;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrivateMessageRepository extends JpaRepository<PrivateMessage, Long> {

    java.util.Optional<PrivateMessage> findByIdAndConversationId(Long id, Long conversationId);

    List<PrivateMessage> findTop50ByConversationIdOrderBySendTimeDesc(Long conversationId);

    List<PrivateMessage> findByConversationIdOrderBySendTimeAsc(Long conversationId);

    List<PrivateMessage> findByConversationIdAndFromUserIdOrderBySendTimeAsc(Long conversationId, Long fromUserId);

    void deleteByConversationId(Long conversationId);
}
