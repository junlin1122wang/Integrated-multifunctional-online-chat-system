package com.chat.im.social;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
class UserAndGroupDiscoveryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void userSearchExcludesSelfAndDisabledUsersAndReflectsRelationStatus() throws Exception {
        RegisteredUser alice = register("discover_alice", "Discover Alice", "discover_alice@example.com");
        RegisteredUser bob = register("discover_bob", "Discover Bob", "discover_bob@example.com");
        RegisteredUser disabled = register("discover_disabled", "Discover Disabled", "discover_disabled@example.com");
        RegisteredUser signatureOnly = register("hidden_user", "Quiet User", "hidden_user@example.com");
        String adminToken = loginAsAdmin();

        mockMvc.perform(patch("/api/users/me")
                .header("Authorization", bearer(signatureOnly.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("signature", "discover_signature_only"))))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/users/{userId}/disable", disabled.userId())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk());

        MvcResult initialSearch = mockMvc.perform(get("/api/users/search")
                .header("Authorization", bearer(alice.token()))
                .param("keyword", "discover_"))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode initialResults = objectMapper.readTree(initialSearch.getResponse().getContentAsString()).path("data");
        assertUserMissing(initialResults, "discover_alice");
        assertUserMissing(initialResults, "discover_disabled");
        assertUserMissing(initialResults, "hidden_user");
        assertUserRelation(initialResults, "discover_bob", "NONE");

        sendFriendRequest(alice.token(), "discover_bob", "你好，认识一下");

        mockMvc.perform(get("/api/users/search")
                .header("Authorization", bearer(alice.token()))
                .param("keyword", "discover_bob"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].username").value("discover_bob"))
            .andExpect(jsonPath("$.data[0].relationStatus").value("OUTGOING_PENDING"));

        mockMvc.perform(get("/api/users/search")
                .header("Authorization", bearer(bob.token()))
                .param("keyword", "discover_alice"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].username").value("discover_alice"))
            .andExpect(jsonPath("$.data[0].relationStatus").value("INCOMING_PENDING"));

        long requestId = latestIncomingRequestId(bob.token());
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bob.token())))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/search")
                .header("Authorization", bearer(alice.token()))
                .param("keyword", "discover_bob"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].relationStatus").value("FRIEND"));
    }

    @Test
    void groupSearchReflectsJoinedPendingAndDisbandedStates() throws Exception {
        RegisteredUser owner = register("discover_group_owner", "Discover Group Owner", "discover_group_owner@example.com");
        RegisteredUser member = register("discover_group_member", "Discover Group Member", "discover_group_member@example.com");
        RegisteredUser applicant = register("discover_group_applicant", "Discover Group Applicant", "discover_group_applicant@example.com");
        RegisteredUser decoyOwner = register("discover_group_decoy", "Decoy Owner", "discover_group_decoy@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Discovery Search Group",
                    "groupAvatar", "",
                    "notice", "欢迎大家",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(decoyOwner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Quiet Club",
                    "groupAvatar", "",
                    "notice", "Discovery Search hidden in notice only",
                    "memberIds", List.of()))))
            .andExpect(status().isOk());

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();

        mockMvc.perform(get("/api/groups/search")
                .header("Authorization", bearer(member.token()))
                .param("keyword", "Discovery Search"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(groupId))
            .andExpect(jsonPath("$.data[0].relationStatus").value("JOINED"))
            .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(get("/api/groups/search")
                .header("Authorization", bearer(applicant.token()))
                .param("keyword", "Discovery Search"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].relationStatus").value("NONE"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(applicant.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "我想加入这个群"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PENDING"));

        mockMvc.perform(get("/api/groups/join-requests/outgoing")
                .header("Authorization", bearer(applicant.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].groupId").value(groupId))
            .andExpect(jsonPath("$.data[0].status").value("PENDING"));

        mockMvc.perform(get("/api/groups/search")
                .header("Authorization", bearer(applicant.token()))
                .param("keyword", "Discovery Search"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].relationStatus").value("PENDING"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests/cancel", groupId)
                .header("Authorization", bearer(applicant.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"));

        mockMvc.perform(get("/api/groups/search")
                .header("Authorization", bearer(applicant.token()))
                .param("keyword", "Discovery Search"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].relationStatus").value("NONE"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(applicant.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "我重新申请一下"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PENDING"));

        mockMvc.perform(post("/api/groups/{groupId}/disband", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("DISBANDED"));

        mockMvc.perform(get("/api/groups/search")
                .header("Authorization", bearer(applicant.token()))
                .param("keyword", "Discovery Search"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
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

    private void assertUserMissing(JsonNode rows, String username) {
        for (JsonNode row : rows) {
            if (username.equals(row.path("username").asText())) {
                throw new AssertionError("Did not expect user " + username + " in search results");
            }
        }
    }

    private void assertUserRelation(JsonNode rows, String username, String relationStatus) {
        for (JsonNode row : rows) {
            if (username.equals(row.path("username").asText())) {
                if (!relationStatus.equals(row.path("relationStatus").asText())) {
                    throw new AssertionError("Expected relation status " + relationStatus + " for " + username);
                }
                return;
            }
        }
        throw new AssertionError("Expected user " + username + " in search results");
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
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record RegisteredUser(Long userId, String token) {
    }
}
