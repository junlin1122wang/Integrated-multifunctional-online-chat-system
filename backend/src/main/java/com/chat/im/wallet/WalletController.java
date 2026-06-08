package com.chat.im.wallet;

import com.chat.im.common.api.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    @GetMapping("/me")
    public ApiResponse<WalletDtos.WalletProfileResponse> me() {
        return ApiResponse.ok(walletService.me());
    }

    @GetMapping("/ledgers")
    public ApiResponse<List<WalletDtos.WalletLedgerResponse>> ledgers() {
        return ApiResponse.ok(walletService.ledgers());
    }

    @PostMapping("/deposit")
    public ApiResponse<WalletDtos.WalletProfileResponse> deposit(@Valid @RequestBody WalletDtos.WalletActionRequest request) {
        return ApiResponse.ok("Wallet balance updated", walletService.deposit(request));
    }

    @PostMapping("/withdraw")
    public ApiResponse<WalletDtos.WalletProfileResponse> withdraw(@Valid @RequestBody WalletDtos.WalletActionRequest request) {
        return ApiResponse.ok("Wallet balance updated", walletService.withdraw(request));
    }

    @PostMapping("/transfers")
    public ApiResponse<WalletDtos.TransferResponse> createTransfer(@Valid @RequestBody WalletDtos.CreateTransferRequest request) {
        return ApiResponse.ok("Transfer created", walletService.createTransfer(request));
    }

    @PostMapping("/transfers/{transferId}/claim")
    public ApiResponse<WalletDtos.TransferResponse> claimTransfer(@PathVariable Long transferId) {
        return ApiResponse.ok("Transfer claimed", walletService.claimTransfer(transferId));
    }

    @PostMapping("/red-packets")
    public ApiResponse<WalletDtos.RedPacketResponse> createRedPacket(@Valid @RequestBody WalletDtos.CreateRedPacketRequest request) {
        return ApiResponse.ok("Red packet created", walletService.createRedPacket(request));
    }

    @PostMapping("/red-packets/{redPacketId}/claim")
    public ApiResponse<WalletDtos.RedPacketDetailResponse> claimRedPacket(@PathVariable Long redPacketId) {
        return ApiResponse.ok("Red packet claimed", walletService.claimRedPacket(redPacketId));
    }

    @GetMapping("/red-packets/{redPacketId}")
    public ApiResponse<WalletDtos.RedPacketDetailResponse> redPacketDetail(@PathVariable Long redPacketId) {
        return ApiResponse.ok(walletService.getRedPacket(redPacketId));
    }
}
