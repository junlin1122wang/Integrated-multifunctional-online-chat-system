package com.chat.im.chatgroup;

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
class GroupGovernanceLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void joinRequestsCanBeApprovedRejectedAndResubmitted() throws Exception {
        RegisteredUser owner = register("governance_owner", "Governance Owner", "governance_owner@example.com");
        RegisteredUser manager = register("governance_manager", "Governance Manager", "governance_manager@example.com");
        RegisteredUser applicant = register("governance_applicant", "Governance Applicant", "governance_applicant@example.com");
        RegisteredUser rejectedUser = register("governance_rejected", "Governance Rejected", "governance_rejected@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Governance Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(manager.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long conversationId = groupData.path("conversationId").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/members/{userId}/role", groupId, manager.userId())
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role", "ADMIN"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.userId == " + manager.userId() + ")].role").value("ADMIN"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(applicant.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "请让我加入"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PENDING"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(applicant.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "再次申请"))))
            .andExpect(status().isBadRequest());

        MvcResult incomingResult = mockMvc.perform(get("/api/groups/join-requests/incoming")
                .header("Authorization", bearer(manager.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].groupId").value(groupId))
            .andExpect(jsonPath("$.data[0].applicantUsername").value("governance_applicant"))
            .andReturn();

        long applicantRequestId = objectMapper.readTree(incomingResult.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("id")
            .asLong();

        mockMvc.perform(post("/api/groups/join-requests/{requestId}/approve", applicantRequestId)
                .header("Authorization", bearer(manager.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("APPROVED"));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(applicant.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "大家好，我进群了",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("大家好，我进群了"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.systemMeta.kind == 'group_join_approved')]").isNotEmpty());

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(rejectedUser.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "我也想加入"))))
            .andExpect(status().isOk());

        MvcResult groupRequests = mockMvc.perform(get("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(manager.token())))
            .andExpect(status().isOk())
            .andReturn();

        long rejectedRequestId = findRequestIdByApplicantUsername(
            groupRequests.getResponse().getContentAsString(),
            "governance_rejected"
        );

        mockMvc.perform(post("/api/groups/join-requests/{requestId}/reject", rejectedRequestId)
                .header("Authorization", bearer(manager.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("REJECTED"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(rejectedUser.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "我重新申请一次"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    void ownerCanTransferAndDisbandWhileAdminsRemainLimited() throws Exception {
        RegisteredUser owner = register("governance_owner_two", "Governance Owner Two", "governance_owner_two@example.com");
        RegisteredUser firstAdmin = register("governance_admin_one", "Governance Admin One", "governance_admin_one@example.com");
        RegisteredUser secondAdmin = register("governance_admin_two", "Governance Admin Two", "governance_admin_two@example.com");
        RegisteredUser member = register("governance_member", "Governance Member", "governance_member@example.com");
        RegisteredUser outsider = register("governance_outsider", "Governance Outsider", "governance_outsider@example.com");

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

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long conversationId = groupData.path("conversationId").asLong();

        promoteToAdmin(groupId, firstAdmin.userId(), owner.token());
        promoteToAdmin(groupId, secondAdmin.userId(), owner.token());

        mockMvc.perform(post("/api/groups/{groupId}/kick", groupId)
                .header("Authorization", bearer(firstAdmin.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userId", secondAdmin.userId()))))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/groups/{groupId}/members/{userId}/role", groupId, member.userId())
                .header("Authorization", bearer(firstAdmin.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role", "ADMIN"))))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/groups/{groupId}/transfer-owner", groupId)
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("targetUserId", firstAdmin.userId()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.ownerId").value(firstAdmin.userId()));

        mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.userId == " + owner.userId() + ")].role").value("MEMBER"))
            .andExpect(jsonPath("$.data[?(@.userId == " + firstAdmin.userId() + ")].role").value("OWNER"));

        mockMvc.perform(post("/api/groups/{groupId}/disband", groupId)
                .header("Authorization", bearer(firstAdmin.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("DISBANDED"));

        mockMvc.perform(post("/api/groups/{groupId}/join-requests", groupId)
                .header("Authorization", bearer(outsider.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("verifyMessage", "还能加入吗"))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "解散后还能发吗",
                    "atUserIds", List.of()))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/groups/{groupId}/invite", groupId)
                .header("Authorization", bearer(firstAdmin.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userId", outsider.userId()))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/groups/{groupId}/check-ins", groupId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/groups/{groupId}/polls", groupId)
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "question", "解散后还能投票吗？",
                    "options", List.of("能", "不能"),
                    "multipleChoice", false))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.systemMeta.kind == 'group_owner_transferred')]").isNotEmpty())
            .andExpect(jsonPath("$.data[?(@.systemMeta.kind == 'group_disbanded')]").isNotEmpty());
    }

    private void promoteToAdmin(long groupId, long userId, String token) throws Exception {
        mockMvc.perform(patch("/api/groups/{groupId}/members/{userId}/role", groupId, userId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role", "ADMIN"))))
            .andExpect(status().isOk());
    }

    private long findRequestIdByApplicantUsername(String responseBody, String username) throws Exception {
        for (JsonNode node : objectMapper.readTree(responseBody).path("data")) {
            if (username.equals(node.path("applicantUsername").asText())) {
                return node.path("id").asLong();
            }
        }
        throw new IllegalStateException("Request for applicant " + username + " not found");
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
