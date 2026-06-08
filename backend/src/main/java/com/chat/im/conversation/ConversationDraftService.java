package com.chat.im.conversation;

import com.chat.im.common.exception.BusinessException;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConversationDraftService {

    private final ConversationService conversationService;
    private final ConversationDraftRepository conversationDraftRepository;
    private final UserService userService;

    @Transactional(readOnly = true)
    public ConversationDtos.ConversationDraftResponse getDraft(Long conversationId) {
        User currentUser = currentUser();
        Conversation conversation = requireAccessibleConversation(conversationId, currentUser);
        return conversationDraftRepository.findByUserAndConversation(currentUser, conversation)
            .map(this::toResponse)
            .orElse(null);
    }

    @Transactional
    public ConversationDtos.ConversationDraftResponse saveDraft(
        Long conversationId,
        ConversationDtos.SaveConversationDraftRequest request
    ) {
        User currentUser = currentUser();
        Conversation conversation = requireAccessibleConversation(conversationId, currentUser);
        String normalizedContent = request.content() == null ? "" : request.content().trim();
        if (normalizedContent.isEmpty()) {
            conversationDraftRepository.deleteByUserAndConversation(currentUser, conversation);
            return null;
        }
        ConversationDraft draft = conversationDraftRepository.findByUserAndConversation(currentUser, conversation)
            .orElseGet(() -> {
                ConversationDraft created = new ConversationDraft();
                created.setUser(currentUser);
                created.setConversation(conversation);
                return created;
            });
        draft.setContent(normalizedContent);
        return toResponse(conversationDraftRepository.save(draft));
    }

    @Transactional
    public void deleteDraft(Long conversationId) {
        User currentUser = currentUser();
        Conversation conversation = requireAccessibleConversation(conversationId, currentUser);
        conversationDraftRepository.deleteByUserAndConversation(currentUser, conversation);
    }

    @Transactional
    public void deleteDraftForUserConversation(User user, Conversation conversation) {
        if (user == null || conversation == null) {
            return;
        }
        conversationDraftRepository.deleteByUserAndConversation(user, conversation);
    }

    @Transactional(readOnly = true)
    public List<ConversationDtos.ConversationDraftResponse> listDrafts() {
        return conversationDraftRepository.findByUserOrderByUpdatedAtDesc(currentUser()).stream()
            .map(this::toResponse)
            .toList();
    }

    private Conversation requireAccessibleConversation(Long conversationId, User currentUser) {
        if (conversationId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Conversation is required");
        }
        Conversation conversation = conversationService.requireConversation(conversationId);
        conversationService.requireMember(conversationId, currentUser);
        return conversation;
    }

    private User currentUser() {
        return userService.requireUser(SecurityUtils.currentUser().getId());
    }

    private ConversationDtos.ConversationDraftResponse toResponse(ConversationDraft draft) {
        return new ConversationDtos.ConversationDraftResponse(
            draft.getConversation().getId(),
            draft.getContent(),
            draft.getUpdatedAt()
        );
    }
}
