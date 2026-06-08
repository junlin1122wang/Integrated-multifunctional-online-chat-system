package com.chat.im.moment;

import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MomentPostRepository extends JpaRepository<MomentPost, Long> {

    @EntityGraph(attributePaths = "author")
    List<MomentPost> findByAuthorInAndDeletedFalseOrderByCreatedAtDesc(List<User> authors);

    @EntityGraph(attributePaths = "author")
    List<MomentPost> findByAuthorAndDeletedFalseOrderByCreatedAtDesc(User author);

    @EntityGraph(attributePaths = "author")
    Optional<MomentPost> findByIdAndDeletedFalse(Long id);

    @EntityGraph(attributePaths = "author")
    List<MomentPost> findByAuthorAndPinnedTrueAndDeletedFalse(User author);
}
