package com.chat.im.moment;

import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MomentLikeRepository extends JpaRepository<MomentLike, Long> {

    @EntityGraph(attributePaths = "user")
    List<MomentLike> findByPostIdInOrderByCreatedAtAsc(List<Long> postIds);

    @EntityGraph(attributePaths = "user")
    List<MomentLike> findByPostIdOrderByCreatedAtAsc(Long postId);

    Optional<MomentLike> findByPostIdAndUser(Long postId, User user);

    @EntityGraph(attributePaths = {"user", "post"})
    List<MomentLike> findByPostAuthorAndUserIdNotAndPostDeletedFalseOrderByCreatedAtDesc(User author, Long userId);

    long countByPostId(Long postId);

    void deleteByPostId(Long postId);
}
