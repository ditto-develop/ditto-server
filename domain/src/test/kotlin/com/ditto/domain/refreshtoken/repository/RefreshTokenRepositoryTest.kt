package com.ditto.domain.refreshtoken.repository

import com.ditto.domain.refreshtoken.RefreshTokenFixture
import com.ditto.domain.support.IntegrationTest
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime
import javax.sql.DataSource

class RefreshTokenRepositoryTest(
    private val refreshTokenRepository: RefreshTokenRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    "deleteAllByMemberId" - {
        "해당 memberId의 토큰이 모두 삭제된다" {
            refreshTokenRepository.save(RefreshTokenFixture.create(memberId = 1L, token = "token-1"))
            refreshTokenRepository.save(RefreshTokenFixture.create(memberId = 1L, token = "token-2"))
            refreshTokenRepository.save(RefreshTokenFixture.create(memberId = 1L, token = "token-3"))

            refreshTokenRepository.deleteAllByMemberId(1L)

            refreshTokenRepository.findAll().size shouldBe 0
        }

        "다른 memberId의 토큰은 삭제되지 않는다" {
            refreshTokenRepository.save(RefreshTokenFixture.create(memberId = 1L, token = "token-1"))
            refreshTokenRepository.save(RefreshTokenFixture.create(memberId = 2L, token = "token-2"))

            refreshTokenRepository.deleteAllByMemberId(1L)

            val remaining = refreshTokenRepository.findAll()
            remaining.size shouldBe 1
            remaining[0].memberId shouldBe 2L
        }

        "해당 memberId의 토큰이 없어도 예외가 발생하지 않는다" {
            refreshTokenRepository.deleteAllByMemberId(99999L)

            refreshTokenRepository.findAll().size shouldBe 0
        }
    }

    "deleteExpiredByMemberId" - {
        val now = LocalDateTime.of(2026, 9, 29, 12, 0)

        "해당 memberId의 만료된 토큰만 삭제된다" {
            refreshTokenRepository.save(
                RefreshTokenFixture.create(memberId = 1L, token = "expired", expiresAt = now.minusSeconds(1)),
            )
            refreshTokenRepository.save(RefreshTokenFixture.create(memberId = 1L, token = "valid", expiresAt = now))

            refreshTokenRepository.deleteExpiredByMemberId(1L, now)

            refreshTokenRepository.findAll().map { it.token } shouldBe listOf("valid")
        }

        "다른 memberId의 만료된 토큰은 삭제되지 않는다" {
            refreshTokenRepository.save(
                RefreshTokenFixture.create(memberId = 2L, token = "others-expired", expiresAt = now.minusDays(1)),
            )

            refreshTokenRepository.deleteExpiredByMemberId(1L, now)

            refreshTokenRepository.findAll().map { it.token } shouldBe listOf("others-expired")
        }
    }

    "deleteSupersededBy" - {
        val expiresAt = LocalDateTime.of(2026, 12, 19, 0, 0)

        "회전 전 토큰과 형제 토큰을 지우고 쓰인 토큰은 남긴다" {
            val previous = refreshTokenRepository.save(RefreshTokenFixture.create(token = "previous"))
            refreshTokenRepository.save(previous.rotate(newToken = "lost", newExpiresAt = expiresAt))
            val used = refreshTokenRepository.save(previous.rotate(newToken = "used", newExpiresAt = expiresAt))

            val deletedCount = refreshTokenRepository.deleteSupersededBy(used)

            deletedCount shouldBe 2L
            refreshTokenRepository.findAll().map { it.token } shouldBe listOf("used")
        }

        "쓰인 토큰에서 회전한 새 토큰은 남긴다" {
            val previous = refreshTokenRepository.save(RefreshTokenFixture.create(token = "previous"))
            val used = refreshTokenRepository.save(previous.rotate(newToken = "used", newExpiresAt = expiresAt))
            refreshTokenRepository.save(used.rotate(newToken = "next", newExpiresAt = expiresAt))

            refreshTokenRepository.deleteSupersededBy(used)

            refreshTokenRepository.findAll().map { it.token }.sorted() shouldBe listOf("next", "used")
        }

        "다른 회전 전 토큰에서 나온 토큰은 지우지 않는다" {
            val previous = refreshTokenRepository.save(RefreshTokenFixture.create(token = "previous"))
            val otherPrevious = refreshTokenRepository.save(RefreshTokenFixture.create(token = "other-previous"))
            val used = refreshTokenRepository.save(previous.rotate(newToken = "used", newExpiresAt = expiresAt))
            refreshTokenRepository.save(otherPrevious.rotate(newToken = "other-rotated", newExpiresAt = expiresAt))

            refreshTokenRepository.deleteSupersededBy(used)

            refreshTokenRepository.findAll().map { it.token }.sorted() shouldBe
                listOf("other-previous", "other-rotated", "used")
        }

        "로그인으로 발급한 토큰이면 아무것도 지우지 않는다" {
            val loginToken = refreshTokenRepository.save(RefreshTokenFixture.create(token = "login"))
            refreshTokenRepository.save(RefreshTokenFixture.create(token = "another-login"))

            val deletedCount = refreshTokenRepository.deleteSupersededBy(loginToken)

            deletedCount shouldBe 0L
            refreshTokenRepository.findAll().map { it.token }.sorted() shouldBe listOf("another-login", "login")
        }
    }
})
