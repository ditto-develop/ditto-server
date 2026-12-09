# ADR 0062 — 메트릭 수집 주기를 60초로 둬 Grafana Cloud 무료 한도 안에 둔다

- 상태: Accepted (2026-12-09)
- 근거: discussion(Grafana Cloud "reached your free tier limit for Metrics" 경고), 이슈 #417

## Context

API 메트릭은 같은 태스크의 Alloy 사이드카가 `/actuator/prometheus` 를 긁어 Grafana Cloud 로 보낸다(`.aws/alloy/config.alloy`). 무료 한도는 시리즈 10,000개이고 시리즈당 **분당 1회** 수집까지 포함된다. 수집 주기가 15초(분당 4회)라 과금 시리즈가 실제 활성 시리즈의 약 4배로 잡혔다. 2026-12-09 기준 활성 시리즈는 2,032(7일 최대 2,850)였지만 과금 시리즈는 11,512(30일 최대 12,039)로 한도를 넘었다.

실제 수집을 거부하는 한도(활성 시리즈 15,000, 초당 1,500 샘플)와는 거리가 멀어 데이터는 빠지지 않았다. 다른 길로 시리즈 자체를 줄이는 방법(쓰지 않는 `spring_data_repository_*` 등을 버리기)도 있지만, 지금 원인은 시리즈 수가 아니라 수집 횟수다.

## Decision

- `scrape_interval` 을 60초로 둔다. 과금 시리즈가 활성 시리즈 수와 같아져 무료 한도 안에 든다.
- Grafana 알림 규칙(Mimir ruler `ditto/ditto-api`)과 대시보드 `ditto-api` 는 `[5m]` 이상 구간만 쓴다. 구간 안에 샘플이 5개 이상이라 `rate()` 가 그대로 동작한다. 앞으로 규칙이나 패널을 더할 때도 구간을 2분 이상(샘플 2개 이상)으로 둔다.

## Consequences

- 얻음: 무료 한도 안에서 지금 메트릭을 그대로 본다.
- 비용: 그래프와 알림이 1분 단위로 거칠어진다. 짧은 순간의 튐(15초 안쪽)은 `_max` 게이지에서 덜 보인다. 알림이 켜지기까지 최대 1분이 더 걸릴 수 있다.
- 후속: 활성 시리즈가 10,000에 가까워지면 이 주기가 아니라 시리즈 수를 줄여야 한다(쓰지 않는 메트릭 drop).

## Links

- 핵심 파일: `.aws/alloy/config.alloy`, `.github/workflows/cd.yml`(Alloy 이미지를 매 배포마다 다시 굽는다)
