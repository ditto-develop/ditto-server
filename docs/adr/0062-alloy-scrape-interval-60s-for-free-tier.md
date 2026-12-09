# ADR 0062 — 메트릭 수집 주기를 60초로 둬 Grafana Cloud 무료 한도 안에 둔다

- 상태: Accepted (2026-12-09)
- 근거: discussion(Grafana Cloud "reached your free tier limit for Metrics" 경고), 이슈 #417

## Context

API 메트릭은 같은 태스크의 Alloy 사이드카가 `/actuator/prometheus` 를 긁어 Grafana Cloud 로 보낸다(`.aws/alloy/config.alloy`). 무료 한도는 시리즈 10,000개이고 시리즈당 **분당 1회** 수집까지 포함된다. 수집 주기가 15초(분당 4회)라 과금 시리즈가 활성 시리즈 × 4 로 잡혔다. 과금은 한 시점 값이 아니라 기간 중 높은 쪽을 따르므로 7일 최대 활성 시리즈 2,850 × 4 ≈ 11,400 이 과금 시리즈 11,512(2026-12-09, 30일 최대 12,039)와 맞는다. 같은 시각 활성 시리즈는 2,032였다.

실제 수집을 거부하는 한도(활성 시리즈 15,000, 초당 1,500 샘플)와는 거리가 멀어 데이터는 빠지지 않았다. 다른 길로 시리즈 자체를 줄이는 방법(쓰지 않는 `spring_data_repository_*` 등을 버리기)도 있지만, 지금 원인은 시리즈 수가 아니라 수집 횟수다.

## Decision

- `scrape_interval` 을 60초로 둔다. 과금 시리즈가 활성 시리즈 수와 같아져 무료 한도 안에 든다.
- Grafana 알림 규칙(Mimir ruler `ditto/ditto-api`)과 대시보드 `ditto-api` 는 `[5m]` 이상 구간만 쓴다. 구간 안에 샘플이 5개 이상이라 `rate()` 가 그대로 동작한다. 앞으로 규칙이나 패널을 더할 때도 구간을 2분 이상(샘플 2개 이상)으로 둔다.
- 확인 방법(2026-12-09): 둘 다 코드 밖(Grafana Cloud)에 있어 API 로 꺼내 봤다. ruler `ditto` 네임스페이스와 대시보드 JSON 의 범위 구간은 `[5m]`·`[10m]`·`[1h]`·`[24h]` 뿐이고 `$__rate_interval` 은 없다. 데이터소스 `grafanacloud-prom` 의 Scrape interval 설정은 이미 60s 다.

## Consequences

- 얻음: 무료 한도 안에서 지금 메트릭을 그대로 본다.
- 비용: 그래프와 알림이 1분 단위로 거칠어진다. 순간값 게이지(웹소켓 세션 수·실행기 큐 길이·힙 사용량)는 1분 사이의 튐이 덜 보인다. 타이머의 `_max` 는 Micrometer 가 2분 동안 최대값을 들고 있어 그대로 잡힌다. 알림이 켜지기까지 최대 1분이 더 걸릴 수 있다.
- 배포 뒤 확인: `count_over_time(up{job="prometheus.scrape.ditto_api"}[10m])` 이 약 10(이전 약 40)이면 60초로 돈다. 과금 시리즈(`grafanacloud_org_metrics_billable_series`, 데이터소스 `grafanacloud-usage`)는 기간 최대값을 따라 바로 내려가지 않고 며칠에 걸쳐 내려온다 — 그 사이 무료 한도 경고가 계속 보일 수 있다.
- 후속: 활성 시리즈가 10,000에 가까워지면 이 주기가 아니라 시리즈 수를 줄여야 한다(쓰지 않는 메트릭 drop).

## Links

- 핵심 파일: `.aws/alloy/config.alloy`, `.github/workflows/cd.yml`(Alloy 이미지를 매 배포마다 다시 굽는다)
