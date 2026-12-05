package com.ditto.domain.refreshtoken.entity

import com.ditto.domain.refreshtoken.RefreshTokenFixture
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime

class RefreshTokenTest : FreeSpec(
    {
        "RefreshToken 생성" - {
            "create로 RefreshToken을 생성할 수 있다" {
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "test-token",
                    expiresAt = LocalDateTime.of(2026, 4, 12, 0, 0),
                )

                refreshToken.memberId shouldBe 1L
                refreshToken.token shouldBe "test-token"
                refreshToken.expiresAt shouldBe LocalDateTime.of(2026, 4, 12, 0, 0)
            }
        }

        "RefreshToken 만료 확인" - {
            "만료 시간이 지났으면 isExpired는 true를 반환한다" {
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "expired-token",
                    expiresAt = LocalDateTime.of(2026, 3, 1, 0, 0),
                )

                refreshToken.isExpired(LocalDateTime.of(2026, 3, 2, 0, 0)) shouldBe true
            }

            "만료 시간이 지나지 않았으면 isExpired는 false를 반환한다" {
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "valid-token",
                    expiresAt = LocalDateTime.of(2026, 4, 12, 0, 0),
                )

                refreshToken.isExpired(LocalDateTime.of(2026, 3, 29, 0, 0)) shouldBe false
            }

            "만료 시간과 정확히 같으면 만료되지 않은 것으로 판단한다" {
                val expiresAt = LocalDateTime.of(2026, 4, 1, 0, 0)
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "test-token",
                    expiresAt = expiresAt,
                )

                refreshToken.isExpired(expiresAt) shouldBe false
            }
        }

        "RefreshToken 회전" - {
            "같은 회원의 새 토큰을 만들고 회전 전 토큰 ID를 남긴다" {
                val previous = RefreshTokenFixture.create(memberId = 1L, token = "previous-token", id = 7L)

                val rotated = previous.rotate(token = "new-token", expiresAt = LocalDateTime.of(2026, 4, 12, 0, 0))

                rotated.memberId shouldBe 1L
                rotated.token shouldBe "new-token"
                rotated.expiresAt shouldBe LocalDateTime.of(2026, 4, 12, 0, 0)
                rotated.previousTokenId shouldBe 7L
            }

            "회전해도 회전 전 토큰의 만료 시각은 그대로다" {
                val previous = RefreshTokenFixture.create(expiresAt = LocalDateTime.of(2026, 4, 12, 0, 0), id = 7L)

                previous.rotate(token = "new-token", expiresAt = LocalDateTime.of(2026, 4, 20, 0, 0))

                previous.expiresAt shouldBe LocalDateTime.of(2026, 4, 12, 0, 0)
            }

            "로그인으로 발급한 토큰은 회전 전 토큰이 없다" {
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "login-token",
                    expiresAt = LocalDateTime.of(2026, 4, 12, 0, 0),
                )

                refreshToken.previousTokenId shouldBe null
            }
        }

        "RefreshToken 만료 단축" - {
            "만료 시각을 더 이른 시각으로 당긴다" {
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "test-token",
                    expiresAt = LocalDateTime.of(2026, 4, 12, 0, 0),
                )

                refreshToken.shortenExpiry(LocalDateTime.of(2026, 4, 1, 0, 0, 30))

                refreshToken.expiresAt shouldBe LocalDateTime.of(2026, 4, 1, 0, 0, 30)
            }

            "이미 더 이르게 만료되면 늦추지 않는다" {
                val refreshToken = RefreshToken.create(
                    memberId = 1L,
                    token = "test-token",
                    expiresAt = LocalDateTime.of(2026, 4, 1, 0, 0, 10),
                )

                refreshToken.shortenExpiry(LocalDateTime.of(2026, 4, 1, 0, 0, 30))

                refreshToken.expiresAt shouldBe LocalDateTime.of(2026, 4, 1, 0, 0, 10)
            }
        }
    },
)
