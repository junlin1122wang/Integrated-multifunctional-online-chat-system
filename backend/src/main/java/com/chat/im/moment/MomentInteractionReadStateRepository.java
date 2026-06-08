package com.chat.im.moment;

import com.chat.im.user.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MomentInteractionReadStateRepository extends JpaRepository<MomentInteractionReadState, Long> {

    Optional<MomentInteractionReadState> findByUser(User user);
}
