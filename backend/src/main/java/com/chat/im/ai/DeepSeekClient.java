package com.chat.im.ai;

import com.chat.im.common.config.DeepSeekProperties;
import com.chat.im.common.exception.BusinessException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@RequiredArgsConstructor
public class DeepSeekClient {

    private final RestClient.Builder restClientBuilder;
    private final DeepSeekProperties deepSeekProperties;

    public String generateSummary(String prompt) {
        String apiKey = deepSeekProperties.getApiKey() == null ? "" : deepSeekProperties.getApiKey().trim();
        if (apiKey.isEmpty()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "DeepSeek API key is not configured");
        }

        RestClient restClient = restClientBuilder
            .baseUrl(deepSeekProperties.getBaseUrl())
            .build();

        ChatCompletionRequest request = new ChatCompletionRequest(
            deepSeekProperties.getModel(),
            List.of(
                new ChatMessageRequest(
                    "system",
                    "你是一名严谨的群聊记录整理助手。你只能基于用户提供的聊天内容进行总结，不能补充未出现的事实。"
                ),
                new ChatMessageRequest("user", prompt)
            ),
            0.2
        );

        try {
            ChatCompletionResponse response = restClient.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .headers(headers -> headers.setBearerAuth(apiKey))
                .body(request)
                .retrieve()
                .body(ChatCompletionResponse.class);

            String content = response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().get(0).message() == null
                ? null
                : response.choices().get(0).message().content();
            if (content == null || content.trim().isEmpty()) {
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "DeepSeek summary service returned empty content");
            }
            return content.trim();
        } catch (BusinessException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "DeepSeek summary service is temporarily unavailable");
        }
    }

    private record ChatCompletionRequest(
        String model,
        List<ChatMessageRequest> messages,
        double temperature
    ) {
    }

    private record ChatMessageRequest(
        String role,
        String content
    ) {
    }

    private record ChatCompletionResponse(
        List<Choice> choices
    ) {
    }

    private record Choice(
        Message message
    ) {
    }

    private record Message(
        String content
    ) {
    }
}
