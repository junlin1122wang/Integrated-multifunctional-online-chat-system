package com.chat.im.user;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserProfileUploadIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void uploadedAvatarCanBeSavedIntoCurrentProfile() throws Exception {
        String token = register("profile_upload_user", "Profile User", "profile_upload_user@example.com");

        MockMultipartFile file = new MockMultipartFile(
            "file",
            "avatar.png",
            "image/png",
            "avatar".getBytes(StandardCharsets.UTF_8));

        MvcResult uploadResult = mockMvc.perform(multipart("/api/files/upload")
                .file(file)
                .param("contentType", "IMAGE")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();

        String accessUrl = objectMapper.readTree(uploadResult.getResponse().getContentAsString())
            .path("data")
            .path("accessUrl")
            .asText();

        mockMvc.perform(patch("/api/users/me")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "nickname", "  Profile User  ",
                    "avatarUrl", "  " + accessUrl + "  ",
                    "signature", "  updated signature  ",
                    "qzoneUrl", "  user.qzone.qq.com/profile_upload_user  "))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nickname").value("Profile User"))
            .andExpect(jsonPath("$.data.avatarUrl").value(accessUrl))
            .andExpect(jsonPath("$.data.signature").value("updated signature"))
            .andExpect(jsonPath("$.data.qzoneUrl").value("user.qzone.qq.com/profile_upload_user"));
    }

    @Test
    void blankSignatureAndQzoneUrlAreNormalizedToNull() throws Exception {
        String token = register("profile_blank_user", "Blank User", "profile_blank_user@example.com");

        mockMvc.perform(patch("/api/users/me")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "signature", "   ",
                    "qzoneUrl", "   "))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.signature").isEmpty())
            .andExpect(jsonPath("$.data.qzoneUrl").isEmpty());
    }

    @Test
    void imageUploadRejectsNonImageMimeType() throws Exception {
        String token = register("profile_upload_validation", "Validation User", "profile_upload_validation@example.com");

        MockMultipartFile file = new MockMultipartFile(
            "file",
            "avatar.txt",
            "text/plain",
            "not-an-image".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/files/upload")
                .file(file)
                .param("contentType", "IMAGE")
                .header("Authorization", bearer(token)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Image upload requires image content type"));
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
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return data.path("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
