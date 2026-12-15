package kr.devcourse.chzzk.comment;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface CommentRepository extends JpaRepository<Comment, Long> {

    @Query("""
            select c from Comment c join fetch c.author
            where c.kind = :kind and c.broadcastId = :broadcastId
            order by c.createdAt asc, c.id asc
            """)
    List<Comment> findOldestFirst(BroadcastKind kind, Long broadcastId);

    @Modifying
    @Query("delete from Comment c where c.kind = :kind and c.broadcastId = :broadcastId")
    void deleteByBroadcast(BroadcastKind kind, Long broadcastId);

    /** 회원이 쓴 댓글을 모두 지운다(회원 탈퇴). 한 번의 delete 문이라 댓글이 많아도 행마다 조회하지 않는다. */
    @Modifying
    @Query("delete from Comment c where c.author.id = :memberId")
    void deleteByAuthor(Long memberId);
}
