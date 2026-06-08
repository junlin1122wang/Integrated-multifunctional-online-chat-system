package com.chat.im.auth;

import com.chat.im.common.enums.RoleName;
import com.chat.im.common.enums.UserStatus;
import com.chat.im.user.User;
import com.chat.im.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@RequiredArgsConstructor
public class AdminUserInitializer {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Bean
    public CommandLineRunner ensureAdmin() {
        return args -> {
            if (userRepository.existsByUsername("admin")) {
                return;
            }
            User admin = new User();
            admin.setUsername("admin");
            admin.setPassword(passwordEncoder.encode("Admin123!"));
            admin.setNickname("系统管理员");
            admin.setRole(RoleName.ADMIN);
            admin.setStatus(UserStatus.OFFLINE);
            admin.setLoginCount(0);
            userRepository.save(admin);
        };
    }
}
