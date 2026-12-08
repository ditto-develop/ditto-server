package com.ditto.api.system

import com.ditto.api.support.RestDocsTest
import com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document
import com.epages.restdocs.apispec.ResourceDocumentation.resource
import com.epages.restdocs.apispec.ResourceSnippetParameters
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class FeatureFlagControllerTest : RestDocsTest() {

    @Test
    @DisplayName("JWT 없이 API Key 만으로 요청한 플래그의 켜짐 여부를 조회한다 — 모르는 키는 false, 공개를 마쳐 지운 키는 true")
    fun getFeatureFlags() {
        mockMvc.perform(
            get("/api/v1/feature-flags")
                .param("keys", "SECRET_MATCHING")
                .param("keys", "RECORDS")
                .param("keys", "NOT_YET_DEFINED")
                .withApiKey(),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.flags.SECRET_MATCHING").value(true))
            .andExpect(jsonPath("$.data.flags.RECORDS").value(true))
            .andExpect(jsonPath("$.data.flags.NOT_YET_DEFINED").value(false))
            .andExpect(jsonPath("$.data.flags.length()").value(3))
            .andDo(
                document(
                    "feature-flags",
                    preprocessRequest(prettyPrint()),
                    preprocessResponse(prettyPrint()),
                    resource(
                        ResourceSnippetParameters.builder()
                            .tag("System")
                            .summary("서버 기능 플래그 조회")
                            .description(
                                "어드민(시스템 → 기능 플래그)에서 켜고 끄는 서버 기능 플래그 중 요청한 키의 켜짐 여부를 조회합니다. " +
                                    "X-API-Key 만 필요하고 JWT 는 필요 없습니다(로그인 전에도 호출). " +
                                    "응답에는 요청한 키만 들어 있습니다. 서버에 정의되지 않은 키와 한 번도 켠 적 없는 키는 false 입니다(오류 아님). " +
                                    "공개를 마쳐 지운 키(RECORDS, QUIZ_CHAT, SECRET_MATCHING)는 늘 true 입니다 — 옛 빌드의 화면이 기능을 잃지 않게 합니다. " +
                                    "keys 가 없거나 비었거나, 20개를 넘거나, 50자를 넘거나 [A-Z0-9_] 밖의 글자가 있으면 400(0001) 입니다. " +
                                    "서버는 인스턴스마다 1분 캐시해 읽으므로 어드민에서 바꾼 값이 최대 1분 늦게 보일 수 있습니다.",
                            )
                            .queryParameters(
                                parameterWithName("keys").description("조회할 플래그 키. 반복(keys=A&keys=B) 또는 쉼표(keys=A,B). 앞뒤 공백·중복은 무시. 최대 20개"),
                            )
                            .responseFields(
                                fieldWithPath("success").description("성공 여부"),
                                fieldWithPath("data.flags").description("요청한 플래그 키 → 켜짐 여부"),
                                fieldWithPath("data.flags.SECRET_MATCHING").description("예: 공개를 마쳐 지운 키 — 늘 true"),
                                fieldWithPath("data.flags.RECORDS").description("예: 공개를 마쳐 지운 키 — 늘 true"),
                                fieldWithPath("data.flags.NOT_YET_DEFINED").description("예: 서버에 없는 키 — false"),
                                fieldWithPath("error").description("에러 정보 (성공 시 null)").optional(),
                            )
                            .build(),
                    ),
                ),
            )
    }

    @Test
    @DisplayName("쉼표로 묶어 보내도 되고, 공백과 중복은 지우며, JWT 를 함께 보내도 같다")
    fun commaSeparatedKeysWithJwt() {
        mockMvc.perform(
            get("/api/v1/feature-flags")
                .param("keys", " SECRET_MATCHING ,NOT_YET_DEFINED,SECRET_MATCHING")
                .withApiKey()
                .withBearerToken(),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.flags.length()").value(2))
            .andExpect(jsonPath("$.data.flags.SECRET_MATCHING").value(true))
            .andExpect(jsonPath("$.data.flags.NOT_YET_DEFINED").value(false))
    }

    @Test
    @DisplayName("keys 가 없거나 비어 있으면 0001 이다")
    fun missingKeys() {
        mockMvc.perform(get("/api/v1/feature-flags").withApiKey())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.error.code").value("0001"))
        mockMvc.perform(get("/api/v1/feature-flags").param("keys", " , ").withApiKey())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.error.code").value("0001"))
    }

    @Test
    @DisplayName("키 모양이 enum 이름이 아니거나 너무 많으면 0001 이다")
    fun invalidKeys() {
        listOf("records", "QUIZ-CHAT", "A".repeat(51)).forEach { key ->
            mockMvc.perform(get("/api/v1/feature-flags").param("keys", key).withApiKey())
                .andExpect(jsonPath("$.error.code").value("0001"))
        }
        val tooMany = (1..21).joinToString(",") { "K$it" }
        mockMvc.perform(get("/api/v1/feature-flags").param("keys", tooMany).withApiKey())
            .andExpect(jsonPath("$.error.code").value("0001"))
    }

    @Test
    @DisplayName("API Key 가 없으면 401 이다")
    fun getFeatureFlagsWithoutApiKey() {
        mockMvc.perform(get("/api/v1/feature-flags").param("keys", "SECRET_MATCHING"))
            .andExpect(status().isUnauthorized)
    }
}
