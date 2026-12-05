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
    // previous_token_id 인덱스로 바로 지우면 빈 구간까지 잠가 다른 회원의 refresh 와 교착할 수 있어, 형제 토큰은 먼저 고르고 PK로 지운다.
    override fun deleteSupersededBy(usedToken: RefreshToken): Long {
        val previousTokenId = usedToken.previousTokenId ?: return 0

        val siblingTokenIds = queryFactory
            .select(refreshToken.id)
            .from(refreshToken)
            .where(
                refreshToken.previousTokenId.eq(previousTokenId),
                refreshToken.id.ne(usedToken.id),
            )
            .fetch()

        return queryFactory
            .delete(refreshToken)
            .where(refreshToken.id.`in`(siblingTokenIds + previousTokenId))
            .execute()
    }
}
