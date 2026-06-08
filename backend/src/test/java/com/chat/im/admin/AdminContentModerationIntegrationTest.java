package com.chat.im.admin;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class AdminContentModerationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminCanDeleteMessageAndGroupAndAuditThem() throws Exception {
        RegisteredUser alice = register("admin_content_alice", "Admin Content Alice", "admin_content_alice@example.com");
        RegisteredUser bob = register("admin_content_bob", "Admin Content Bob", "admin_content_bob@example.com");

        sendFriendRequest(alice.token(), "admin_content_bob", "moderation flow");
        long requestId = latestIncomingRequestId(bob.token());
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bob.token())))
            .andExpect(status().isOk());

        long privateConversationId = firstConversationId(alice.token());
        long messageId = sendMessage(alice.token(), privateConversationId, "message to remove");

        String adminToken = loginAsAdmin();

        mockMvc.perform(get("/api/admin/messages")
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].content").value("message to remove"));

        mockMvc.perform(delete("/api/admin/messages/{messageId}", messageId)
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", privateConversationId)
                .header("Authorization", bearer(alice.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        MvcResult groupResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(alice.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Delete Me Group",
                    "groupAvatar", "",
                    "notice", "moderated",
                    "memberIds", List.of(bob.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(groupResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long groupConversationId = groupData.path("conversationId").asLong();

        mockMvc.perform(get("/api/admin/groups")
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(groupId))
            .andExpect(jsonPath("$.data[0].groupName").value("Delete Me Group"));

        mockMvc.perform(delete("/api/admin/groups/{groupId}", groupId)
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(alice.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", groupConversationId,
                    "contentType", "TEXT",
                    "content", "should fail",
                    "atUserIds", List.of()))))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/admin/logs")
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.action == 'DELETE_MESSAGE')]").isNotEmpty())
            .andExpect(jsonPath("$.data[?(@.action == 'DELETE_GROUP')]").isNotEmpty());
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

    private long sendMessage(String token, long conversationId, String content) throws Exception {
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
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();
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

    private String loginAsAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "username", "admin",
                    "password", "Admin123!"))))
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

    private record RegisteredUser(Long userId, String token) {
    }
}
