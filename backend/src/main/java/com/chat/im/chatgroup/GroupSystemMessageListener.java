package com.chat.im.chatgroup;

import com.chat.im.message.MessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GroupSystemMessageListener {

    private final MessageService messageService;

    @EventListener
    public void handle(GroupSystemMessageRequestedEvent event) {
        messageService.createGroupSystemMessage(
            event.group().getConversation(),
            event.group(),
            event.sender(),
            event.systemMeta()
        );
    }
}
