package com.chat.im.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Storage storage, Cors cors, Presence presence) {

    public record Jwt(String secret, long expireHours) {
    }

    public record Storage(String root) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Presence(String backend) {
    }
}
