package com.chat.im.message;

import com.chat.im.user.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageReceiptRepository extends JpaRepository<MessageReceipt, Long> {

    Optional<MessageReceipt> findByMessageIdAndUser(Long messageId, User user);

    void deleteByMessageId(Long messageId);

    void deleteByMessageConversationId(Long conversationId);
}
