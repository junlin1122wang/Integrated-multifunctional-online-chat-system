package com.chat.im.social;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.nullValue;

import com.chat.im.wallet.RedPacketOrder;
import com.chat.im.wallet.RedPacketOrderRepository;
import com.chat.im.wallet.TransferOrder;
import com.chat.im.wallet.TransferOrderRepository;
import com.chat.im.wallet.WalletService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.HashMap;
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
class FriendConversationMessageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WalletService walletService;

    @Autowired
    private TransferOrderRepository transferOrderRepository;

    @Autowired
    private RedPacketOrderRepository redPacketOrderRepository;

    @Test
    void friendRequestAcceptanceAndPrivateMessageRecallFlow() throws Exception {
        String aliceToken = register("alice", "Alice", "alice@example.com");
        String bobToken = register("bob", "Bob", "bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "bob",
                    "verifyMessage", "hi bob"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        MvcResult requestResult = mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].fromUsername").value("alice"))
            .andReturn();

        Long requestId = objectMapper.readTree(requestResult.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("id")
            .asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        MvcResult conversations = mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].type").value("PRIVATE"))
            .andExpect(jsonPath("$.data[0].title").value("Bob"))
            .andReturn();

        JsonNode conversationNode = objectMapper.readTree(conversations.getResponse().getContentAsString())
            .path("data")
            .path(0);
        Long conversationId = conversationNode.path("id").asLong();

        MvcResult messageResult = mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "hello bob",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("hello bob"))
            .andExpect(jsonPath("$.data.sender.username").value("alice"))
            .andExpect(jsonPath("$.data.deliveryStatus").value("DELIVERED"))
            .andExpect(jsonPath("$.data.deliveredAt").isNotEmpty())
            .andReturn();

        Long messageId = objectMapper.readTree(messageResult.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(post("/api/conversations/{conversationId}/read", conversationId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/messages/{messageId}/recall", messageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.recalled").value(true));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].recalled").value(true))
            .andExpect(jsonPath("$.data[0].content").value("This message was recalled."))
            .andExpect(jsonPath("$.data[0].deliveryStatus").value("READ"))
            .andExpect(jsonPath("$.data[0].readAt").isNotEmpty());
    }

    @Test
    void privateConversationSupportsDeleteMessageAndClearHistory() throws Exception {
        String aliceToken = register("delete_alice", "Delete Alice", "delete_alice@example.com");
        String bobToken = register("delete_bob", "Delete Bob", "delete_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "delete_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        MvcResult requestResult = mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn();

        Long requestId = objectMapper.readTree(requestResult.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("id")
            .asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        MvcResult conversations = mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn();
        Long conversationId = objectMapper.readTree(conversations.getResponse().getContentAsString())
            .path("data")
            .path(0)
            .path("id")
            .asLong();

        Long messageId = objectMapper.readTree(mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "delete me",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asLong();

        mockMvc.perform(delete("/api/messages/{messageId}", messageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deleted").value(true));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "one",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(bobToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "two",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deletedCount").value(2));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void deletingLatestVisibleMessageUpdatesConversationPreviewForCurrentUser() throws Exception {
        String aliceToken = register("preview_alice", "Preview Alice", "preview_alice@example.com");
        String bobToken = register("preview_bob", "Preview Bob", "preview_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "preview_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        Long conversationId = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "first preview",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk());

        Long latestMessageId = objectMapper.readTree(mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "latest preview",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(delete("/api/messages/{messageId}", latestMessageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("first preview"));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("latest preview"));
    }

    @Test
    void recallingLatestMessageUpdatesConversationPreviewForBothMembers() throws Exception {
        String aliceToken = register("recall_preview_alice", "Recall Preview Alice", "recall_preview_alice@example.com");
        String bobToken = register("recall_preview_bob", "Recall Preview Bob", "recall_preview_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "recall_preview_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        Long conversationId = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "first message",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk());

        Long latestMessageId = objectMapper.readTree(mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "recall me",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/messages/{messageId}/recall", latestMessageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.recalled").value(true));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("This message was recalled."));

        mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].lastMessagePreview").value("This message was recalled."));
    }

    @Test
    void forwardedMessageCanBeRecalledAndDeleted() throws Exception {
        String aliceToken = register("forward_alice", "Forward Alice", "forward_alice@example.com");
        String bobToken = register("forward_bob", "Forward Bob", "forward_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "forward_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        Long conversationId = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "source message",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk());

        Map<String, Object> forwardedPayload = new HashMap<>();
        forwardedPayload.put("conversationId", conversationId);
        forwardedPayload.put("contentType", "TEXT");
        forwardedPayload.put("content", "source message");
        forwardedPayload.put("atUserIds", java.util.List.of());

        Long forwardedMessageId = objectMapper.readTree(mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(forwardedPayload)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(post("/api/messages/{messageId}/recall", forwardedMessageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.recalled").value(true));

        mockMvc.perform(delete("/api/messages/{messageId}", forwardedMessageId)
                .param("conversationId", String.valueOf(conversationId))
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deleted").value(true));
    }

    @Test
    void privateConversationDraftCanBeSavedListedAndClearedAfterSendingMessage() throws Exception {
        String aliceToken = register("draft_private_alice", "Draft Private Alice", "draft_private_alice@example.com");
        String bobToken = register("draft_private_bob", "Draft Private Bob", "draft_private_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "draft_private_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        Long conversationId = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(put("/api/conversations/{conversationId}/draft", conversationId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("content", "这是一条会话草稿"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.conversationId").value(conversationId))
            .andExpect(jsonPath("$.data.content").value("这是一条会话草稿"))
            .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

        mockMvc.perform(get("/api/conversations/{conversationId}/draft", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("这是一条会话草稿"));

        mockMvc.perform(get("/api/conversations/drafts")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].conversationId").value(conversationId))
            .andExpect(jsonPath("$.data[0].content").value("这是一条会话草稿"));

        mockMvc.perform(post("/api/messages")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "contentType", "TEXT",
                    "content", "正式发送出去的消息",
                    "atUserIds", java.util.List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("正式发送出去的消息"));

        mockMvc.perform(get("/api/conversations/{conversationId}/draft", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(get("/api/conversations/drafts")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void privateWalletTransferAndRedPacketLeaveClaimableSystemRecords() throws Exception {
        String aliceToken = register("wallet_private_alice", "Wallet Private Alice", "wallet_private_alice@example.com");
        String bobToken = register("wallet_private_bob", "Wallet Private Bob", "wallet_private_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "wallet_private_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        JsonNode conversationNode = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0);
        Long conversationId = conversationNode.path("id").asLong();
        Long recipientUserId = conversationNode.path("privatePeerUserId").asLong();

        MvcResult transferResult = mockMvc.perform(post("/api/wallet/transfers")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "recipientUserId", recipientUserId,
                    "amount", 5200,
                    "remark", "午饭AA"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PENDING_CLAIM"))
            .andExpect(jsonPath("$.data.messageId").isNotEmpty())
            .andReturn();

        long transferOrderId = objectMapper.readTree(transferResult.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].systemMeta.kind").value("wallet_transfer"))
            .andExpect(jsonPath("$.data[0].systemMeta.orderStatus").value("PENDING_CLAIM"))
            .andExpect(jsonPath("$.data[0].systemMeta.amount").value(5200))
            .andExpect(jsonPath("$.data[0].systemMeta.claimHint").value("请在 5 分钟内领取"));

        mockMvc.perform(post("/api/wallet/transfers/{transferId}/claim", transferOrderId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CLAIMED"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].systemMeta.kind").value("wallet_transfer"))
            .andExpect(jsonPath("$.data[0].systemMeta.orderStatus").value("CLAIMED"))
            .andExpect(jsonPath("$.data[0].systemMeta.claimHint").value(nullValue()));

        MvcResult redPacketResult = mockMvc.perform(post("/api/wallet/red-packets")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "totalAmount", 8800,
                    "totalCount", 1,
                    "distributionType", "FIXED"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.scope").value("PRIVATE"))
            .andExpect(jsonPath("$.data.status").value("PENDING_CLAIM"))
            .andReturn();

        long redPacketOrderId = objectMapper.readTree(redPacketResult.getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[1].systemMeta.kind").value("wallet_red_packet"))
            .andExpect(jsonPath("$.data[1].systemMeta.orderStatus").value("PENDING_CLAIM"))
            .andExpect(jsonPath("$.data[1].systemMeta.totalAmount").value(8800))
            .andExpect(jsonPath("$.data[1].systemMeta.claimHint").value("待领取"));

        mockMvc.perform(post("/api/wallet/red-packets/{redPacketId}/claim", redPacketOrderId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CLAIMED"))
            .andExpect(jsonPath("$.data.claims[0].nickname").value("Wallet Private Bob"));

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[1].systemMeta.kind").value("wallet_red_packet"))
            .andExpect(jsonPath("$.data[1].systemMeta.orderStatus").value("CLAIMED"))
            .andExpect(jsonPath("$.data[1].systemMeta.claimHint").value(nullValue()));
    }

    @Test
    void expiredPrivateTransferAndRedPacketAreRefundedBackToSender() throws Exception {
        String aliceToken = register("wallet_refund_alice", "Wallet Refund Alice", "wallet_refund_alice@example.com");
        String bobToken = register("wallet_refund_bob", "Wallet Refund Bob", "wallet_refund_bob@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "wallet_refund_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        JsonNode conversationNode = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0);
        Long conversationId = conversationNode.path("id").asLong();
        Long recipientUserId = conversationNode.path("privatePeerUserId").asLong();

        long transferOrderId = objectMapper.readTree(mockMvc.perform(post("/api/wallet/transfers")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "recipientUserId", recipientUserId,
                    "amount", 3600,
                    "remark", "待退回转账"))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        TransferOrder transferOrder = transferOrderRepository.findById(transferOrderId)
            .orElseThrow(() -> new AssertionError("Transfer order should exist"));
        transferOrder.setExpiresAt(LocalDateTime.now().minusMinutes(6));
        transferOrderRepository.save(transferOrder);

        long redPacketOrderId = objectMapper.readTree(mockMvc.perform(post("/api/wallet/red-packets")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "totalAmount", 4200,
                    "totalCount", 1,
                    "distributionType", "FIXED"))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        RedPacketOrder redPacketOrder = redPacketOrderRepository.findById(redPacketOrderId)
            .orElseThrow(() -> new AssertionError("Red packet order should exist"));
        redPacketOrder.setExpiresAt(LocalDateTime.now().minusMinutes(6));
        redPacketOrderRepository.save(redPacketOrder);

        walletService.processExpiredOrders();

        mockMvc.perform(get("/api/messages/conversations/{conversationId}", conversationId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].systemMeta.kind").value("wallet_transfer"))
            .andExpect(jsonPath("$.data[0].systemMeta.orderStatus").value("REFUNDED"))
            .andExpect(jsonPath("$.data[0].systemMeta.claimHint").value(nullValue()))
            .andExpect(jsonPath("$.data[1].systemMeta.kind").value("wallet_red_packet"))
            .andExpect(jsonPath("$.data[1].systemMeta.orderStatus").value("REFUNDED"))
            .andExpect(jsonPath("$.data[1].systemMeta.claimHint").value(nullValue()));

        mockMvc.perform(get("/api/wallet/me")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanceAmount").value(100000));
    }

    @Test
    void redPacketDetailRequiresConversationMembership() throws Exception {
        String aliceToken = register("wallet_detail_alice", "Wallet Detail Alice", "wallet_detail_alice@example.com");
        String bobToken = register("wallet_detail_bob", "Wallet Detail Bob", "wallet_detail_bob@example.com");
        String charlieToken = register("wallet_detail_charlie", "Wallet Detail Charlie", "wallet_detail_charlie@example.com");

        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", "wallet_detail_bob",
                    "verifyMessage", "hi"))))
            .andExpect(status().isOk());

        Long requestId = objectMapper.readTree(mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        long conversationId = objectMapper.readTree(mockMvc.perform(get("/api/conversations")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path(0).path("id").asLong();

        long redPacketOrderId = objectMapper.readTree(mockMvc.perform(post("/api/wallet/red-packets")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "conversationId", conversationId,
                    "totalAmount", 6600,
                    "totalCount", 1,
                    "distributionType", "FIXED"))))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString()).path("data").path("id").asLong();

        mockMvc.perform(get("/api/wallet/red-packets/{redPacketId}", redPacketOrderId)
                .header("Authorization", bearer(charlieToken)))
            .andExpect(status().isForbidden());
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
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
