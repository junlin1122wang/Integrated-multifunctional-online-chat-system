package com.chat.im.moment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MomentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void friendsCanSeeLikeAndCommentButNonFriendsCannot() throws Exception {
        String aliceToken = register("moment_alice", "Moment Alice", "moment_alice@example.com");
        String bobToken = register("moment_bob", "Moment Bob", "moment_bob@example.com");
        String carolToken = register("moment_carol", "Moment Carol", "moment_carol@example.com");

        makeFriends(aliceToken, "moment_bob", bobToken);

        long postId = createMoment(aliceToken, "今天心情不错", List.of("https://img.example.com/a.png"));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(postId));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(postId));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(carolToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        mockMvc.perform(get("/api/moments/users/{userId}", authorId(aliceToken))
                .header("Authorization", bearer(carolToken)))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/moments/{postId}/likes", postId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.likeSummary.count").value(1))
            .andExpect(jsonPath("$.data.likeSummary.likedByCurrentUser").value(true));

        mockMvc.perform(post("/api/moments/{postId}/likes", postId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.likeSummary.count").value(1));

        mockMvc.perform(post("/api/moments/{postId}/comments", postId)
                .header("Authorization", bearer(bobToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("content", "看起来不错"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comments[0].content").value("看起来不错"));

        mockMvc.perform(post("/api/moments/{postId}/comments", postId)
                .header("Authorization", bearer(carolToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("content", "路过"))))
            .andExpect(status().isForbidden());
    }

    @Test
    void removingFriendOrBlockingHidesMomentsAndPreventsInteraction() throws Exception {
        String aliceToken = register("moment_rules_alice", "Rules Alice", "moment_rules_alice@example.com");
        String bobToken = register("moment_rules_bob", "Rules Bob", "moment_rules_bob@example.com");

        makeFriends(aliceToken, "moment_rules_bob", bobToken);
        long postId = createMoment(aliceToken, "先发一条动态", List.of());
        long friendshipId = firstFriendshipId(aliceToken);

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(postId));

        mockMvc.perform(post("/api/friends/{friendshipId}/block", friendshipId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        mockMvc.perform(post("/api/moments/{postId}/likes", postId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/friends/{friendshipId}/unblock", friendshipId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/api/friends/{friendshipId}", friendshipId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void ownerCanDeleteOwnMomentOnly() throws Exception {
        String aliceToken = register("moment_delete_alice", "Delete Alice", "moment_delete_alice@example.com");
        String bobToken = register("moment_delete_bob", "Delete Bob", "moment_delete_bob@example.com");

        makeFriends(aliceToken, "moment_delete_bob", bobToken);
        long postId = createMoment(aliceToken, "要删除的动态", List.of());

        mockMvc.perform(delete("/api/moments/{postId}", postId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/moments/{postId}", postId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void commentAuthorAndMomentOwnerCanDeleteComment() throws Exception {
        String aliceToken = register("moment_comment_alice", "Comment Alice", "moment_comment_alice@example.com");
        String bobToken = register("moment_comment_bob", "Comment Bob", "moment_comment_bob@example.com");
        String carolToken = register("moment_comment_carol", "Comment Carol", "moment_comment_carol@example.com");

        makeFriends(aliceToken, "moment_comment_bob", bobToken);
        makeFriends(aliceToken, "moment_comment_carol", carolToken);

        long postId = createMoment(aliceToken, "欢迎评论", List.of());

        MvcResult commentResult = mockMvc.perform(post("/api/moments/{postId}/comments", postId)
                .header("Authorization", bearer(bobToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("content", "第一条评论"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comments[0].deletableByCurrentUser").value(true))
            .andReturn();
        long bobCommentId = objectMapper.readTree(commentResult.getResponse().getContentAsString())
            .path("data").path("comments").path(0).path("id").asLong();

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].comments[0].deletableByCurrentUser").value(true));

        mockMvc.perform(delete("/api/moments/{postId}/comments/{commentId}", postId, bobCommentId)
                .header("Authorization", bearer(carolToken)))
            .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/moments/{postId}/comments/{commentId}", postId, bobCommentId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.comments").isEmpty());
    }

    @Test
    void interactionsEndpointCollectsLikesAndCommentsAndSupportsMarkRead() throws Exception {
        String aliceToken = register("moment_notice_alice", "Notice Alice", "moment_notice_alice@example.com");
        String bobToken = register("moment_notice_bob", "Notice Bob", "moment_notice_bob@example.com");

        makeFriends(aliceToken, "moment_notice_bob", bobToken);
        long postId = createMoment(aliceToken, "等你来互动", List.of());

        mockMvc.perform(post("/api/moments/{postId}/likes", postId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/moments/{postId}/comments", postId)
                .header("Authorization", bearer(bobToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("content", "来了来了"))))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/moments/interactions")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].type").value("COMMENT"))
            .andExpect(jsonPath("$.data[0].postId").value(postId))
            .andExpect(jsonPath("$.data[0].commentContent").value("来了来了"))
            .andExpect(jsonPath("$.data[0].read").value(false))
            .andExpect(jsonPath("$.data[1].type").value("LIKE"))
            .andExpect(jsonPath("$.data[1].postId").value(postId))
            .andExpect(jsonPath("$.data[1].read").value(false));

        mockMvc.perform(post("/api/moments/interactions/read")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/moments/interactions")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].read").value(true))
            .andExpect(jsonPath("$.data[1].read").value(true));
    }

    @Test
    void draftCanBeSavedRestoredAndClearedAfterPublishing() throws Exception {
        String aliceToken = register("moment_draft_alice", "Draft Alice", "moment_draft_alice@example.com");
        String bobToken = register("moment_draft_bob", "Draft Bob", "moment_draft_bob@example.com");

        makeFriends(aliceToken, "moment_draft_bob", bobToken);
        long bobId = authorId(bobToken);

        Map<String, Object> draftPayload = new LinkedHashMap<>();
        draftPayload.put("content", "这是一条还没发出去的草稿");
        draftPayload.put("imageUrls", List.of("https://img.example.com/draft.png"));
        draftPayload.put("audienceMode", "INCLUDE_ONLY");
        draftPayload.put("audienceUserIds", List.of(bobId));

        mockMvc.perform(put("/api/moments/draft")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(draftPayload)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("这是一条还没发出去的草稿"))
            .andExpect(jsonPath("$.data.imageUrls[0]").value("https://img.example.com/draft.png"))
            .andExpect(jsonPath("$.data.audienceMode").value("INCLUDE_ONLY"))
            .andExpect(jsonPath("$.data.audienceUserIds[0]").value(bobId))
            .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

        mockMvc.perform(get("/api/moments/draft")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("这是一条还没发出去的草稿"))
            .andExpect(jsonPath("$.data.audienceMode").value("INCLUDE_ONLY"))
            .andExpect(jsonPath("$.data.audienceUserIds[0]").value(bobId));

        Map<String, Object> updatedDraftPayload = new LinkedHashMap<>();
        updatedDraftPayload.put("content", "这是一条更新后的草稿");
        updatedDraftPayload.put("imageUrls", List.of());
        updatedDraftPayload.put("audienceMode", "EXCLUDE_LIST");
        updatedDraftPayload.put("audienceUserIds", List.of(bobId));

        mockMvc.perform(put("/api/moments/draft")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updatedDraftPayload)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("这是一条更新后的草稿"))
            .andExpect(jsonPath("$.data.imageUrls").isEmpty())
            .andExpect(jsonPath("$.data.audienceMode").value("EXCLUDE_LIST"))
            .andExpect(jsonPath("$.data.audienceUserIds[0]").value(bobId));

        mockMvc.perform(post("/api/moments")
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(updatedDraftPayload)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").value("这是一条更新后的草稿"));

        mockMvc.perform(get("/api/moments/draft")
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void audienceModesVisibilityWindowAndPinningAreApplied() throws Exception {
        String aliceToken = register("moment_scope_alice", "Scope Alice", "moment_scope_alice@example.com");
        String bobToken = register("moment_scope_bob", "Scope Bob", "moment_scope_bob@example.com");
        String carolToken = register("moment_scope_carol", "Scope Carol", "moment_scope_carol@example.com");

        makeFriends(aliceToken, "moment_scope_bob", bobToken);
        makeFriends(aliceToken, "moment_scope_carol", carolToken);

        long aliceId = authorId(aliceToken);
        long bobId = authorId(bobToken);
        long carolId = authorId(carolToken);

        long onlyBobPostId = createMoment(aliceToken, "仅 Bob 可见", List.of(), "INCLUDE_ONLY", List.of(bobId));
        long excludeCarolPostId = createMoment(aliceToken, "Carol 看不到", List.of(), "EXCLUDE_LIST", List.of(carolId));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].id").value(excludeCarolPostId))
            .andExpect(jsonPath("$.data[1].id").value(onlyBobPostId));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(carolToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        for (String visibilityWindow : List.of("ALL", "THREE_DAYS", "ONE_MONTH", "SIX_MONTHS", "PRIVATE")) {
            mockMvc.perform(patch("/api/users/me")
                    .header("Authorization", bearer(aliceToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of("momentVisibilityWindow", visibilityWindow))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.momentVisibilityWindow").value(visibilityWindow));
        }

        mockMvc.perform(get("/api/moments/users/{userId}", aliceId)
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isEmpty());

        long firstPostId = createMoment(aliceToken, "第一条普通动态", List.of());
        long secondPostId = createMoment(aliceToken, "第二条普通动态", List.of());

        mockMvc.perform(patch("/api/moments/{postId}/pin", firstPostId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("pinned", true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(firstPostId))
            .andExpect(jsonPath("$.data.pinned").value(true));

        mockMvc.perform(get("/api/moments/users/{userId}", aliceId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(firstPostId))
            .andExpect(jsonPath("$.data[0].pinned").value(true));

        mockMvc.perform(patch("/api/moments/{postId}/pin", secondPostId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("pinned", true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(secondPostId))
            .andExpect(jsonPath("$.data.pinned").value(true));

        mockMvc.perform(get("/api/moments/users/{userId}", aliceId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(secondPostId))
            .andExpect(jsonPath("$.data[0].pinned").value(true))
            .andExpect(jsonPath("$.data[1].id").value(firstPostId))
            .andExpect(jsonPath("$.data[1].pinned").value(false));
    }

    @Test
    void visibilityWindowsFilterByPublishTimeAndPinDoesNotChangeFeedOrder() throws Exception {
        String aliceToken = register("moment_window_alice", "Window Alice", "moment_window_alice@example.com");
        String bobToken = register("moment_window_bob", "Window Bob", "moment_window_bob@example.com");

        makeFriends(aliceToken, "moment_window_bob", bobToken);
        long aliceId = authorId(aliceToken);

        long recentPostId = createMoment(aliceToken, "两天内动态", List.of());
        long monthPostId = createMoment(aliceToken, "十天前动态", List.of());
        long seasonPostId = createMoment(aliceToken, "四十天前动态", List.of());
        long oldPostId = createMoment(aliceToken, "七个月前动态", List.of());

        LocalDateTime now = LocalDateTime.now();
        updateMomentCreatedAt(recentPostId, now.minusDays(2));
        updateMomentCreatedAt(monthPostId, now.minusDays(10));
        updateMomentCreatedAt(seasonPostId, now.minusDays(40));
        updateMomentCreatedAt(oldPostId, now.minusMonths(7));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(4))
            .andExpect(jsonPath("$.data[0].id").value(recentPostId))
            .andExpect(jsonPath("$.data[1].id").value(monthPostId))
            .andExpect(jsonPath("$.data[2].id").value(seasonPostId))
            .andExpect(jsonPath("$.data[3].id").value(oldPostId));

        updateMomentVisibility(aliceToken, "THREE_DAYS");
        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].id").value(recentPostId));

        updateMomentVisibility(aliceToken, "ONE_MONTH");
        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].id").value(recentPostId))
            .andExpect(jsonPath("$.data[1].id").value(monthPostId));

        updateMomentVisibility(aliceToken, "SIX_MONTHS");
        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(3))
            .andExpect(jsonPath("$.data[0].id").value(recentPostId))
            .andExpect(jsonPath("$.data[1].id").value(monthPostId))
            .andExpect(jsonPath("$.data[2].id").value(seasonPostId));

        updateMomentVisibility(aliceToken, "ALL");
        mockMvc.perform(patch("/api/moments/{postId}/pin", seasonPostId)
                .header("Authorization", bearer(aliceToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("pinned", true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(seasonPostId))
            .andExpect(jsonPath("$.data.pinned").value(true));

        mockMvc.perform(get("/api/moments/users/{userId}", aliceId)
                .header("Authorization", bearer(aliceToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(seasonPostId))
            .andExpect(jsonPath("$.data[0].pinned").value(true));

        mockMvc.perform(get("/api/moments/feed")
                .header("Authorization", bearer(bobToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(4))
            .andExpect(jsonPath("$.data[0].id").value(recentPostId))
            .andExpect(jsonPath("$.data[1].id").value(monthPostId))
            .andExpect(jsonPath("$.data[2].id").value(seasonPostId))
            .andExpect(jsonPath("$.data[3].id").value(oldPostId));
    }

    private void makeFriends(String requesterToken, String targetUsername, String accepterToken) throws Exception {
        sendFriendRequest(requesterToken, targetUsername, "加个好友");
        long requestId = latestIncomingRequestId(accepterToken);
        mockMvc.perform(post("/api/friends/requests/{requestId}/accept", requestId)
                .header("Authorization", bearer(accepterToken)))
            .andExpect(status().isOk());
    }

    private long createMoment(String token, String content, List<String> imageUrls) throws Exception {
        return createMoment(token, content, imageUrls, null, null);
    }

    private long createMoment(
        String token,
        String content,
        List<String> imageUrls,
        String audienceMode,
        List<Long> audienceUserIds
    ) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("content", content);
        payload.put("imageUrls", imageUrls);
        if (audienceMode != null) {
            payload.put("audienceMode", audienceMode);
        }
        if (audienceUserIds != null) {
            payload.put("audienceUserIds", audienceUserIds);
        }
        MvcResult result = mockMvc.perform(post("/api/moments")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    private long authorId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/users/me")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    private void sendFriendRequest(String token, String targetUsername, String verifyMessage) throws Exception {
        mockMvc.perform(post("/api/friends/requests")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "targetUsername", targetUsername,
                    "verifyMessage", verifyMessage))))
            .andExpect(status().isOk());
    }

    private long latestIncomingRequestId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/friends/requests")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path(0).path("id").asLong();
    }

    private long firstFriendshipId(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/friends")
                .header("Authorization", bearer(token)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path(0).path("friendshipId").asLong();
    }

    private void updateMomentCreatedAt(long postId, LocalDateTime createdAt) {
        jdbcTemplate.update("update moment_posts set created_at = ? where id = ?", createdAt, postId);
    }

    private void updateMomentVisibility(String token, String visibilityWindow) throws Exception {
        mockMvc.perform(patch("/api/users/me")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("momentVisibilityWindow", visibilityWindow))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.momentVisibilityWindow").value(visibilityWindow));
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
