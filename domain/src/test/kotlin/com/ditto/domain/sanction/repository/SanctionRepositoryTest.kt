package com.ditto.domain.sanction.repository

import com.ditto.domain.sanction.SanctionFixture
import com.ditto.domain.sanction.entity.SanctionOrigin
import com.ditto.domain.support.IntegrationTest
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime
import javax.sql.DataSource

class SanctionRepositoryTest(
    private val sanctionRepository: SanctionRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    "countStrikesByMemberId" - {
        "회원마다 countStrikes 와 같은 기준으로 세고, 셀 제재가 없는 회원은 뺀다" {
            repeat(2) { sanctionRepository.save(SanctionFixture.create(memberId = 1L)) }
            val lifted = sanctionRepository.save(SanctionFixture.create(memberId = 1L))
            sanctionRepository.liftIfActive(lifted.id, LocalDateTime.of(2026, 7, 14, 0, 0))
            sanctionRepository.save(SanctionFixture.create(memberId = 2L, origin = SanctionOrigin.FALSE_REPORT))
            sanctionRepository.save(SanctionFixture.create(memberId = 9L))

            sanctionRepository.countStrikesByMemberId(listOf(1L, 2L, 3L)) shouldBe mapOf(1L to 2)
            sanctionRepository.countStrikes(1L) shouldBe 2L
            sanctionRepository.countStrikes(2L) shouldBe 0L
        }
    }
})
