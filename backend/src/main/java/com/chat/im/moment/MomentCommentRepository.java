package com.chat.im.moment;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MomentCommentRepository extends JpaRepository<MomentComment, Long> {

    @EntityGraph(attributePaths = "author")
    List<MomentComment> findByPostIdInOrderByCreatedAtAsc(List<Long> postIds);

    @EntityGraph(attributePaths = "author")
    List<MomentComment> findByPostIdOrderByCreatedAtAsc(Long postId);

    @EntityGraph(attributePaths = {"author", "post", "post.author"})
    Optional<MomentComment> findByIdAndPostId(Long id, Long postId);

    @EntityGraph(attributePaths = {"author", "post"})
    List<MomentComment> findByPostAuthorAndAuthorIdNotAndPostDeletedFalseOrderByCreatedAtDesc(
        com.chat.im.user.User postAuthor,
        Long authorId
    );

    void deleteByPostId(Long postId);
}
