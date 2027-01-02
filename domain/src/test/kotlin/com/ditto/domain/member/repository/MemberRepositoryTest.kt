package com.ditto.domain.member.repository

import com.ditto.domain.member.MemberFixture
import com.ditto.domain.member.entity.MemberStatus
import com.ditto.domain.support.IntegrationTest
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import javax.sql.DataSource

class MemberRepositoryTest(
    private val memberRepository: MemberRepository,
    dataSource: DataSource,
) : IntegrationTest(dataSource, {

    fun save(nickname: String, status: MemberStatus) =
        memberRepository.save(
            MemberFixture.create(nickname = nickname, email = "$nickname@ditto.pics", status = status),
        )

    "findAllIdsByStatus" - {
        "해당 상태인 회원의 ID 만 돌려준다" {
            val active = listOf(save("a", MemberStatus.ACTIVE), save("b", MemberStatus.ACTIVE))
            save("left", MemberStatus.LEFT)
            save("pending", MemberStatus.PENDING)

            memberRepository.findAllIdsByStatus(MemberStatus.ACTIVE).toSet() shouldBe active.map { it.id }.toSet()
        }

        "해당 상태인 회원이 없으면 빈 목록이다" {
            save("left", MemberStatus.LEFT)

            memberRepository.findAllIdsByStatus(MemberStatus.ACTIVE).shouldBeEmpty()
        }
    }

    "findLatestMembersWithCursor" - {
        "최근 가입 순으로 size 명까지, cursor 를 주면 그보다 먼저 가입한 회원부터 돌려준다" {
            val members = listOf("a", "b", "c").map { save(it, MemberStatus.ACTIVE) }

            val firstPage = memberRepository.findLatestMembersWithCursor(status = null, cursor = null, size = 2)
            val secondPage = memberRepository.findLatestMembersWithCursor(status = null, cursor = firstPage.last().id, size = 2)

            firstPage.map { it.id } shouldBe listOf(members[2].id, members[1].id)
            secondPage.map { it.id } shouldBe listOf(members[0].id)
        }

        "상태를 주면 그 상태인 회원만 돌려준다" {
            save("active", MemberStatus.ACTIVE)
            val banned = save("banned", MemberStatus.BANNED)

            memberRepository.findLatestMembersWithCursor(MemberStatus.BANNED, cursor = null, size = 10)
                .map { it.id } shouldBe listOf(banned.id)
        }
    }
})
