package com.chat.im.conversation;

import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationDraftRepository extends JpaRepository<ConversationDraft, Long> {

    @EntityGraph(attributePaths = "conversation")
    List<ConversationDraft> findByUserOrderByUpdatedAtDesc(User user);

    @EntityGraph(attributePaths = "conversation")
    Optional<ConversationDraft> findByUserAndConversation(User user, Conversation conversation);

    void deleteByUserAndConversation(User user, Conversation conversation);

    void deleteByConversation(Conversation conversation);
}
