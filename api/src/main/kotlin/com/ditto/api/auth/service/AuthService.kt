package com.ditto.api.auth.service

import com.ditto.api.auth.dto.TokenRefreshResult
import com.ditto.api.config.auth.JwtTokenProvider
import com.ditto.api.system.ServerTimeProvider
import com.ditto.common.exception.ErrorCode
import com.ditto.common.exception.ErrorException
import com.ditto.common.exception.WarnException
import com.ditto.domain.member.repository.MemberRepository
import com.ditto.domain.refreshtoken.entity.RefreshToken
import com.ditto.domain.refreshtoken.repository.RefreshTokenRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

@Service
class AuthService(
    private val jwtTokenProvider: JwtTokenProvider,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val memberRepository: MemberRepository,
    private val serverTimeProvider: ServerTimeProvider,
) {

    @Transactional
    fun createRefreshToken(memberId: Long): RefreshToken {
        val token = jwtTokenProvider.generateRefreshToken()
        val expiresAt = jwtTokenProvider.createRefreshTokenExpiresAt()
        val refreshToken = RefreshToken.create(
            memberId = memberId,
            token = token,
            expiresAt = expiresAt,
        )
        return refreshTokenRepository.save(refreshToken)
    }

    @Transactional
    fun logout(memberId: Long) {
        refreshTokenRepository.deleteAllByMemberId(memberId)
    }

    @Transactional
    fun refresh(refreshToken: String): TokenRefreshResult {
        // 서버 잘못이 아니다 — 로그아웃·쿠키 삭제·이미 회전된 토큰이면 정상적으로 도달한다.
        // ErrorException 이면 스택트레이스가 ERROR 로 남아 진짜 장애처럼 보인다.
        val existedRefreshToken = refreshTokenRepository.findByToken(refreshToken)
            ?: throw WarnException(ErrorCode.REFRESH_TOKEN_NOT_FOUND)

        val now = LocalDateTime.now()
        if (existedRefreshToken.isExpired(now)) {
            throw WarnException(ErrorCode.REFRESH_TOKEN_EXPIRED)
        }

        val member = memberRepository.findById(existedRefreshToken.memberId)
            .orElseThrow { ErrorException(ErrorCode.UNAUTHORIZED_ERROR) }

        // 제재 회원의 재발급 우회 봉쇄 — refresh 경로는 JWT 필터를 지나지 않는다.
        // (세션 전량 회수는 제재 적용 트랜잭션의 몫)
        if (member.isLeft()) {
            throw WarnException(ErrorCode.MEMBER_LEFT)
        }
        if (member.isBanned()) {
            throw WarnException(ErrorCode.MEMBER_BANNED)
        }
        if (member.isSuspendedAt(serverTimeProvider.now())) {
            throw WarnException(ErrorCode.MEMBER_SUSPENDED)
        }

        // 만료 토큰 정리(회원 범위 잠금)를 토큰 행 잠금보다 먼저 한다. 반대면 같은 회원의 다른 refresh·로그아웃과 교착할 수 있다.
        refreshTokenRepository.deleteExpiredByMemberId(member.id, now)
        refreshTokenRepository.findWithLockById(existedRefreshToken.id)
            ?: throw WarnException(ErrorCode.REFRESH_TOKEN_NOT_FOUND)
        val supersededCount = refreshTokenRepository.deleteSupersededBy(existedRefreshToken)

        val newAccessToken = jwtTokenProvider.generateAccessToken(member.id, member.role)
        val newRefreshToken = createRotatedRefreshToken(existedRefreshToken)
        // 토큰 값은 남기지 않는다. 같은 usedTokenId 가 두 번 이상 보이면 회전 응답을 놓친 기기가 다시 온 것이다.
        // usedTokenAgeH 는 기기가 마지막으로 회전한 뒤 지난 시간이다. 168(7일)을 넘는 성공이 보이면 iOS 7일 쿠키 제한이 풀린 것이다(ADR 0067).
        logger.info {
            "refresh 회전: memberId=${member.id} usedTokenId=${existedRefreshToken.id} " +
                "previousTokenId=${existedRefreshToken.previousTokenId} newTokenId=${newRefreshToken.id} " +
                "supersededCount=$supersededCount " +
                "usedTokenAgeH=${Duration.between(existedRefreshToken.createdAt, now).toHours()}"
        }

        return TokenRefreshResult(
            accessToken = newAccessToken,
            refreshToken = newRefreshToken.token,
        )
    }

    private fun createRotatedRefreshToken(previous: RefreshToken): RefreshToken = refreshTokenRepository.save(
        previous.rotate(
            newToken = jwtTokenProvider.generateRefreshToken(),
            newExpiresAt = jwtTokenProvider.createRefreshTokenExpiresAt(),
        ),
    )

    companion object {
        private val logger = KotlinLogging.logger {}
    }
}
