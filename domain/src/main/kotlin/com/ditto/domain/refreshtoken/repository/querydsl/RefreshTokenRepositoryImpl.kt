package com.ditto.domain.refreshtoken.repository.querydsl

import com.ditto.domain.refreshtoken.entity.QRefreshToken.refreshToken
import com.ditto.domain.refreshtoken.entity.RefreshToken
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Transactional
class RefreshTokenRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : RefreshTokenRepositoryCustom {

    override fun deleteAllByMemberId(memberId: Long) {
        queryFactory
            .delete(refreshToken)
            .where(refreshToken.memberId.eq(memberId))
            .execute()
    }

    override fun deleteExpiredByMemberId(memberId: Long, now: LocalDateTime) {
        queryFactory
            .delete(refreshToken)
            .where(
                refreshToken.memberId.eq(memberId),
                refreshToken.expiresAt.lt(now),
            )
            .execute()
    }

    // 새 토큰이 쓰였으면 기기가 회전 응답을 받은 것이다. 회전 전 토큰과, 응답을 못 받아 다시 발급했던 형제 토큰을 지운다.
    // OR 한 문장으로 묶으면 인덱스를 못 타 다른 회원 행까지 잠글 수 있어 PK·인덱스로 나눠 지운다.
    override fun deleteSupersededBy(usedToken: RefreshToken) {
        val previousTokenId = usedToken.previousTokenId ?: return

        queryFactory
            .delete(refreshToken)
            .where(
                refreshToken.previousTokenId.eq(previousTokenId),
                refreshToken.id.ne(usedToken.id),
            )
            .execute()

        queryFactory
            .delete(refreshToken)
            .where(refreshToken.id.eq(previousTokenId))
            .execute()
    }
}
