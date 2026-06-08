package com.chat.im.auth;

import com.chat.im.common.enums.UserStatus;
import com.chat.im.common.exception.BusinessException;
import com.chat.im.friend.FriendGroup;
import com.chat.im.friend.FriendGroupRepository;
import com.chat.im.security.JwtService;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import com.chat.im.wallet.WalletAccount;
import com.chat.im.wallet.WalletAccountRepository;
import com.chat.im.websocket.PresenceService;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final List<String> DEFAULT_GROUPS = List.of("My Friends", "Coworkers", "Family", "Classmates");

    private final UserRepository userRepository;
    private final FriendGroupRepository friendGroupRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final WalletAccountRepository walletAccountRepository;
    private final PresenceService presenceService;

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Username already exists");
        }
        if (request.email() != null && !request.email().isBlank() && userRepository.existsByEmail(request.email())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Email already exists");
        }
        if (request.phone() != null && !request.phone().isBlank() && userRepository.existsByPhone(request.phone())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Phone already exists");
        }

        User user = new User();
        user.setUsername(request.username());
        user.setEmail(blankToNull(request.email()));
        user.setPhone(blankToNull(request.phone()));
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setNickname(request.nickname());
        user.setLoginCount(1);
        user.setLastLoginTime(LocalDateTime.now());
        User saved = userRepository.save(user);
        presenceService.markOnline(saved);
        initializeWalletAccount(saved);

        for (int i = 0; i < DEFAULT_GROUPS.size(); i++) {
            FriendGroup friendGroup = new FriendGroup();
            friendGroup.setUser(saved);
            friendGroup.setGroupName(DEFAULT_GROUPS.get(i));
            friendGroup.setSortOrder(i + 1);
            friendGroupRepository.save(friendGroup);
        }

        return buildAuthResponse(saved);
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        authenticationManager.authenticate(
            new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        User user = userRepository.findByUsername(request.username())
            .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "User has been disabled");
        }
        user.setLoginCount(user.getLoginCount() + 1);
        user.setLastLoginTime(LocalDateTime.now());
        presenceService.markOnline(user);
        return buildAuthResponse(user);
    }

    private AuthDtos.AuthResponse buildAuthResponse(User user) {
        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getRole().name());
        return new AuthDtos.AuthResponse(token, toUserView(user));
    }

    private void initializeWalletAccount(User user) {
        WalletAccount walletAccount = new WalletAccount();
        walletAccount.setUser(user);
        walletAccount.setBalanceAmount(100_000L);
        walletAccountRepository.save(walletAccount);
    }

    public AuthDtos.AuthUserView toUserView(User user) {
        return new AuthDtos.AuthUserView(
            user.getId(),
            user.getUsername(),
            user.getNickname(),
            user.getEmail(),
            user.getPhone(),
            user.getAvatarUrl(),
            user.getSignature(),
            user.getQzoneUrl(),
            user.getLoginCount(),
            user.getStatus(),
            user.getRole(),
            user.getMomentVisibilityWindow());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
