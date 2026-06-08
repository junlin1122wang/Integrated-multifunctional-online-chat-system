package com.chat.im.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.chat.im.common.config.DeepSeekProperties;
import com.chat.im.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class DeepSeekClientTest {

    @Test
    void throwsReadableErrorWhenApiKeyIsMissing() {
        DeepSeekProperties properties = new DeepSeekProperties();
        properties.setApiKey("");

        DeepSeekClient client = new DeepSeekClient(RestClient.builder(), properties);

        BusinessException exception = assertThrows(BusinessException.class, () -> client.generateSummary("群聊测试"));
        assertEquals("DeepSeek API key is not configured", exception.getMessage());
    }
}
