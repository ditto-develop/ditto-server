package com.ditto.domain.refreshtoken.repository

import com.ditto.domain.refreshtoken.entity.RefreshToken
import com.ditto.domain.refreshtoken.repository.querydsl.RefreshTokenRepositoryCustom
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

interface RefreshTokenRepository : JpaRepository<RefreshToken, Long>, RefreshTokenRepositoryCustom {

    fun findByMemberIdIn(memberIds: Collection<Long>): List<RefreshToken>
    fun findByToken(token: String): RefreshToken?

    // 잠그지 않고 읽은 토큰이 그 사이 로그아웃 등으로 지워졌는지 최신 상태로 다시 본다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    fun findWithLockById(id: Long): RefreshToken?
}
