package com.chat.im.friend;

import com.chat.im.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    List<Friendship> findByOwner(User owner);

    Optional<Friendship> findByOwnerAndFriend(User owner, User friend);

    Optional<Friendship> findByIdAndOwner(Long id, User owner);

    void deleteByOwnerAndFriend(User owner, User friend);
}
