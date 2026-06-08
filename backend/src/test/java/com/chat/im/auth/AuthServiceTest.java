package com.chat.im.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chat.im.common.enums.UserStatus;
import com.chat.im.friend.FriendGroup;
import com.chat.im.friend.FriendGroupRepository;
import com.chat.im.security.JwtService;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import com.chat.im.wallet.WalletAccount;
import com.chat.im.wallet.WalletAccountRepository;
import com.chat.im.websocket.PresenceService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private FriendGroupRepository friendGroupRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private WalletAccountRepository walletAccountRepository;

    @Mock
    private PresenceService presenceService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
            userRepository,
            friendGroupRepository,
            passwordEncoder,
            authenticationManager,
            jwtService,
            walletAccountRepository,
            presenceService);
    }

    @Test
    void registerMarksNewUserAsOnlineAndInitializesDefaults() {
        AuthDtos.RegisterRequest request = new AuthDtos.RegisterRequest(
            "auth_register_user",
            "auth_register_user@example.com",
            "18800000000",
            "Password123!",
            "Register User");
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded-password");
        when(jwtService.generateToken(any(), eq("auth_register_user"), any())).thenReturn("jwt-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(99L);
            return user;
        });

        AuthDtos.AuthResponse response = authService.register(request);

        verify(friendGroupRepository, times(4)).save(any(FriendGroup.class));
        verify(walletAccountRepository).save(any(WalletAccount.class));
        verify(presenceService).markOnline(any(User.class));
        assertEquals("jwt-token", response.token());
        assertNotNull(response.user());
        assertEquals("auth_register_user", response.user().username());
        assertEquals(1, response.user().loginCount());
    }

    @Test
    void loginUpdatesExistingUserStatusAndReturnsToken() {
        User user = new User();
        user.setId(7L);
        user.setUsername("auth_login_user");
        user.setPassword("encoded-password");
        user.setNickname("Login User");
        user.setStatus(UserStatus.OFFLINE);
        user.setLoginCount(0);

        when(userRepository.findByUsername("auth_login_user")).thenReturn(Optional.of(user));
        when(jwtService.generateToken(any(), eq("auth_login_user"), any())).thenReturn("jwt-login-token");

        AuthDtos.AuthResponse response = authService.login(new AuthDtos.LoginRequest("auth_login_user", "Password123!"));

        verify(authenticationManager).authenticate(any());
        verify(presenceService).markOnline(user);
        assertEquals("jwt-login-token", response.token());
        assertEquals("auth_login_user", response.user().username());
        assertEquals(1, response.user().loginCount());
        assertSame(user, userRepository.findByUsername("auth_login_user").orElseThrow());
    }
}
