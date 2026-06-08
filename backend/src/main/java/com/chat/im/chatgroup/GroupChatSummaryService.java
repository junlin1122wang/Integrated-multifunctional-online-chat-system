package com.chat.im.chatgroup;

import com.chat.im.ai.DeepSeekClient;
import com.chat.im.common.enums.ContentType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.message.GroupMessage;
import com.chat.im.message.GroupMessageRepository;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupChatSummaryService {

    private static final int SUMMARY_MESSAGE_LIMIT = 5;
    private static final int SUMMARY_FETCH_WINDOW = 300;
    private static final DateTimeFormatter PROMPT_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GroupService groupService;
    private final GroupChatSummaryRepository groupChatSummaryRepository;
    private final GroupMessageRepository groupMessageRepository;
    private final UserService userService;
    private final DeepSeekClient deepSeekClient;

    @Transactional
    public GroupDtos.GroupChatSummaryDetail generateSummary(Long groupId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        ChatGroup group = groupService.requireGroup(groupId);
        groupService.requireGroupMember(groupId, currentUser.getId());
        groupService.ensureGroupActive(group);

        List<GroupMessage> sourceMessages = groupMessageRepository
            .findByConversationIdOrderBySendTimeDesc(
                group.getConversation().getId(),
                PageRequest.of(0, SUMMARY_FETCH_WINDOW)
            ).stream()
            .filter(message -> isSummarizableFor(message, currentUser))
            .limit(SUMMARY_MESSAGE_LIMIT)
            .sorted(Comparator.comparing(GroupMessage::getSendTime).thenComparing(GroupMessage::getId))
            .toList();

        if (sourceMessages.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "当前群聊还没有可总结的最近消息");
        }

        LocalDateTime rangeStart = sourceMessages.get(0).getSendTime();
        LocalDateTime rangeEnd = sourceMessages.get(sourceMessages.size() - 1).getSendTime();
        String summary = deepSeekClient.generateSummary(buildPrompt(group, sourceMessages));

        GroupChatSummary groupChatSummary = new GroupChatSummary();
        groupChatSummary.setGroup(group);
        groupChatSummary.setCreatedBy(currentUser);
        groupChatSummary.setGroupNameSnapshot(group.getGroupName());
        groupChatSummary.setScopeLabel(resolveScopeLabel(sourceMessages.size()));
        groupChatSummary.setMessageCount(sourceMessages.size());
        groupChatSummary.setRangeStart(rangeStart);
        groupChatSummary.setRangeEnd(rangeEnd);
        groupChatSummary.setContent(summary);
        GroupChatSummary saved = groupChatSummaryRepository.save(groupChatSummary);
        return toDetail(saved);
    }

    @Transactional(readOnly = true)
    public List<GroupDtos.GroupChatSummaryListItem> listSummaries(Long groupId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        groupService.requireGroupMember(groupId, currentUser.getId());
        return groupChatSummaryRepository.findByGroupIdOrderByCreatedAtDescIdDesc(groupId).stream()
            .map(this::toListItem)
            .toList();
    }

    @Transactional(readOnly = true)
    public GroupDtos.GroupChatSummaryDetail detail(Long groupId, Long summaryId) {
        User currentUser = userService.requireUser(SecurityUtils.currentUser().getId());
        groupService.requireGroupMember(groupId, currentUser.getId());
        GroupChatSummary summary = groupChatSummaryRepository.findByIdAndGroupId(summaryId, groupId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Group chat summary not found"));
        return toDetail(summary);
    }

    private boolean isSummarizableFor(GroupMessage message, User currentUser) {
        if (message.isRecallFlag() || message.getContentType() == ContentType.SYSTEM) {
            return false;
        }
        return !parseDeletedByUsers(message.getDeletedByUserIds()).contains(currentUser.getId());
    }

    private String buildPrompt(ChatGroup group, List<GroupMessage> messages) {
        StringBuilder builder = new StringBuilder();
        builder.append("请根据以下群聊消息生成中文纯文本总结。\n")
            .append("要求：\n")
            .append("1. 只能基于提供的聊天内容总结，不要虚构事实。\n")
            .append("2. 输出必须包含且只包含以下三个小节标题：讨论摘要、关键信息、待跟进。\n")
            .append("3. 每个小节使用简洁自然的中文段落或短条目。\n")
            .append("4. 如果聊天中没有明确待办，请在“待跟进”里写“暂无明确待跟进事项”。\n\n")
            .append("群聊名称：").append(group.getGroupName()).append('\n')
            .append("消息范围：").append(messages.get(0).getSendTime().format(PROMPT_TIME_FORMATTER))
            .append(" 至 ")
            .append(messages.get(messages.size() - 1).getSendTime().format(PROMPT_TIME_FORMATTER))
            .append("，最近可见消息共 ").append(messages.size()).append(" 条。\n\n")
            .append("聊天记录：\n");

        for (GroupMessage message : messages) {
            builder.append('[')
                .append(message.getSendTime().format(PROMPT_TIME_FORMATTER))
                .append("] ")
                .append(resolveSenderDisplayName(message))
                .append("：")
                .append(resolveSummaryContent(message))
                .append('\n');
        }
        return builder.toString();
    }

    private String resolveSenderDisplayName(GroupMessage message) {
        if (message.getSenderGroupNickname() != null && !message.getSenderGroupNickname().isBlank()) {
            return message.getSenderGroupNickname().trim();
        }
        return message.getFromUser().getNickname();
    }

    private String resolveSummaryContent(GroupMessage message) {
        return switch (message.getContentType()) {
            case IMAGE -> "[图片]";
            case AUDIO -> "[语音]";
            case FILE -> "[文件]";
            case EMOJI, TEXT -> message.getContent();
            default -> "[" + message.getContentType().name() + "]";
        };
    }

    private String resolveScopeLabel(int messageCount) {
        return "最近" + messageCount + "条消息";
    }

    private GroupDtos.GroupChatSummaryListItem toListItem(GroupChatSummary summary) {
        return new GroupDtos.GroupChatSummaryListItem(
            summary.getId(),
            summary.getGroup().getId(),
            summary.getGroup().getConversation().getId(),
            summary.getGroupNameSnapshot(),
            summary.getScopeLabel(),
            summary.getMessageCount(),
            summary.getRangeStart(),
            summary.getRangeEnd(),
            summary.getCreatedAt(),
            summary.getCreatedBy().getNickname()
        );
    }

    private GroupDtos.GroupChatSummaryDetail toDetail(GroupChatSummary summary) {
        return new GroupDtos.GroupChatSummaryDetail(
            summary.getId(),
            summary.getGroup().getId(),
            summary.getGroup().getConversation().getId(),
            summary.getGroupNameSnapshot(),
            summary.getScopeLabel(),
            summary.getMessageCount(),
            summary.getRangeStart(),
            summary.getRangeEnd(),
            summary.getCreatedAt(),
            summary.getCreatedBy().getNickname(),
            summary.getContent()
        );
    }

    private Set<Long> parseDeletedByUsers(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashSet<>();
        }
        Set<Long> deletedBy = new LinkedHashSet<>();
        Arrays.stream(raw.split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .map(Long::valueOf)
            .forEach(deletedBy::add);
        return deletedBy;
    }
}
