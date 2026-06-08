package com.chat.im.message;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MessageHistorySearchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void conversationMessagesSupportPaginationKeywordAndTimeRange() throws Exception {
        String aliceToken = register("message_search_alice", "Message Search Alice", "message_search_alice@example.com");
        String bobToken = register("message_search_bob", "Message Search Bob", "message_search_bob@example.com");

        sendFriendRequest(aliceToken, "message_search_bob", "history please");
        long requestId = latestIncomingRequestId(bobToken);
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        long conversationId = firstConversationId(aliceToken);

        LocalDateTime firstTime = sendMessage(aliceToken, conversationId, "alpha note").sendTime();
        LocalDateTime secondTime = sendMessage(aliceToken, conversationId, "keyword second").sendTime();
        LocalDateTime thirdTime = sendMessage(aliceToken, conversationId, "keyword third").sendTime();

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .param("page", "0")
                .param("size", "2")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].content").value("keyword second"))
            .andExpect(jsonPath("$.data[1].content").value("keyword third"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .param("page", "1")
                .param("size", "2")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].content").value("alpha note"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .param("keyword", "keyword")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].content").value("keyword second"))
            .andExpect(jsonPath("$.data[1].content").value("keyword third"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .param("from", secondTime.toString())
                .param("to", thirdTime.toString())
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].content").value("keyword second"))
            .andExpect(jsonPath("$.data[1].content").value("keyword third"));
    }

    @Test
    void globalMessageSearchReturnsVisibleMessagesOnly() throws Exception {
        String aliceToken = register("message_search_global_alice", "Global Search Alice", "message_search_global_alice@example.com");
        String bobToken = register("message_search_global_bob", "Global Search Bob", "message_search_global_bob@example.com");

        sendFriendRequest(aliceToken, "message_search_global_bob", "global search please");
        long requestId = latestIncomingRequestId(bobToken);
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        long conversationId = firstConversationId(aliceToken);
        SentMessage visibleMessage = sendMessage(aliceToken, conversationId, "周会纪要 keyword 保留");
        SentMessage deletedMessage = sendMessage(aliceToken, conversationId, "周会纪要 keyword 删除");

        mockMvc.perform(get("/api/messages/search")
                .param("keyword", "keyword")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(delete("/api/messages/{messageId}", deletedMessage.id())
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/messages/search")
                .param("keyword", "keyword")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].messageId").value(visibleMessage.id()))
            .andExpect(jsonPath("$.data[0].conversationId").value(conversationId))
            .andExpect(jsonPath("$.data[0].contentPreview").value("周会纪要 keyword 保留"));

        mockMvc.perform(get("/api/messages/search")
                .param("keyword", "keyword")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    void globalMessageSearchIncludesGroupMessagesAndHonorsCurrentUserDeletion() throws Exception {
        String aliceToken = register("message_search_group_alice", "Group Search Alice", "message_search_group_alice@example.com");
        String bobToken = register("message_search_group_bob", "Group Search Bob", "message_search_group_bob@example.com");
        String carolToken = register("message_search_group_carol", "Group Search Carol", "message_search_group_carol@example.com");

        long groupConversationId = createGroupConversation(
            aliceToken,
            "全局搜索群聊",
            List.of(authorId(bobToken), authorId(carolToken))
        );

        SentMessage visibleGroupMessage = sendMessage(aliceToken, groupConversationId, "群聊 keyword 保留");
        SentMessage deletedForAliceMessage = sendMessage(bobToken, groupConversationId, "群聊 keyword 删除");

        mockMvc.perform(delete("/api/messages/{messageId}", deletedForAliceMessage.id())
                .param("conversationId", String.valueOf(groupConversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/messages/search")
                .param("keyword", "keyword")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].messageId").value(visibleGroupMessage.id()))
            .andExpect(jsonPath("$.data[0].conversationId").value(groupConversationId))
            .andExpect(jsonPath("$.data[0].conversationTitle").value("全局搜索群聊"))
            .andExpect(jsonPath("$.data[0].contentPreview").value("群聊 keyword 保留"));

        mockMvc.perform(get("/api/messages/search")
                .param("keyword", "keyword")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    void conversationAroundMessageReturnsFocusMessageAndNeighbors() throws Exception {
        String aliceToken = register("message_search_around_alice", "Around Alice", "message_search_around_alice@example.com");
        String bobToken = register("message_search_around_bob", "Around Bob", "message_search_around_bob@example.com");

        sendFriendRequest(aliceToken, "message_search_around_bob", "around please");
        long requestId = latestIncomingRequestId(bobToken);
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        long conversationId = firstConversationId(aliceToken);
        sendMessage(aliceToken, conversationId, "before one");
        sendMessage(aliceToken, conversationId, "before two");
        SentMessage focusMessage = sendMessage(aliceToken, conversationId, "focus keyword");
        sendMessage(aliceToken, conversationId, "after one");
        sendMessage(aliceToken, conversationId, "after two");

        mockMvc.perform(get("/api/messages/conversations/{conversationId}/around/{messageId}", conversationId, focusMessage.id())
                .param("before", "2")
                .param("after", "1")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(4))
            .andExpect(jsonPath("$.data[0].content").value("before one"))
            .andExpect(jsonPath("$.data[1].content").value("before two"))
            .andExpect(jsonPath("$.data[2].id").value(focusMessage.id()))
            .andExpect(jsonPath("$.data[2].content").value("focus keyword"))
            .andExpect(jsonPath("$.data[3].content").value("after one"));
    }

    private void sendFriendRequest(String token, String targetUsername, String verifyMessage) throws Exception {
        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", targetUsername,
                    "verifyMessage", verifyMessage))))
            .andExpect(status().isOk());
    }

    private long latestIncomingRequestId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("id")
            .asLong();
    }

    private long firstConversationId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("id")
            .asLong();
    }

    private long authorId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users/me")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();
    }

    private long createGroupConversation(String token, String groupName, List<Long> memberIds) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", groupName,
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", memberIds))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("conversationId")
            .asLong();
    }

    private SentMessage sendMessage(String token, long conversationId, String content) throws Exception {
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
        return new SentMessage(
            data.path("id").asLong(),
            LocalDateTime.parse(data.path("sendTime").asText()));
    }

    private String register(String username, String nickname, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "username", username,
                    "password", "Password123!",
                    "nickname", nickname,
                    "email", email))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("token")
            .asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record SentMessage(Long id, LocalDateTime sendTime) {
    }
}
