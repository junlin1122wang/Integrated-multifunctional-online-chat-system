package com.chat.im.social;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class FriendGroupCrudIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void currentUserCanRenameDeleteGroupAndUpdateFriendRemark() throws Exception {
        String aliceToken = register("group_crud_alice", "Alice Group", "group_crud_alice@example.com");
        String bobToken = register("group_crud_bob", "Bob Group", "group_crud_bob@example.com");

        sendFriendRequest(aliceToken, "group_crud_bob", "hello");
        long requestId = latestIncomingRequestId(bobToken);
        acceptRequest(bobToken, requestId);
        long friendshipId = firstFriendshipId(aliceToken);

        long groupId = createGroup(aliceToken, "Project Team");

        mockMvc.perform(patch("/api/friends/groups/{groupId}", groupId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("groupName", "Core Team"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groupName").value("Core Team"));

        mockMvc.perform(patch("/api/friends/{friendshipId}/remark", friendshipId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("remark", "Bob Remark"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.remark").value("Bob Remark"));

        mockMvc.perform(patch("/api/friends/{friendshipId}/group", friendshipId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("groupId", groupId))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groupId").value(groupId));

        mockMvc.perform(delete("/api/friends/groups/{groupId}", groupId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].groupName").value("My Friends"))
            .andExpect(jsonPath("$.data[0].remark").value("Bob Remark"));
    }

    private long createGroup(String token, String groupName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/friends/groups")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("groupName", groupName))))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();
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

    private void acceptRequest(String token, long requestId) throws Exception {
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk());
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
