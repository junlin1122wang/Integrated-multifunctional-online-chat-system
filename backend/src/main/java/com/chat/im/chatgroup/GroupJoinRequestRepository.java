package com.chat.im.chatgroup;

import com.chat.im.common.enums.GroupJoinRequestStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupJoinRequestRepository extends JpaRepository<GroupJoinRequest, Long> {

    boolean existsByGroupIdAndApplicantIdAndStatus(Long groupId, Long applicantId, GroupJoinRequestStatus status);

    Optional<GroupJoinRequest> findByGroupIdAndApplicantIdAndStatus(Long groupId, Long applicantId, GroupJoinRequestStatus status);

    List<GroupJoinRequest> findByGroupIdAndStatusOrderByCreatedAtDesc(Long groupId, GroupJoinRequestStatus status);

    List<GroupJoinRequest> findByGroupIdInAndStatusOrderByCreatedAtDesc(Collection<Long> groupIds, GroupJoinRequestStatus status);

    List<GroupJoinRequest> findByApplicantIdOrderByCreatedAtDesc(Long applicantId);

    Optional<GroupJoinRequest> findByIdAndGroupId(Long id, Long groupId);

    void deleteByGroupId(Long groupId);
}
