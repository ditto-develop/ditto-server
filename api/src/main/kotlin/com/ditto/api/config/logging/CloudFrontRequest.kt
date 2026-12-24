package com.ditto.api.config.logging

import jakarta.servlet.http.HttpServletRequest

/** CloudFront 가 오리진(ALB)으로 보내는 모든 요청에 붙이는 헤더. */
private const val CLOUDFRONT_ID_HEADER = "X-Amz-Cf-Id"

/**
 * 이 요청이 CloudFront(`ditto.pics`)를 거쳐 왔는지. 아니면 `api.ditto.pics`(ALB)로 바로 온 것이다.
 *
 * 클라이언트가 헤더를 직접 붙여 꾸밀 수 있으므로 권한 판단에 쓰지 않는다. 로그 표시와, 틀려도 해가 없는 쿠키 정리에만 쓴다(ADR 0067).
 */
fun HttpServletRequest.isViaCloudFront(): Boolean = getHeader(CLOUDFRONT_ID_HEADER) != null
