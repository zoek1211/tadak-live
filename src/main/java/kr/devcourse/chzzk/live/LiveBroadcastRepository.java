package kr.devcourse.chzzk.live;

import java.util.List;
import java.time.Instant;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LiveBroadcastRepository extends JpaRepository<LiveBroadcast, Long> {

    /** 방송 목록 순서: 방송 중이 먼저, 그다음 종료. 각 그룹은 최신순. */
    @Query("""
            select b from LiveBroadcast b
            order by case when b.status = kr.devcourse.chzzk.live.LiveStatus.ON_AIR then 0 else 1 end,
                     b.startedAt desc, b.id desc
            """)
    List<LiveBroadcast> findAllInListOrder();

    List<LiveBroadcast> findAllByStatus(LiveStatus status);

    /** 이 상태의 라이브를 목록 순서(최신순, 같은 시각이면 나중에 만든 것 먼저)로. 웹 목록이 방송 중만 읽을 때 쓴다. */
    List<LiveBroadcast> findAllByStatusOrderByStartedAtDescIdDesc(LiveStatus status);

    boolean existsByOwnerIdAndStatus(Long ownerId, LiveStatus status);

    /**
     * 이 회원의 이 상태 라이브를 최신순으로 한 쪽만. 내 라이브 기록 화면이 끝난 라이브를 읽을 때 쓴다(#144, #146).
     * 같은 시각이면 번호로 순서를 정한다: 순서가 흔들리면 쪽 사이에서 라이브가 겹치거나 빠진다.
     * Slice 는 한 행을 더 읽어 다음 쪽이 있는지만 알아내므로 전체 개수를 세지 않는다.
     */
    Slice<LiveBroadcast> findByOwnerIdAndStatusOrderByStartedAtDescIdDesc(Long ownerId, LiveStatus status, Pageable page);

    /** 이 회원의 이 상태 라이브 수. 내용이 있는 마지막 쪽을 찾을 때만 쓴다(#146). */
    long countByOwnerIdAndStatus(Long ownerId, LiveStatus status);

    /** 이 회원이 소유한 라이브 방송(방송 중·종료 모두, 회원 탈퇴 정리용). */
    List<LiveBroadcast> findAllByOwnerId(Long ownerId);

    /** 방송 중이면 종료로 바꾼다(조건부 갱신이라 동시에 불러도 한 번만 1을 돌려준다). */
    @Modifying(clearAutomatically = true)
    @Query("update LiveBroadcast b set b.status = kr.devcourse.chzzk.live.LiveStatus.ENDED, b.endedAt = :now "
            + "where b.id = :id and b.status = kr.devcourse.chzzk.live.LiveStatus.ON_AIR")
    int endIfOnAir(@Param("id") Long id, @Param("now") Instant now);
}
