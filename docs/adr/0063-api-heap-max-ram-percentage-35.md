# ADR 0063 — API 힙 상한을 태스크 메모리의 35%(약 358MB)로 둔다

- 상태: Accepted (2026-12-09)
- 근거: Grafana 지표(2026-11-25 ~ 12-09), 이슈 #419

## Context

#117 이 `MaxRAMPercentage` 를 미검증 튜닝값이라며 지운 뒤로 힙 상한은 JVM 기본값, 태스크 메모리 1024MB 의 25%(약 256MB)였다([ADR 0050](0050-ecs-image-pinning-and-oom-exit.md)). 그동안 쌓인 지표로 보면 이 상한은 빠듯하다.

- GC 직후 남는 양(`jvm_gc_live_data_size_bytes`)이 평소 110MB 안팎이지만 30일 최대 238MB, 상한의 93%까지 올랐다. 재시작 없이 다시 내려오므로 누수는 아니다.
- G1 Full GC(`G1 Old Generation`, Compaction Pause)가 7일에 3번 났고(12/4 23:25·23:55, 12/5 14:55 KST) 길게는 1.1초 멈췄다. 큰 객체 할당(humongous)도 7일 418번이다.
- 힙 OOM 재시작은 없었다. 2주간 재시작은 모두 배포 시각과 같다.
- 태스크 메모리(CloudWatch `MemoryUtilization`) 일 최대는 70~76%(약 780MB)다. 힙 256MB 외에 Metaspace 약 151MB, 코드 캐시 약 62MB, Alloy 사이드카가 같은 1024MB 를 나눠 쓴다. 컨테이너별 한도는 없다.

## Decision

- `JAVA_TOOL_OPTIONS` 에 `-XX:MaxRAMPercentage=35.0` 을 다시 넣는다. 힙 상한은 약 358MB(+102MB)가 된다. [ADR 0014](0014-ecs-metaspace-heap-rebalance.md) 가 정했던 값과 같다.
- 태스크 메모리(1024MB)는 그대로 둔다. 늘어난 힙을 다 써도 태스크 최대 약 880MB(86%)로 추정한다. 일 최대치를 찍을 때 힙이 상한까지 잡혀(committed) 있었다고 본 계산이다 — 14일간 힙 committed 는 184~257MB 로 대부분 상한 근처였다. G1 은 늘린 힙을 잘 돌려주지 않아 평소 사용량도 약 100MB 올라갈 수 있다.
- 40%(약 410MB)면 남는 메모리가 약 90MB 로 줄어 올리지 않는다.

## Consequences

- 얻음: GC 직후 남는 양의 최대치가 상한의 약 67%로 내려가 Full GC 여유가 생긴다. [ADR 0044](0044-matching-pair-memory.md) 의 매칭 한도도 그만큼 올라간다(추정, 358MB 에서는 재지 않았다).
- 비용: 태스크 안의 남는 메모리가 약 240MB 에서 약 140MB 로 준다. 1024MB 를 넘으면 커널 OOM killer 가 메모리를 가장 많이 쓰는 프로세스, 사실상 API(java)를 죽인다. `ExitOnOutOfMemoryError` 와 달리 힙 OOM 로그 없이 종료 코드 137 로 끝나고, 태스크가 다시 뜨는 동안(약 100초) 서비스가 멈춘다.
- 함께 오르는 것: `MaxDirectMemorySize` 를 따로 정하지 않아 direct 버퍼 상한도 힙 상한과 같이 358MB 가 된다. 14일 최대 사용량은 0.4MB 라 지금은 영향이 없다. G1 내부 자료구조도 힙에 비례해 늘지만 수 MB 수준이다.
- 배포 뒤 확인(1주): 기동 로그(`/ecs/ditto-api`)의 `Picked up JAVA_TOOL_OPTIONS` 에 35.0 이 보이는지, `jvm_memory_max_bytes{id="G1 Old Gen"}` 약 358MB, Full GC 횟수, `jvm_buffer_memory_used_bytes{id="direct"}`, CloudWatch `MemoryUtilization` **Maximum**(Grafana 는 60초 수집이라 순간 최대를 놓친다), ECS 중지 사유의 `OutOfMemoryError: Container killed` 와 종료 코드 137. 86% 를 넘거나 137 이 보이면 태스크 메모리를 2GB 로 올리거나 Alloy 에 `GOMEMLIMIT`·컨테이너 메모리 한도를 둔다.

## Links

- 이슈: #419
- 핵심 파일: `.aws/task-definition.json`(`ditto-api` 의 `JAVA_TOOL_OPTIONS`)
