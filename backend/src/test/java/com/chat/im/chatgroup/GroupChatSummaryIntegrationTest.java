package com.chat.im.chatgroup;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.chat.im.ai.DeepSeekClient;
import com.chat.im.common.enums.ContentType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.message.GroupMessage;
import com.chat.im.message.GroupMessageRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GroupChatSummaryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GroupMessageRepository groupMessageRepository;

    @MockBean
    private DeepSeekClient deepSeekClient;

    @Test
    void groupMemberCanGenerateAndBrowseSummaryHistory() throws Exception {
        RegisteredUser owner = register("group_summary_owner", "Summary Owner", "group_summary_owner@example.com");
        RegisteredUser member = register("group_summary_member", "Summary Member", "group_summary_member@example.com");

        GroupContext group = createGroup(owner.token(), "总结群聊", List.of(member.userId()));
        for (int index = 1; index <= 12; index += 1) {
            sendGroupMessage(owner.token(), group.conversationId(), "第 " + index + " 条群聊消息");
        }

        when(deepSeekClient.generateSummary(anyString()))
            .thenReturn("讨论摘要\n第一版总结\n关键信息\n记录了最近讨论\n待跟进\n暂无明确待跟进事项")
            .thenReturn("讨论摘要\n第二版总结\n关键信息\n补充了新结论\n待跟进\n联系相关同学确认");

        MvcResult firstSummaryResult = mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groupId").value(group.groupId()))
            .andExpect(jsonPath("$.data.conversationId").value(group.conversationId()))
            .andExpect(jsonPath("$.data.scopeLabel").value("最近5条消息"))
            .andExpect(jsonPath("$.data.messageCount").value(5))
            .andExpect(jsonPath("$.data.createdByNickname").value("Summary Member"))
            .andExpect(jsonPath("$.data.content").value("讨论摘要\n第一版总结\n关键信息\n记录了最近讨论\n待跟进\n暂无明确待跟进事项"))
            .andReturn();

        long firstSummaryId = objectMapper.readTree(firstSummaryResult.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        MvcResult secondSummaryResult = mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.messageCount").value(5))
            .andExpect(jsonPath("$.data.content").value("讨论摘要\n第二版总结\n关键信息\n补充了新结论\n待跟进\n联系相关同学确认"))
            .andReturn();

        long secondSummaryId = objectMapper.readTree(secondSummaryResult.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(get("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].id").value(secondSummaryId))
            .andExpect(jsonPath("$.data[1].id").value(firstSummaryId))
            .andExpect(jsonPath("$.data[0].groupNameSnapshot").value("总结群聊"));

        mockMvc.perform(get("/api/groups/{groupId}/summaries/{summaryId}", group.groupId(), firstSummaryId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(firstSummaryId))
            .andExpect(jsonPath("$.data.content").value("讨论摘要\n第一版总结\n关键信息\n记录了最近讨论\n待跟进\n暂无明确待跟进事项"));
    }

    @Test
    void summaryGenerationOnlyUsesLatestFiveVisibleMessages() throws Exception {
        RegisteredUser owner = register("group_summary_latest_owner", "Latest Owner", "group_summary_latest_owner@example.com");
        RegisteredUser member = register("group_summary_latest_member", "Latest Member", "group_summary_latest_member@example.com");

        GroupContext group = createGroup(owner.token(), "最新消息群", List.of(member.userId()));
        for (int index = 1; index <= 8; index += 1) {
            sendGroupMessage(owner.token(), group.conversationId(), "最新测试消息 " + index);
        }

        when(deepSeekClient.generateSummary(anyString()))
            .thenReturn("讨论摘要\n仅基于最近五条\n关键信息\n验证消息窗口\n待跟进\n暂无明确待跟进事项");

        mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.scopeLabel").value("最近5条消息"))
            .andExpect(jsonPath("$.data.messageCount").value(5));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(deepSeekClient).generateSummary(promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        Assertions.assertFalse(prompt.contains("最新测试消息 1"));
        Assertions.assertFalse(prompt.contains("最新测试消息 2"));
        Assertions.assertFalse(prompt.contains("最新测试消息 3"));
        Assertions.assertTrue(prompt.contains("最新测试消息 4"));
        Assertions.assertTrue(prompt.contains("最新测试消息 5"));
        Assertions.assertTrue(prompt.contains("最新测试消息 6"));
        Assertions.assertTrue(prompt.contains("最新测试消息 7"));
        Assertions.assertTrue(prompt.contains("最新测试消息 8"));
    }

    @Test
    void summaryGenerationSkipsSystemRecalledAndDeletedMessages() throws Exception {
        RegisteredUser owner = register("group_summary_filter_owner", "Filter Owner", "group_summary_filter_owner@example.com");
        RegisteredUser member = register("group_summary_filter_member", "Filter Member", "group_summary_filter_member@example.com");

        GroupContext group = createGroup(owner.token(), "过滤测试群", List.of(member.userId()));

        long visibleOwnerMessageId = sendGroupMessage(owner.token(), group.conversationId(), "保留的第一条消息").messageId();
        sendGroupMessage(member.token(), group.conversationId(), "保留的第二条消息");
        long systemMessageId = sendGroupMessage(owner.token(), group.conversationId(), "这条系统消息不该进入总结").messageId();
        long recalledMessageId = sendGroupMessage(owner.token(), group.conversationId(), "这条撤回消息不该进入总结").messageId();
        long deletedMessageId = sendGroupMessage(owner.token(), group.conversationId(), "这条对成员已删除的消息不该进入总结").messageId();

        GroupMessage systemMessage = groupMessageRepository.findById(systemMessageId)
            .orElseThrow(() -> new AssertionError("System message should exist"));
        systemMessage.setContentType(ContentType.SYSTEM);
        groupMessageRepository.save(systemMessage);

        mockMvc.perform(post("/api/messages/{messageId}/recall", recalledMessageId)
                .param("conversationId", String.valueOf(group.conversationId()))
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/api/messages/{messageId}", deletedMessageId)
                .param("conversationId", String.valueOf(group.conversationId()))
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk());

        when(deepSeekClient.generateSummary(anyString()))
            .thenReturn("讨论摘要\n过滤测试\n关键信息\n只保留可见消息\n待跟进\n暂无明确待跟进事项");

        mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.messageCount").value(2));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(deepSeekClient).generateSummary(promptCaptor.capture());
        String prompt = promptCaptor.getValue();
        Assertions.assertTrue(prompt.contains("保留的第一条消息"));
        Assertions.assertTrue(prompt.contains("保留的第二条消息"));
        Assertions.assertFalse(prompt.contains("这条系统消息不该进入总结"));
        Assertions.assertFalse(prompt.contains("这条撤回消息不该进入总结"));
        Assertions.assertFalse(prompt.contains("这条对成员已删除的消息不该进入总结"));
        Assertions.assertFalse(prompt.contains(String.valueOf(visibleOwnerMessageId + 1000)));
    }

    @Test
    void nonMemberCannotGenerateOrReadGroupSummaries() throws Exception {
        RegisteredUser owner = register("group_summary_access_owner", "Access Owner", "group_summary_access_owner@example.com");
        RegisteredUser member = register("group_summary_access_member", "Access Member", "group_summary_access_member@example.com");
        RegisteredUser outsider = register("group_summary_access_outsider", "Access Outsider", "group_summary_access_outsider@example.com");

        GroupContext group = createGroup(owner.token(), "权限群聊", List.of(member.userId()));
        sendGroupMessage(owner.token(), group.conversationId(), "一条可以总结的消息");
        when(deepSeekClient.generateSummary(anyString()))
            .thenReturn("讨论摘要\n权限测试\n关键信息\n仅群成员可见\n待跟进\n暂无明确待跟进事项");

        mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(outsider.token())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("You are not a group member"));

        mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(outsider.token())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("You are not a group member"));
    }

    @Test
    void summaryDetailMustBelongToRequestedGroup() throws Exception {
        RegisteredUser owner = register("group_summary_scope_owner", "Scope Owner", "group_summary_scope_owner@example.com");

        GroupContext firstGroup = createGroup(owner.token(), "第一群", List.of());
        GroupContext secondGroup = createGroup(owner.token(), "第二群", List.of());
        sendGroupMessage(owner.token(), firstGroup.conversationId(), "第一群的消息");
        when(deepSeekClient.generateSummary(anyString()))
            .thenReturn("讨论摘要\n跨群校验\n关键信息\n详情必须属于当前群\n待跟进\n暂无明确待跟进事项");

        MvcResult summaryResult = mockMvc.perform(post("/api/groups/{groupId}/summaries", firstGroup.groupId())
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andReturn();

        long summaryId = objectMapper.readTree(summaryResult.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(get("/api/groups/{groupId}/summaries/{summaryId}", secondGroup.groupId(), summaryId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Group chat summary not found"));
    }

    @Test
    void summaryGenerationReturnsReadableDeepSeekErrors() throws Exception {
        RegisteredUser owner = register("group_summary_error_owner", "Error Owner", "group_summary_error_owner@example.com");
        GroupContext group = createGroup(owner.token(), "错误群聊", List.of());
        sendGroupMessage(owner.token(), group.conversationId(), "触发上游异常的消息");

        when(deepSeekClient.generateSummary(anyString()))
            .thenThrow(new BusinessException(HttpStatus.BAD_GATEWAY, "DeepSeek summary service is temporarily unavailable"));

        mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.message").value("DeepSeek summary service is temporarily unavailable"));
    }

    @Test
    void longSummaryContentCanBePersistedAndReadBack() throws Exception {
        RegisteredUser owner = register("group_summary_long_owner", "Long Owner", "group_summary_long_owner@example.com");
        GroupContext group = createGroup(owner.token(), "长总结群", List.of());
        for (int index = 1; index <= 8; index += 1) {
            sendGroupMessage(owner.token(), group.conversationId(), "长总结消息 " + index);
        }

        String longSummary = "讨论摘要\n"
            + IntStream.rangeClosed(1, 40)
                .mapToObj(index -> "第" + index + "段：这是一段用于验证长文本总结可以稳定保存到数据库中的内容。")
                .collect(Collectors.joining("\n"))
            + "\n关键信息\n"
            + IntStream.rangeClosed(1, 20)
                .mapToObj(index -> "关键点" + index + "：系统需要支持超过 255 个字符的总结正文。")
                .collect(Collectors.joining("\n"))
            + "\n待跟进\n"
            + "继续验证历史查看卡片可以读取完整总结。";

        when(deepSeekClient.generateSummary(anyString())).thenReturn(longSummary);

        MvcResult result = mockMvc.perform(post("/api/groups/{groupId}/summaries", group.groupId())
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value(longSummary))
            .andReturn();

        long summaryId = objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(get("/api/groups/{groupId}/summaries/{summaryId}", group.groupId(), summaryId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value(longSummary));
    }

    private RegisteredUser register(String username, String nickname, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "username", username,
                    "password", "Password123!",
                    "nickname", nickname,
                    "email", email))))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return new RegisteredUser(
            data.path("user").path("id").asLong(),
            data.path("token").asText());
    }

    private GroupContext createGroup(String token, String groupName, List<Long> memberIds) throws Exception {
        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", groupName,
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", memberIds))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        return new GroupContext(
            groupData.path("id").asLong(),
            groupData.path("conversationId").asLong()
        );
    }

    private SentGroupMessage sendGroupMessage(String token, long conversationId, String content) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", content,
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return new SentGroupMessage(data.path("id").asLong(), data.path("content").asText());
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record RegisteredUser(Long userId, String token) {
    }

    private record GroupContext(Long groupId, Long conversationId) {
    }

    private record SentGroupMessage(Long messageId, String content) {
    }
}
