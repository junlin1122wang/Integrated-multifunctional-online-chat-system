package com.chat.im.wallet;

import com.chat.im.chatgroup.ChatGroup;
import com.chat.im.chatgroup.GroupMemberRepository;
import com.chat.im.chatgroup.GroupService;
import com.chat.im.common.enums.ConversationType;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.conversation.Conversation;
import com.chat.im.conversation.ConversationMember;
import com.chat.im.conversation.ConversationService;
import com.chat.im.message.MessageDtos;
import com.chat.im.message.MessageService;
import com.chat.im.security.SecurityUtils;
import com.chat.im.user.User;
import com.chat.im.user.UserService;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WalletService {

    private static final long DEFAULT_BALANCE_AMOUNT = 100_000L;
    private static final long MAX_WITHDRAW_AMOUNT = 2_000_000L;
    private static final long PRIVATE_TRANSFER_LIMIT = 200_000L;
    private static final long PRIVATE_RED_PACKET_LIMIT = 200_000L;
    private static final long GROUP_RED_PACKET_LIMIT = 500_000L;
    private static final int EXPIRE_MINUTES = 5;

    private final WalletAccountRepository walletAccountRepository;
    private final WalletLedgerRepository walletLedgerRepository;
    private final TransferOrderRepository transferOrderRepository;
    private final RedPacketOrderRepository redPacketOrderRepository;
    private final RedPacketClaimRepository redPacketClaimRepository;
    private final ConversationService conversationService;
    private final UserService userService;
    private final MessageService messageService;
    private final GroupService groupService;
    private final GroupMemberRepository groupMemberRepository;

    @Transactional(readOnly = true)
    public WalletDtos.WalletProfileResponse me() {
        User currentUser = currentUser();
        return walletAccountRepository.findByUserId(currentUser.getId())
            .map(account -> toWalletProfile(account, walletLedgerRepository.findTop20ByUserIdOrderByCreatedAtDesc(currentUser.getId())))
            .orElseGet(() -> defaultWalletProfile(currentUser.getId()));
    }

    @Transactional(readOnly = true)
    public List<WalletDtos.WalletLedgerResponse> ledgers() {
        User currentUser = currentUser();
        if (walletAccountRepository.findByUserId(currentUser.getId()).isEmpty()) {
            return List.of();
        }
        return walletLedgerRepository.findByUserIdOrderByCreatedAtDesc(currentUser.getId()).stream()
            .map(this::toLedgerResponse)
            .toList();
    }

    @Transactional
    public WalletDtos.WalletProfileResponse deposit(WalletDtos.WalletActionRequest request) {
        User currentUser = currentUser();
        WalletAccount account = getOrCreateAccountForUpdate(currentUser);
        mutateBalance(account, request.amount(), "IN", "DEPOSIT", "SUCCESS", null, null, "虚拟充值");
        return toWalletProfile(account, walletLedgerRepository.findTop20ByUserIdOrderByCreatedAtDesc(currentUser.getId()));
    }

    @Transactional
    public WalletDtos.WalletProfileResponse withdraw(WalletDtos.WalletActionRequest request) {
        if (request.amount() > MAX_WITHDRAW_AMOUNT) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Withdraw amount exceeds limit");
        }
        User currentUser = currentUser();
        WalletAccount account = getOrCreateAccountForUpdate(currentUser);
        ensureSufficientBalance(account, request.amount());
        mutateBalance(account, -request.amount(), "OUT", "WITHDRAW", "SUCCESS", null, null, "虚拟提现");
        return toWalletProfile(account, walletLedgerRepository.findTop20ByUserIdOrderByCreatedAtDesc(currentUser.getId()));
    }

    @Transactional
    public WalletDtos.TransferResponse createTransfer(WalletDtos.CreateTransferRequest request) {
        if (request.amount() > PRIVATE_TRANSFER_LIMIT) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Transfer amount exceeds limit");
        }
        User sender = currentUser();
        Conversation conversation = conversationService.requireConversation(request.conversationId());
        conversationService.requireMember(conversation.getId(), sender);
        if (conversation.getType() != ConversationType.PRIVATE) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Transfer only supports private conversations");
        }
        User recipient = resolvePrivateRecipient(conversation, sender, request.recipientUserId());
        WalletAccount senderAccount = getOrCreateAccountForUpdate(sender);
        ensureSufficientBalance(senderAccount, request.amount());

        TransferOrder order = new TransferOrder();
        order.setConversation(conversation);
        order.setSender(sender);
        order.setRecipient(recipient);
        order.setAmount(request.amount());
        order.setStatus("PENDING_CLAIM");
        order.setExpiresAt(LocalDateTime.now().plusMinutes(EXPIRE_MINUTES));
        order.setRemark(blankToNull(request.remark()));
        order = transferOrderRepository.save(order);

        mutateBalance(senderAccount, -request.amount(), "OUT", "TRANSFER_SEND", "SUCCESS", "TRANSFER", order.getId(), transferRemark(recipient, request.amount()));

        MessageDtos.MessageResponse message = messageService.createPrivateSystemMessage(
            conversation,
            sender,
            recipient,
            transferSystemMeta(order, null, null)
        );
        order.setMessageId(message.id());
        return toTransferResponse(order);
    }

    @Transactional
    public WalletDtos.TransferResponse claimTransfer(Long transferId) {
        User currentUser = currentUser();
        TransferOrder order = transferOrderRepository.findWithLockById(transferId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Transfer order not found"));
        if (!"PENDING_CLAIM".equals(order.getStatus())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Transfer can no longer be claimed");
        }
        if (order.getExpiresAt() != null && order.getExpiresAt().isBefore(LocalDateTime.now())) {
            refundTransfer(order);
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Transfer has expired");
        }
        if (!order.getRecipient().getId().equals(currentUser.getId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Only the recipient can claim this transfer");
        }
        WalletAccount recipientAccount = getOrCreateAccountForUpdate(currentUser);
        mutateBalance(recipientAccount, order.getAmount(), "IN", "TRANSFER_RECEIVE", "SUCCESS", "TRANSFER", order.getId(), "收到转账");
        order.setStatus("CLAIMED");
        order.setClaimedAt(LocalDateTime.now());
        messageService.updateSystemMessage(order.getConversation().getId(), order.getMessageId(), transferSystemMeta(order, currentUser, null));
        return toTransferResponse(order);
    }

    @Transactional
    public WalletDtos.RedPacketResponse createRedPacket(WalletDtos.CreateRedPacketRequest request) {
        User sender = currentUser();
        Conversation conversation = conversationService.requireConversation(request.conversationId());
        conversationService.requireMember(conversation.getId(), sender);

        String distributionType = "RANDOM".equalsIgnoreCase(request.distributionType()) ? "RANDOM" : "FIXED";
        boolean isPrivate = conversation.getType() == ConversationType.PRIVATE;
        if (isPrivate && request.totalAmount() > PRIVATE_RED_PACKET_LIMIT) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Red packet amount exceeds private limit");
        }
        if (!isPrivate && request.totalAmount() > GROUP_RED_PACKET_LIMIT) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Red packet amount exceeds group limit");
        }
        if (request.totalAmount() < request.totalCount()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Total amount must be at least the count");
        }
        if (isPrivate && request.totalCount() != 1) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Private red packet count must be 1");
        }

        WalletAccount senderAccount = getOrCreateAccountForUpdate(sender);
        ensureSufficientBalance(senderAccount, request.totalAmount());

        RedPacketOrder order = new RedPacketOrder();
        order.setConversation(conversation);
        order.setSender(sender);
        order.setScope(isPrivate ? "PRIVATE" : "GROUP");
        order.setDistributionType(isPrivate ? "FIXED" : distributionType);
        order.setTotalAmount(request.totalAmount());
        order.setTotalCount(request.totalCount());
        order.setClaimedCount(0);
        order.setRemainingAmount(request.totalAmount());
        order.setRemainderSlots(request.totalAmount().intValue() % request.totalCount());
        order.setStatus("PENDING_CLAIM");
        order.setExpiresAt(LocalDateTime.now().plusMinutes(EXPIRE_MINUTES));
        order = redPacketOrderRepository.save(order);

        mutateBalance(senderAccount, -request.totalAmount(), "OUT", "RED_PACKET_SEND", "SUCCESS", "RED_PACKET", order.getId(), redPacketRemark(order));

        if (isPrivate) {
            User recipient = resolvePrivateRecipient(conversation, sender, null);
            MessageDtos.MessageResponse message = messageService.createPrivateSystemMessage(
                conversation,
                sender,
                recipient,
                redPacketSystemMeta(order, null, null, "待领取")
            );
            order.setMessageId(message.id());
        } else {
            ChatGroup group = groupService.requireByConversationId(conversation.getId());
            MessageDtos.MessageResponse message = messageService.createGroupSystemMessage(
                conversation,
                group,
                sender,
                redPacketSystemMeta(order, null, null, null)
            );
            order.setMessageId(message.id());
        }
        return toRedPacketResponse(order);
    }

    @Transactional
    public WalletDtos.RedPacketDetailResponse claimRedPacket(Long redPacketId) {
        User currentUser = currentUser();
        RedPacketOrder order = redPacketOrderRepository.findWithLockById(redPacketId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Red packet not found"));
        ensureCanClaimRedPacket(order, currentUser);
        if (order.getExpiresAt() != null && order.getExpiresAt().isBefore(LocalDateTime.now())) {
            refundRedPacket(order);
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Red packet has expired");
        }
        if (redPacketClaimRepository.existsByRedPacketOrderIdAndClaimerId(order.getId(), currentUser.getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "You have already claimed this red packet");
        }
        long claimAmount = resolveClaimAmount(order);
        RedPacketClaim claim = new RedPacketClaim();
        claim.setRedPacketOrder(order);
        claim.setClaimer(currentUser);
        claim.setAmount(claimAmount);
        claim.setClaimedAt(LocalDateTime.now());
        redPacketClaimRepository.save(claim);

        WalletAccount claimerAccount = getOrCreateAccountForUpdate(currentUser);
        mutateBalance(claimerAccount, claimAmount, "IN", "RED_PACKET_RECEIVE", "SUCCESS", "RED_PACKET", order.getId(), "领取红包");

        order.setClaimedCount(order.getClaimedCount() + 1);
        order.setRemainingAmount(order.getRemainingAmount() - claimAmount);
        if (order.getRemainingAmount() <= 0 || order.getClaimedCount() >= order.getTotalCount()) {
            order.setRemainingAmount(0L);
            order.setStatus("CLAIMED");
            order.setFinishedAt(LocalDateTime.now());
        } else {
            order.setStatus("PARTIAL");
        }
        updateRedPacketMessage(order);
        return getRedPacket(order.getId());
    }

    @Transactional(readOnly = true)
    public WalletDtos.RedPacketDetailResponse getRedPacket(Long redPacketId) {
        RedPacketOrder order = redPacketOrderRepository.findById(redPacketId)
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Red packet not found"));
        User currentUser = currentUser();
        conversationService.requireMember(order.getConversation().getId(), currentUser);
        List<RedPacketClaim> claims = redPacketClaimRepository.findByRedPacketOrderIdOrderByClaimedAtAscIdAsc(redPacketId);
        KingResult king = resolveKing(order, claims);
        List<WalletDtos.RedPacketClaimRow> rows = claims.stream()
            .map(claim -> new WalletDtos.RedPacketClaimRow(
                claim.getClaimer().getId(),
                claim.getClaimer().getNickname(),
                claim.getAmount(),
                claim.getClaimedAt(),
                king != null && king.userId.equals(claim.getClaimer().getId()) && king.amount.equals(claim.getAmount()) && king.claimedAt.equals(claim.getClaimedAt())
            ))
            .toList();
        return new WalletDtos.RedPacketDetailResponse(
            order.getId(),
            order.getConversation().getId(),
            order.getScope(),
            order.getDistributionType(),
            order.getTotalAmount(),
            order.getTotalCount(),
            order.getClaimedCount(),
            order.getRemainingAmount(),
            order.getStatus(),
            order.getExpiresAt(),
            order.getFinishedAt(),
            order.getRefundAt(),
            order.getMessageId(),
            king == null ? null : king.userId,
            king == null ? null : king.nickname,
            rows
        );
    }

    @Scheduled(fixedDelay = 30_000L)
    @Transactional
    public void processExpiredOrders() {
        LocalDateTime now = LocalDateTime.now();
        for (TransferOrder order : transferOrderRepository.findByStatusAndExpiresAtLessThanEqual("PENDING_CLAIM", now)) {
            TransferOrder locked = transferOrderRepository.findWithLockById(order.getId()).orElse(null);
            if (locked != null && "PENDING_CLAIM".equals(locked.getStatus()) && locked.getExpiresAt() != null && !locked.getExpiresAt().isAfter(now)) {
                refundTransfer(locked);
            }
        }
        for (RedPacketOrder order : redPacketOrderRepository.findByStatusInAndExpiresAtLessThanEqual(Set.of("PENDING_CLAIM", "PARTIAL"), now)) {
            RedPacketOrder locked = redPacketOrderRepository.findWithLockById(order.getId()).orElse(null);
            if (locked != null && Set.of("PENDING_CLAIM", "PARTIAL").contains(locked.getStatus()) && locked.getExpiresAt() != null && !locked.getExpiresAt().isAfter(now)) {
                refundRedPacket(locked);
            }
        }
    }

    private User currentUser() {
        return userService.requireUser(SecurityUtils.currentUser().getId());
    }

    private WalletAccount getOrCreateAccountForUpdate(User user) {
        return walletAccountRepository.findWithLockByUserId(user.getId()).orElseGet(() -> {
            WalletAccount created = new WalletAccount();
            created.setUser(user);
            created.setBalanceAmount(DEFAULT_BALANCE_AMOUNT);
            return walletAccountRepository.save(created);
        });
    }

    private WalletDtos.WalletProfileResponse defaultWalletProfile(Long userId) {
        return new WalletDtos.WalletProfileResponse(userId, DEFAULT_BALANCE_AMOUNT, List.of());
    }

    private WalletDtos.WalletProfileResponse toWalletProfile(WalletAccount account, List<WalletLedger> ledgers) {
        return new WalletDtos.WalletProfileResponse(
            account.getUser().getId(),
            account.getBalanceAmount(),
            ledgers.stream().map(this::toLedgerResponse).toList()
        );
    }

    private WalletDtos.WalletLedgerResponse toLedgerResponse(WalletLedger ledger) {
        return new WalletDtos.WalletLedgerResponse(
            ledger.getId(),
            ledger.getType(),
            ledger.getAmount(),
            ledger.getDirection(),
            ledger.getStatus(),
            ledger.getRelatedOrderType(),
            ledger.getRelatedOrderId(),
            ledger.getBalanceAfter(),
            ledger.getRemark(),
            ledger.getCreatedAt()
        );
    }

    private void ensureSufficientBalance(WalletAccount account, long amount) {
        if (account.getBalanceAmount() < amount) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Balance is insufficient");
        }
    }

    private void mutateBalance(
        WalletAccount account,
        long delta,
        String direction,
        String type,
        String status,
        String relatedOrderType,
        Long relatedOrderId,
        String remark
    ) {
        account.setBalanceAmount(account.getBalanceAmount() + delta);
        WalletLedger ledger = new WalletLedger();
        ledger.setUser(account.getUser());
        ledger.setAmount(Math.abs(delta));
        ledger.setDirection(direction);
        ledger.setType(type);
        ledger.setStatus(status);
        ledger.setRelatedOrderType(relatedOrderType);
        ledger.setRelatedOrderId(relatedOrderId);
        ledger.setBalanceAfter(account.getBalanceAmount());
        ledger.setRemark(remark);
        walletLedgerRepository.save(ledger);
    }

    private User resolvePrivateRecipient(Conversation conversation, User sender, Long recipientUserId) {
        List<ConversationMember> members = conversationService.members(conversation.getId());
        User recipient = members.stream()
            .map(ConversationMember::getUser)
            .filter(candidate -> !candidate.getId().equals(sender.getId()))
            .findFirst()
            .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Recipient not found"));
        if (recipientUserId != null && !recipient.getId().equals(recipientUserId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Recipient does not belong to this conversation");
        }
        return recipient;
    }

    private WalletDtos.TransferResponse toTransferResponse(TransferOrder order) {
        return new WalletDtos.TransferResponse(
            order.getId(),
            order.getConversation().getId(),
            order.getAmount(),
            order.getStatus(),
            order.getExpiresAt(),
            order.getMessageId(),
            order.getRemark()
        );
    }

    private WalletDtos.RedPacketResponse toRedPacketResponse(RedPacketOrder order) {
        return new WalletDtos.RedPacketResponse(
            order.getId(),
            order.getConversation().getId(),
            order.getScope(),
            order.getDistributionType(),
            order.getTotalAmount(),
            order.getTotalCount(),
            order.getClaimedCount(),
            order.getRemainingAmount(),
            order.getStatus(),
            order.getExpiresAt(),
            order.getMessageId()
        );
    }

    private MessageDtos.SystemMeta transferSystemMeta(TransferOrder order, User claimer, String overrideStatus) {
        String status = overrideStatus != null ? overrideStatus : order.getStatus();
        String summary = switch (status) {
            case "CLAIMED" -> "转账 " + formatAmount(order.getAmount()) + " 元，已被领取";
            case "REFUNDED" -> "转账 " + formatAmount(order.getAmount()) + " 元，已退回";
            default -> "转账 " + formatAmount(order.getAmount()) + " 元，待领取";
        };
        String claimHint = "PENDING_CLAIM".equals(status) ? "请在 5 分钟内领取" : null;
        return new MessageDtos.SystemMeta(
            "wallet_transfer",
            null,
            null,
            null,
            summary,
            order.getId(),
            status,
            order.getAmount(),
            null,
            null,
            null,
            null,
            order.getExpiresAt(),
            claimHint,
            null,
            null
        );
    }

    private MessageDtos.SystemMeta redPacketSystemMeta(
        RedPacketOrder order,
        Long kingUserId,
        String kingNickname,
        String privateStatusHint
    ) {
        String summary;
        if ("PRIVATE".equals(order.getScope())) {
            summary = switch (order.getStatus()) {
                case "CLAIMED" -> "红包 " + formatAmount(order.getTotalAmount()) + " 元，已被领取";
                case "REFUNDED" -> "红包 " + formatAmount(order.getTotalAmount()) + " 元，已退回";
                default -> "红包 " + formatAmount(order.getTotalAmount()) + " 元，待领取";
            };
        } else if ("CLAIMED".equals(order.getStatus()) && kingNickname != null) {
            summary = "红包已领完，手气王：" + kingNickname;
        } else if ("REFUNDED".equals(order.getStatus())) {
            summary = "红包已过期，剩余金额已退回";
        } else if ("RANDOM".equals(order.getDistributionType())) {
            summary = "发了 " + order.getTotalCount() + " 个拼手气红包，共 " + formatAmount(order.getTotalAmount()) + " 元";
        } else {
            summary = "发了 " + order.getTotalCount() + " 个红包，共 " + formatAmount(order.getTotalAmount()) + " 元";
        }
        String claimHint = switch (order.getStatus()) {
            case "PENDING_CLAIM", "PARTIAL" -> privateStatusHint;
            default -> null;
        };
        return new MessageDtos.SystemMeta(
            "wallet_red_packet",
            null,
            null,
            null,
            summary,
            order.getId(),
            order.getStatus(),
            "PRIVATE".equals(order.getScope()) ? order.getTotalAmount() : null,
            order.getTotalAmount(),
            order.getTotalCount(),
            order.getClaimedCount(),
            order.getDistributionType(),
            order.getExpiresAt(),
            claimHint,
            kingUserId,
            kingNickname
        );
    }

    private void refundTransfer(TransferOrder order) {
        if (!"PENDING_CLAIM".equals(order.getStatus())) {
            return;
        }
        WalletAccount senderAccount = getOrCreateAccountForUpdate(order.getSender());
        mutateBalance(senderAccount, order.getAmount(), "IN", "TRANSFER_REFUND", "SUCCESS", "TRANSFER", order.getId(), "转账超时退回");
        order.setStatus("REFUNDED");
        order.setRefundAt(LocalDateTime.now());
        messageService.updateSystemMessage(order.getConversation().getId(), order.getMessageId(), transferSystemMeta(order, null, "REFUNDED"));
    }

    private void refundRedPacket(RedPacketOrder order) {
        if (!Set.of("PENDING_CLAIM", "PARTIAL").contains(order.getStatus())) {
            return;
        }
        long refundAmount = order.getRemainingAmount();
        if (refundAmount > 0) {
            WalletAccount senderAccount = getOrCreateAccountForUpdate(order.getSender());
            mutateBalance(senderAccount, refundAmount, "IN", "RED_PACKET_REFUND", "SUCCESS", "RED_PACKET", order.getId(), "红包超时退回");
        }
        order.setStatus("REFUNDED");
        order.setRefundAt(LocalDateTime.now());
        order.setRemainingAmount(0L);
        updateRedPacketMessage(order);
    }

    private void ensureCanClaimRedPacket(RedPacketOrder order, User currentUser) {
        if ("PRIVATE".equals(order.getScope())) {
            User recipient = resolvePrivateRecipient(order.getConversation(), order.getSender(), null);
            if (!recipient.getId().equals(currentUser.getId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "Only the recipient can claim this red packet");
            }
            return;
        }
        ChatGroup group = groupService.requireByConversationId(order.getConversation().getId());
        groupService.requireGroupMember(group.getId(), currentUser.getId());
    }

    private long resolveClaimAmount(RedPacketOrder order) {
        if ("PRIVATE".equals(order.getScope())) {
            return order.getTotalAmount();
        }
        int remainingCount = order.getTotalCount() - order.getClaimedCount();
        long remainingAmount = order.getRemainingAmount();
        if (remainingCount <= 1) {
            return remainingAmount;
        }
        if (!"RANDOM".equals(order.getDistributionType())) {
            long base = order.getTotalAmount() / order.getTotalCount();
            if (order.getRemainderSlots() > 0) {
                order.setRemainderSlots(order.getRemainderSlots() - 1);
                return base + 1;
            }
            return base;
        }
        long min = 1L;
        long max = remainingAmount - (remainingCount - 1L);
        long avg = Math.max(1L, remainingAmount / remainingCount);
        long cappedMax = Math.max(min, Math.min(max, avg * 2));
        if (cappedMax <= min) {
            return min;
        }
        return ThreadLocalRandom.current().nextLong(min, cappedMax + 1L);
    }

    private void updateRedPacketMessage(RedPacketOrder order) {
        List<RedPacketClaim> claims = redPacketClaimRepository.findByRedPacketOrderIdOrderByClaimedAtAscIdAsc(order.getId());
        KingResult king = resolveKing(order, claims);
        messageService.updateSystemMessage(
            order.getConversation().getId(),
            order.getMessageId(),
            redPacketSystemMeta(order, king == null ? null : king.userId, king == null ? null : king.nickname, "请在 5 分钟内领取")
        );
    }

    private KingResult resolveKing(RedPacketOrder order, List<RedPacketClaim> claims) {
        if (!"CLAIMED".equals(order.getStatus()) || order.getClaimedCount() < order.getTotalCount()) {
            return null;
        }
        return claims.stream()
            .max(Comparator.comparing(RedPacketClaim::getAmount).thenComparing(RedPacketClaim::getClaimedAt, Comparator.reverseOrder()))
            .map(claim -> new KingResult(claim.getClaimer().getId(), claim.getClaimer().getNickname(), claim.getAmount(), claim.getClaimedAt()))
            .orElse(null);
    }

    private String transferRemark(User recipient, long amount) {
        return "向 " + recipient.getNickname() + " 转账 " + formatAmount(amount) + " 元";
    }

    private String redPacketRemark(RedPacketOrder order) {
        if ("PRIVATE".equals(order.getScope())) {
            return "发送红包 " + formatAmount(order.getTotalAmount()) + " 元";
        }
        return "发送 " + order.getTotalCount() + " 个红包，共 " + formatAmount(order.getTotalAmount()) + " 元";
    }

    private String formatAmount(long fen) {
        return String.format("%.2f", fen / 100.0);
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private record KingResult(Long userId, String nickname, Long amount, LocalDateTime claimedAt) {
    }
}
