package com.chat.im.social;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.chat.im.friend.FriendGroup;
import com.chat.im.friend.FriendGroupRepository;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class FriendManagementIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private FriendGroupRepository friendGroupRepository;

    @Test
    void friendRequestsCanBeIgnoredRejectedAndResent() throws Exception {
        String aliceToken = register("friend_ignore_alice", "Alice Ignore", "friend_ignore_alice@example.com");
        String bobToken = register("friend_ignore_bob", "Bob Ignore", "friend_ignore_bob@example.com");

        sendFriendRequest(aliceToken, "friend_ignore_bob", "first request");
        long firstRequestId = latestIncomingRequestId(bobToken);

        mockMvc.perform(post("/api/friends/requests/{requestId}/ignore", firstRequestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].status").value("IGNORED"));

        sendFriendRequest(aliceToken, "friend_ignore_bob", "second request");
        long secondRequestId = latestIncomingRequestId(bobToken);

        mockMvc.perform(post("/api/friends/requests/{requestId}/reject", secondRequestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].status").value("REJECTED"));
    }

    @Test
    void friendCanMoveGroupBlockUnblockAndDelete() throws Exception {
        String aliceUsername = "friend_ops_alice";
        String bobUsername = "friend_ops_bob";
        String aliceToken = register(aliceUsername, "Alice Ops", "friend_ops_alice@example.com");
        String bobToken = register(bobUsername, "Bob Ops", "friend_ops_bob@example.com");

        sendFriendRequest(aliceToken, bobUsername, "be friends");
        long requestId = latestIncomingRequestId(bobToken);
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].status").value("ONLINE"));

        long conversationId = firstConversationId(aliceToken);
        long friendshipId = firstFriendshipId(aliceToken);

        User alice = userRepository.findByUsername(aliceUsername).orElseThrow();
        FriendGroup teammates = new FriendGroup();
        teammates.setUser(alice);
        teammates.setGroupName("Teammates");
        teammates.setSortOrder(99);
        long newGroupId = friendGroupRepository.save(teammates).getId();

        mockMvc.perform(patch("/api/friends/{friendshipId}/group", friendshipId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("groupId", newGroupId))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groupId").value(newGroupId))
            .andExpect(jsonPath("$.data.groupName").value("Teammates"));

        mockMvc.perform(post("/api/friends/{friendshipId}/block", friendshipId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.blocked").value(true));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(bobToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "blocked message",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/friends/{friendshipId}/unblock", friendshipId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.blocked").value(false));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(bobToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "after unblock",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("after unblock"));

        mockMvc.perform(delete("/api/friends/{friendshipId}", friendshipId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void customFriendGroupCanBeCreatedThroughApi() throws Exception {
        String token = register("friend_group_alice", "Friend Group Alice", "friend_group_alice@example.com");

        mockMvc.perform(post("/api/friends/groups")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Teammates",
                    "sortOrder", 9))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.groupName").value("Teammates"))
            .andExpect(jsonPath("$.data.sortOrder").value(9));

        mockMvc.perform(get("/api/friends/groups")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.groupName == 'Teammates')]").isNotEmpty());
    }

    @Test
    void friendSpecialCareCanBeEnabledAndDisabled() throws Exception {
        String aliceToken = register("friend_special_alice", "Alice Special", "friend_special_alice@example.com");
        String bobUsername = "friend_special_bob";
        String bobToken = register(bobUsername, "Bob Special", "friend_special_bob@example.com");

        sendFriendRequest(aliceToken, bobUsername, "special care");
        long requestId = latestIncomingRequestId(bobToken);
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        long friendshipId = firstFriendshipId(aliceToken);

        mockMvc.perform(patch("/api/friends/{friendshipId}/special-care", friendshipId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("enabled", true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.specialCare").value(true));

        mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].specialCare").value(true));

        mockMvc.perform(patch("/api/friends/{friendshipId}/special-care", friendshipId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("enabled", false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.specialCare").value(false));

        mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].specialCare").value(false));
    }

    private void sendFriendRequest(String token, String targetUsername, String verifyMessage) throws Exception {
        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", targetUsername,
                    "verifyMessage", verifyMessage))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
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

    private long firstFriendshipId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("friendshipId")
            .asLong();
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
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return data.path("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
