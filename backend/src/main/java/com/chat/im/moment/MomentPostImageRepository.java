package com.chat.im.moment;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MomentPostImageRepository extends JpaRepository<MomentPostImage, Long> {

    List<MomentPostImage> findByPostIdInOrderBySortOrderAscIdAsc(List<Long> postIds);

    List<MomentPostImage> findByPostIdOrderBySortOrderAscIdAsc(Long postId);

    void deleteByPostId(Long postId);
}
