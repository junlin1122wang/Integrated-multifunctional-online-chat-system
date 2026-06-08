package com.chat.im.debug;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.chat.im.user.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DiscoveryGovernanceDebugTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Test
    void printUserSearchResponse() throws Exception {
        RegisteredUser alice = register("debug_discover_alice", "Debug Discover Alice", "debug_discover_alice@example.com");
        register("debug_discover_bob", "Debug Discover Bob", "debug_discover_bob@example.com");
        RegisteredUser disabled = register("debug_discover_disabled", "Debug Discover Disabled", "debug_discover_disabled@example.com");
        String adminToken = loginAsAdmin();

        mockMvc.perform(post("/api/admin/users/{userId}/disable", disabled.userId())
                .header("Authorization", bearer(adminToken)))
            .andExpect(status().isOk());

        System.out.println("DISABLED_USER_STATUS=" + userRepository.findById(disabled.userId()).orElseThrow().getStatus());

        MvcResult result = mockMvc.perform(get("/api/users/search")
                .header("Authorization", bearer(alice.token()))
                .param("keyword", "debug_discover_"))
            .andExpect(status().isOk())
            .andReturn();

        System.out.println("USER_SEARCH_RESPONSE=" + result.getResponse().getContentAsString());
    }

    @Test
    void printMemberRoleResponses() throws Exception {
        RegisteredUser owner = register("debug_governance_owner", "Debug Governance Owner", "debug_governance_owner@example.com");
        RegisteredUser firstAdmin = register("debug_governance_admin_one", "Debug Governance Admin One", "debug_governance_admin_one@example.com");
        RegisteredUser secondAdmin = register("debug_governance_admin_two", "Debug Governance Admin Two", "debug_governance_admin_two@example.com");
        RegisteredUser member = register("debug_governance_member", "Debug Governance Member", "debug_governance_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Lifecycle Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(firstAdmin.userId(), secondAdmin.userId(), member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        long groupId = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/members/{userId}/role", groupId, firstAdmin.userId())
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role", "ADMIN"))))
            .andExpect(status().isOk());
        mockMvc.perform(patch("/api/groups/{groupId}/members/{userId}/role", groupId, secondAdmin.userId())
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role", "ADMIN"))))
            .andExpect(status().isOk());

        MvcResult promoteResult = mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andReturn();

        System.out.println("PROMOTED_MEMBERS_RESPONSE=" + promoteResult.getResponse().getContentAsString());

        mockMvc.perform(post("/api/groups/{groupId}/transfer-owner", groupId)
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("targetUserId", firstAdmin.userId()))))
            .andExpect(status().isOk());

        MvcResult membersResult = mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andReturn();

        System.out.println("TRANSFERRED_MEMBERS_RESPONSE=" + membersResult.getResponse().getContentAsString());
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

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record RegisteredUser(Long userId, String token) {
    }
}
