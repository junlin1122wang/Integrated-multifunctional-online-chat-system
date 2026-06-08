package com.chat.im.friend;

import com.chat.im.common.enums.FriendRequestStatus;
import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FriendRequestRepository extends JpaRepository<FriendRequest, Long> {

    List<FriendRequest> findByToUserOrderByCreatedAtDesc(User toUser);

    List<FriendRequest> findByFromUserOrderByCreatedAtDesc(User fromUser);

    Optional<FriendRequest> findByFromUserAndToUserAndStatus(User fromUser, User toUser, FriendRequestStatus status);

    boolean existsByFromUserAndToUserAndStatus(User fromUser, User toUser, FriendRequestStatus status);
}
