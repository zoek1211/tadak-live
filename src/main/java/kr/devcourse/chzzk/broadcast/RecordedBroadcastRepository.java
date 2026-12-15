package kr.devcourse.chzzk.broadcast;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecordedBroadcastRepository extends JpaRepository<RecordedBroadcast, Long> {

    List<RecordedBroadcast> findAllByOrderByRegisteredAtDescIdDesc();

    /** 이 회원이 소유한 녹화방송(회원 탈퇴 정리용). */
    List<RecordedBroadcast> findAllByOwnerId(Long ownerId);
}
