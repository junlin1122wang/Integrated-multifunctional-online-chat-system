package com.chat.im.friend;

import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FriendGroupRepository extends JpaRepository<FriendGroup, Long> {

    List<FriendGroup> findByUserOrderBySortOrderAscIdAsc(User user);

    Optional<FriendGroup> findByIdAndUser(Long id, User user);

    boolean existsByUserAndGroupName(User user, String groupName);
}
