package com.chat.im.moment;

import com.chat.im.user.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MomentDraftRepository extends JpaRepository<MomentDraft, Long> {

    Optional<MomentDraft> findByAuthor(User author);

    void deleteByAuthor(User author);
}
