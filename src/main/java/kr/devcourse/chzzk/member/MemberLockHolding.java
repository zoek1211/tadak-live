package kr.devcourse.chzzk.member;

/** 회원 행을 쥐는 트랜잭션의 시간 한도(#191). {@link MemberRepository#lockById}만 쓴다. */
interface MemberLockHolding {

    /** 지금 트랜잭션에 한도를 건다. 이미 걸려 있으면 처음 건 때부터 센다. 트랜잭션이 끝나면 함께 풀린다. */
    void limitCurrentTransaction();
}
