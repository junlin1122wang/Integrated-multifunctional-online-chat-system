package com.chat.im.chatgroup;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
class GroupModerationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void kickedGroupMemberCannotSendMessages() throws Exception {
        RegisteredUser owner = register("group_owner_case", "Group Owner", "group_owner_case@example.com");
        RegisteredUser bob = register("group_kick_bob", "Kick Bob", "group_kick_bob@example.com");
        RegisteredUser carol = register("group_stay_carol", "Stay Carol", "group_stay_carol@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Project Group",
                    "groupAvatar", "",
                    "notice", "initial notice",
                    "memberIds", List.of(bob.userId(), carol.userId())))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groupName").value("Project Group"))
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long conversationId = groupData.path("conversationId").asLong();

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].groupId").value(groupId));

        mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(3));

        mockMvc.perform(post("/api/groups/{groupId}/kick", groupId)
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userId", bob.userId()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(bob.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "I should be removed",
                    "atUserIds", List.of()))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(carol.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "I am still here",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("I am still here"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].content").value("I am still here"));
    }

    @Test
    void groupMembersCanCreateAndVoteInPoll() throws Exception {
        RegisteredUser owner = register("group_poll_owner", "Poll Owner", "group_poll_owner@example.com");
        RegisteredUser member = register("group_poll_member", "Poll Member", "group_poll_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Poll Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        long groupId = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data").path("id").asLong();

        MvcResult pollResult = mockMvc.perform(post("/api/groups/{groupId}/polls", groupId)
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "question", "午饭吃什么？",
                    "options", List.of("米饭", "面条", "饺子"),
                    "multipleChoice", false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.question").value("午饭吃什么？"))
            .andExpect(jsonPath("$.data.options.length()").value(3))
            .andReturn();

        JsonNode options = objectMapper.readTree(pollResult.getResponse().getContentAsString()).path("data").path("options");
        long firstOptionId = options.path(0).path("id").asLong();

        mockMvc.perform(post("/api/groups/{groupId}/polls/{pollId}/vote", groupId, objectMapper.readTree(pollResult.getResponse().getContentAsString()).path("data").path("id").asLong())
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "optionIds", List.of(firstOptionId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalVotes").value(1))
            .andExpect(jsonPath("$.data.votedByCurrentUser").value(true))
            .andExpect(jsonPath("$.data.myOptionIds[0]").value(firstOptionId));

        mockMvc.perform(get("/api/groups/{groupId}/polls", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].question").value("午饭吃什么？"))
            .andExpect(jsonPath("$.data[0].options[0].voteCount").value(1));
    }

    @Test
    void groupMessagesUseUpdatedGroupNicknameAsSenderName() throws Exception {
        RegisteredUser owner = register("group_nickname_owner", "Owner Name", "group_nickname_owner@example.com");
        RegisteredUser member = register("group_nickname_member", "Member Name", "group_nickname_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Nickname Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long conversationId = groupData.path("conversationId").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/members/nickname", groupId)
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "userId", member.userId(),
                    "groupNickname", "群里新昵称"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[1].groupNickname").value("群里新昵称"));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "大家好",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sender.nickname").value("群里新昵称"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].sender.nickname").value("群里新昵称"))
            .andExpect(jsonPath("$.data[0].content").value("大家好"));
    }

    @Test
    void deletingLatestVisibleGroupMessageUpdatesConversationPreviewOnlyForCurrentUser() throws Exception {
        RegisteredUser owner = register("group_preview_owner", "Preview Owner", "group_preview_owner@example.com");
        RegisteredUser member = register("group_preview_member", "Preview Member", "group_preview_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Preview Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        long conversationId = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data").path("conversationId").asLong();

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "group first preview",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk());

        long latestMessageId = objectMapper.readTree(mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "group latest preview",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(delete("/api/messages/{messageId}", latestMessageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deleted").value(true));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("group first preview"));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("group latest preview"));
    }

    @Test
    void recallingLatestGroupMessageUpdatesConversationPreviewForAllMembers() throws Exception {
        RegisteredUser owner = register("group_recall_owner", "Recall Owner", "group_recall_owner@example.com");
        RegisteredUser member = register("group_recall_member", "Recall Member", "group_recall_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Recall Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        long conversationId = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data").path("conversationId").asLong();

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "group first recall preview",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk());

        long latestMessageId = objectMapper.readTree(mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "group recall me",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/messages/{messageId}/recall", latestMessageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.recalled").value(true));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("This message was recalled."));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("This message was recalled."));
    }

    @Test
    void groupManagersCanMarkAndClearEssenceMessages() throws Exception {
        RegisteredUser owner = register("group_essence_owner", "Essence Owner", "group_essence_owner@example.com");
        RegisteredUser member = register("group_essence_member", "Essence Member", "group_essence_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Essence Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long conversationId = groupData.path("conversationId").asLong();

        MvcResult messageResult = mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "这条消息值得收录",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("这条消息值得收录"))
            .andReturn();

        long messageId = objectMapper.readTree(messageResult.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/groups/{groupId}/essences/{messageId}", groupId, messageId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.messageId").value(messageId))
            .andExpect(jsonPath("$.data.content").value("这条消息值得收录"))
            .andExpect(jsonPath("$.data.essenceSetBy.nickname").value("Essence Owner"));

        mockMvc.perform(get("/api/groups/{groupId}/essences", groupId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].messageId").value(messageId))
            .andExpect(jsonPath("$.data[0].content").value("这条消息值得收录"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].essenceMeta.setByNickname").value("Essence Owner"));

        mockMvc.perform(delete("/api/groups/{groupId}/essences/{messageId}", groupId, messageId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/groups/{groupId}/essences", groupId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].essenceMeta").doesNotExist());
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
