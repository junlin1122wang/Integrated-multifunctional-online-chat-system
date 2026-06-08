package com.chat.im.wallet;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class WalletDtos {

    private WalletDtos() {
    }

    public record WalletLedgerResponse(
        Long id,
        String type,
        Long amount,
        String direction,
        String status,
        String relatedOrderType,
        Long relatedOrderId,
        Long balanceAfter,
        String remark,
        LocalDateTime createdAt
    ) {
    }

    public record WalletProfileResponse(
        Long userId,
        Long balanceAmount,
        List<WalletLedgerResponse> recentLedgers
    ) {
    }

    public record WalletActionRequest(
        @NotNull(message = "Amount is required")
        @Min(value = 1, message = "Amount must be greater than 0")
        @Max(value = 2_000_000, message = "Amount exceeds limit")
        Long amount
    ) {
    }

    public record CreateTransferRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotNull(message = "Recipient user is required")
        Long recipientUserId,
        @NotNull(message = "Amount is required")
        @Min(value = 1, message = "Amount must be greater than 0")
        @Max(value = 200_000, message = "Transfer amount exceeds limit")
        Long amount,
        @Size(max = 255, message = "Remark is too long")
        String remark
    ) {
    }

    public record CreateRedPacketRequest(
        @NotNull(message = "Conversation is required")
        Long conversationId,
        @NotNull(message = "Total amount is required")
        @Min(value = 1, message = "Amount must be greater than 0")
        @Max(value = 500_000, message = "Red packet amount exceeds limit")
        Long totalAmount,
        @NotNull(message = "Total count is required")
        @Min(value = 1, message = "Count must be at least 1")
        @Max(value = 100, message = "Count must be at most 100")
        Integer totalCount,
        String distributionType
    ) {
    }

    public record TransferResponse(
        Long id,
        Long conversationId,
        Long amount,
        String status,
        LocalDateTime expiresAt,
        Long messageId,
        String remark
    ) {
    }

    public record RedPacketClaimRow(
        Long userId,
        String nickname,
        Long amount,
        LocalDateTime claimedAt,
        boolean king
    ) {
    }

    public record RedPacketResponse(
        Long id,
        Long conversationId,
        String scope,
        String distributionType,
        Long totalAmount,
        Integer totalCount,
        Integer claimedCount,
        Long remainingAmount,
        String status,
        LocalDateTime expiresAt,
        Long messageId
    ) {
    }

    public record RedPacketDetailResponse(
        Long id,
        Long conversationId,
        String scope,
        String distributionType,
        Long totalAmount,
        Integer totalCount,
        Integer claimedCount,
        Long remainingAmount,
        String status,
        LocalDateTime expiresAt,
        LocalDateTime finishedAt,
        LocalDateTime refundAt,
        Long messageId,
        Long kingUserId,
        String kingNickname,
        List<RedPacketClaimRow> claims
    ) {
    }
}
