package com.chat.im.chatgroup;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.chat.im.wallet.RedPacketOrder;
import com.chat.im.wallet.RedPacketOrderRepository;
import com.chat.im.wallet.WalletService;
import com.chat.im.conversation.ConversationMember;
import com.chat.im.conversation.ConversationMemberRepository;
import com.chat.im.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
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
class GroupNoticeMuteIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ConversationMemberRepository conversationMemberRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RedPacketOrderRepository redPacketOrderRepository;

    @Autowired
    private WalletService walletService;

    @Test
    void ownerCanUpdateNoticeAndMuteMember() throws Exception {
        RegisteredUser owner = register("group_notice_owner", "Notice Owner", "group_notice_owner@example.com");
        RegisteredUser member = register("group_notice_member", "Notice Member", "group_notice_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Notice Group",
                    "groupAvatar", "",
                    "notice", "Initial notice",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long groupId = groupData.path("id").asLong();
        long conversationId = groupData.path("conversationId").asLong();

        mockMvc.perform(patch("/api/groups/{groupId}/notice", groupId)
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("notice", "Updated notice"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.notice").value("Updated notice"));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].notice").value("Updated notice"));

        mockMvc.perform(get("/api/groups/{groupId}", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(groupId))
            .andExpect(jsonPath("$.data.notice").value("Updated notice"));

        mockMvc.perform(post("/api/groups/{groupId}/mute", groupId)
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "userId", member.userId(),
                    "muteMinutes", 5))))
            .andExpect(status().isOk());

        MvcResult membersResult = mockMvc.perform(get("/api/groups/{groupId}/members", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode members = objectMapper.readTree(membersResult.getResponse().getContentAsString()).path("data");
        JsonNode targetMember = null;
        for (JsonNode groupMember : members) {
            if (groupMember.path("userId").asLong() == member.userId()) {
                targetMember = groupMember;
                break;
            }
        }
        Assertions.assertNotNull(targetMember, "Muted member should be present in group member list");
        Assertions.assertFalse(targetMember.path("muteEndTime").asText().isBlank(), "Muted member should have muteEndTime");

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "blocked by mute",
                    "atUserIds", List.of()))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("You are muted in this group"));
    }

    @Test
    void markReadPersistsLastReadMessageIdForGroupConversation() throws Exception {
        RegisteredUser owner = register("group_read_owner", "Read Owner", "group_read_owner@example.com");
        RegisteredUser member = register("group_read_member", "Read Member", "group_read_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Read Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long conversationId = groupData.path("conversationId").asLong();

        MvcResult sendResult = mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(member.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "hello owner",
                    "atUserIds", List.of()))))
            .andExpect(status().isOk())
            .andReturn();

        long messageId = objectMapper.readTree(sendResult.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(post("/api/conversations/{conversationId}/read", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        ConversationMember memberRecord = conversationMemberRepository.findByConversationIdAndUser(
                conversationId,
                userRepository.findById(owner.userId()).orElseThrow(() -> new AssertionError("Owner should exist")))
            .orElseThrow(() -> new AssertionError("Conversation member should exist"));

        Assertions.assertEquals(messageId, memberRecord.getLastReadMessageId());
    }

    @Test
    void groupMemberCanCheckInOncePerDay() throws Exception {
        RegisteredUser owner = register("group_checkin_owner", "Check Owner", "group_checkin_owner@example.com");
        RegisteredUser member = register("group_checkin_member", "Check Member", "group_checkin_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Check Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        long groupId = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/groups/{groupId}/check-ins", groupId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groupId").value(groupId))
            .andExpect(jsonPath("$.data.checkedInToday").value(true))
            .andExpect(jsonPath("$.data.streakDays").value(1))
            .andExpect(jsonPath("$.data.todayCount").value(1))
            .andExpect(jsonPath("$.data.todayMembers[0].userId").value(member.userId()));

        mockMvc.perform(get("/api/groups/{groupId}/check-ins/today", groupId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.todayCount").value(1))
            .andExpect(jsonPath("$.data.todayMembers[0].username").value("group_checkin_member"));

        mockMvc.perform(post("/api/groups/{groupId}/check-ins", groupId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Already checked in today"));
    }

    @Test
    void groupRandomRedPacketSupportsMultipleClaimsAndSelectsKing() throws Exception {
        RegisteredUser owner = register("group_red_owner", "Group Red Owner", "group_red_owner@example.com");
        RegisteredUser memberA = register("group_red_member_a", "Group Red A", "group_red_a@example.com");
        RegisteredUser memberB = register("group_red_member_b", "Group Red B", "group_red_b@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Red Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(memberA.userId(), memberB.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long conversationId = groupData.path("conversationId").asLong();

        long redPacketId = objectMapper.readTree(mockMvc.perform(post("/api/wallet/red-packets")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "totalAmount", 900,
                    "totalCount", 2,
                    "distributionType", "RANDOM"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.scope").value("GROUP"))
            .andExpect(jsonPath("$.data.distributionType").value("RANDOM"))
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketId)
                .header("Authorization", bearer(memberA.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claimedCount").value(1))
            .andExpect(jsonPath("$.data.status").value("PARTIAL"));

        mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketId)
                .header("Authorization", bearer(memberB.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claimedCount").value(2))
            .andExpect(jsonPath("$.data.status").value("CLAIMED"));

        MvcResult detailResult = mockMvc.perform(get("/api/wallet/red-packets/{redPacketId}", redPacketId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claims.length()").value(2))
            .andExpect(jsonPath("$.data.kingNickname").isNotEmpty())
            .andReturn();

        JsonNode claims = objectMapper.readTree(detailResult.getResponse().getContentAsString()).path("data").path("claims");
        long totalClaimedAmount = 0L;
        int kingCount = 0;
        for (JsonNode claim : claims) {
            totalClaimedAmount += claim.path("amount").asLong();
            if (claim.path("king").asBoolean(false)) {
                kingCount += 1;
            }
        }
        Assertions.assertEquals(900L, totalClaimedAmount, "Claimed amounts should add up to the full red packet amount");
        Assertions.assertEquals(1, kingCount, "Exactly one king should be selected");

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].systemMeta.kind").value("wallet_red_packet"))
            .andExpect(jsonPath("$.data[0].systemMeta.orderStatus").value("CLAIMED"))
            .andExpect(jsonPath("$.data[0].systemMeta.kingNickname").isNotEmpty());
    }

    @Test
    void groupSenderCanClaimOwnRedPacketAndKingStaysHiddenUntilAllClaimsFinish() throws Exception {
        RegisteredUser owner = register("group_self_red_owner", "Group Self Red Owner", "group_self_red_owner@example.com");
        RegisteredUser memberA = register("group_self_red_member_a", "Group Self Red A", "group_self_red_a@example.com");
        RegisteredUser memberB = register("group_self_red_member_b", "Group Self Red B", "group_self_red_b@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Self Claim Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(memberA.userId(), memberB.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long conversationId = groupData.path("conversationId").asLong();

        long redPacketId = objectMapper.readTree(mockMvc.perform(post("/api/wallet/red-packets")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "totalAmount", 1200,
                    "totalCount", 3,
                    "distributionType", "RANDOM"))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        MvcResult ownerClaimResult = mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claimedCount").value(1))
            .andExpect(jsonPath("$.data.status").value("PARTIAL"))
            .andReturn();

        JsonNode ownerClaimData = objectMapper.readTree(ownerClaimResult.getResponse().getContentAsString()).path("data");
        Assertions.assertTrue(ownerClaimData.path("kingNickname").isNull(), "King should stay hidden before all claims finish");
        Assertions.assertFalse(ownerClaimData.path("claims").path(0).path("king").asBoolean(), "No claimer should be marked king before the red packet is fully claimed");

        MvcResult partialMessagesResult = mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].systemMeta.orderStatus").value("PARTIAL"))
            .andReturn();

        JsonNode partialSystemMeta = objectMapper.readTree(partialMessagesResult.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("systemMeta");
        Assertions.assertTrue(partialSystemMeta.path("kingNickname").isNull(), "Conversation message should not expose a king before all claims finish");

        mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketId)
                .header("Authorization", bearer(memberA.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claimedCount").value(2))
            .andExpect(jsonPath("$.data.status").value("PARTIAL"));

        mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketId)
                .header("Authorization", bearer(memberB.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claimedCount").value(3))
            .andExpect(jsonPath("$.data.status").value("CLAIMED"));

        MvcResult finalDetailResult = mockMvc.perform(get("/api/wallet/red-packets/{redPacketId}", redPacketId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.kingNickname").isNotEmpty())
            .andReturn();

        JsonNode finalClaims = objectMapper.readTree(finalDetailResult.getResponse().getContentAsString()).path("data").path("claims");
        int kingCount = 0;
        for (JsonNode claim : finalClaims) {
            if (claim.path("king").asBoolean(false)) {
                kingCount += 1;
            }
        }
        Assertions.assertEquals(1, kingCount, "Exactly one king should be selected after all claims finish");
    }

    @Test
    void expiredGroupRedPacketRefundsRemainingAmountBackToSender() throws Exception {
        RegisteredUser owner = register("group_refund_owner", "Group Refund Owner", "group_refund_owner@example.com");
        RegisteredUser member = register("group_refund_member", "Group Refund Member", "group_refund_member@example.com");

        MvcResult createResult = mockMvc.perform(post("/api/groups")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "groupName", "Refund Group",
                    "groupAvatar", "",
                    "notice", "",
                    "memberIds", List.of(member.userId())))))
            .andExpect(status().isOk())
            .andReturn();

        JsonNode groupData = objectMapper.readTree(createResult.getResponse().getContentAsString()).path("data");
        long conversationId = groupData.path("conversationId").asLong();

        long redPacketId = objectMapper.readTree(mockMvc.perform(post("/api/wallet/red-packets")
                .header("Authorization", bearer(owner.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "totalAmount", 1200,
                    "totalCount", 2,
                    "distributionType", "FIXED"))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketId)
                .header("Authorization", bearer(member.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.claimedCount").value(1))
            .andExpect(jsonPath("$.data.remainingAmount").value(600))
            .andExpect(jsonPath("$.data.status").value("PARTIAL"));

        RedPacketOrder order = redPacketOrderRepository.findById(redPacketId)
            .orElseThrow(() -> new AssertionError("Red packet order should exist"));
        order.setExpiresAt(LocalDateTime.now().minusMinutes(6));
        redPacketOrderRepository.save(order);

        walletService.processExpiredOrders();

        mockMvc.perform(get("/api/wallet/me")
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanceAmount").value(99400));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(owner.token())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].systemMeta.kind").value("wallet_red_packet"))
            .andExpect(jsonPath("$.data[0].systemMeta.orderStatus").value("REFUNDED"))
            .andExpect(jsonPath("$.data[0].systemMeta.claimedCount").value(1));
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
