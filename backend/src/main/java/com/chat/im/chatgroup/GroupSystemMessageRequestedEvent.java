package com.chat.im.chatgroup;

import com.chat.im.message.MessageDtos;
import com.chat.im.user.User;

public record GroupSystemMessageRequestedEvent(
    ChatGroup group,
    User sender,
    MessageDtos.SystemMeta systemMeta
) {
}
