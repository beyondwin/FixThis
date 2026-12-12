# 06 · Android 샘플과 연결 표시

[목차](README.md) · [다음 장](07-interaction.md)

[샘플 앱](../../../sample/src/main/java/io/github/beyondwin/fixthis/sample/FixThisStudioApp.kt)은 디버그 도구의 동작을 검증하는 다섯 장면이다. 외부 개발자의 앱에는 맨 아래에 설명하는 작은 연결 표시만 추가된다.

## 공통 구조

390 × 816은 시안 비교용 기준이다. 실제 화면은 가용 폭과 시스템 여백을 사용한다. 시스템 시계, 제스처 바, 기기 외곽은 그리지 않는다. 기본 본문 여백은 좌우 22dp, 위 14dp, 아래 32dp다. 360dp 이하는 좌우 16dp까지 줄인다. 탭 바와 본문 스크롤을 분리한다.

`Home → Queue → Project → Review → Diagnostics` 순서로 같은 폭의 다섯 탭을 둔다. 저장한 탭 이름으로 복원하고 알 수 없는 값이면 Home을 연다. 접근 가능한 이름은 `Home tab` 등 기존 표기를 유지한다. [데모 데이터](../../../sample/src/main/java/io/github/beyondwin/fixthis/sample/model/FixThisDemoData.kt)의 숫자와 내용은 예시다.

## Home · 한눈에 읽는 우선순위

1. FixThis Studio와 Live를 첫 행에, ‘Review work, at a glance’를 보조 문구로 둔다. Project health와 Refresh가 다음 행이다. 현재 Refresh와 Open queue는 검증용 텍스트다. 새 동작은 후속 범위로 둔다.
2. Open feedback은 높이 최소 156dp, 반경 16dp, 왼쪽 안쪽 20dp의 wash 면에 둔다. 28과 +6 today를 왼쪽에 두고 [등고선](01-brand.md)을 오른쪽에 그린다.
3. 12dp 간격의 세 열에 High priority 7 / 3 need owner, Resolved this week 19 / +12%, Queued agent drafts 11 / ready to send를 놓는다. 설명이 잘리면 세로로 쌓는다.
4. Priority feedback 옆에 Open queue를 둔다. FX-1042와 FX-1038 순서로 제목을 먼저 보여 주고 기존 요약·상태·조작도 접근 가능하게 둔다. Recent activity에는 활동 3건의 제목, 내용, 분류와 시간을 둔다.

**검증 대상** · `comp:StudioHeader:root`, `comp:HomePrimaryAction:primary`, `comp:MetricCard:summary`를 유지한다. 마지막 태그는 첫 대형 지표와 뒤의 두 지표에만 적용해 정확히 3개다. 한 행으로 합쳐 개별 지표가 사라지지 않게 한다.

## Queue · 반복되는 항목 구별

- Feedback queue와 28 open 아래에 Search feedback, 가로 스크롤 필터, 이슈 행을 둔다. 28은 프로젝트 전체 수치다. 샘플 목록은 4건이다.
- 초기 검색어 `payment contrast`와 편집 동작을 유지한다. Critical, Assigned to me, Needs screenshot, Waiting 순서이며 첫 칩이 선택된 상태다. 현재는 입력값이 목록을 필터링하지 않는다. 시안의 All / Saved, 검색 결과 없음 및 초기화는 [후속 범위](11-delivery.md)다.
- FX-1042, FX-1038, FX-1029, FX-1017 순서를 유지한다. [A03](03-components.md)의 구성을 따르고 Assign, Save, Reviewed 동작을 각각 독립 대상으로 둔다. 저장 아이콘 이름은 `Save FX-1042`처럼 ID를 포함한다. 마지막 행의 Reviewed만 비활성이다.
- 한 번에 첫 두 행의 구조를 비교할 수 있게 제목과 중요도를 위에 놓는다. 정보가 많을 때는 상태와 조작 줄을 아래로 내린다. 각 이슈를 겹치는 단일 클릭 영역으로 덮지 않는다.

## Project · 이슈 근거와 확인창

기본 이슈는 FX-1042다. ID와 제목, Critical / New, Affected preview, Feedback context 순으로 둔다. 캡처 설명은 Payment summary와 Bottom bar capture다. 이어서 Source confidence 92%, Owner Mina, Reproduction note, Agent handoff, Close issue와 More actions, Timeline을 둔다.

`screen:Project:list`에서 스크롤해 두 버튼에 도달할 수 있어야 한다. More actions는 Assign reviewer와 Close issue를 제공한다. 직접 닫기와 메뉴의 닫기는 같은 확인창을 연다. 문구는 “Close FX-1042 and keep this feedback in the project history?”다. Cancel 또는 외부 닫기는 기존 화면으로 돌아간다. 확인도 현행 샘플에서는 창만 닫는다.

## Review · 입력과 마스킹

| 순서 | 내용 | 동작 |
| --- | --- | --- |
| 1 | Review request, Compose fix request, Agent queue / Draft | 스위치와 제목 옆 상태를 함께 갱신 |
| 2 | Request context | Target screen과 Severity의 현재값을 설명에 반영 |
| 3 | Request details | Request title, Target screen, Agent token 순으로 편집. 토큰은 마스킹하고 안내 유지 |
| 4 | Severity | 기본 High, 목록은 Critical / High / Medium / Low |
| 5 | Handoff options | Include screenshot context 체크박스와 Send to agent queue 스위치는 기본 켜짐. 끄면 Keep as draft 표시 |
| 6 | Clear draft / Submit request | 전자는 현행대로 제목만 비운다. 후자는 샘플 조작 대상으로 유지한다. 실제 MCP 전달은 데스크톱에서 수행 |

키보드가 올라왔을 때 선택한 필드와 안내를 보이게 하고, 입력값을 바꿔도 커서가 제목으로 튀지 않게 한다. 마스킹 검사는 가짜 값만 사용한다.

## Diagnostics · 서로 다른 선택 방식

`screen:Diagnostics:root`에서 아래 순서를 따라 스크롤한다. 검증 대상의 의미 구조를 보존하기 위해 기존 AndroidView 예시를 유지한다.

| 영역 | 유지할 차이 |
| --- | --- |
| Visual-only sparkline | 제목은 읽을 수 있고 그래프 자체에는 의미 이름이 없다. 영역 드래그로 선택 |
| Semantic signal timeline | 같은 형식의 그래프에 동일한 contentDescription 제공. 노드 선택 가능 |
| AndroidView interop preview | `comp:NativeChartHost:chart`와 Native AndroidView target 유지. 주변 Compose 단서로 소스 소유권을 확정하지 않는다. |
| 진단 행 | Selection confidence 92%, Weak semantic regions 3, Waiting for device preview 2s와 변화 설명, 상태 표시 |
| Weak semantic preview | 최소 96dp의 시각 블록. 내부에 가짜 클릭 대상을 넣지 않는다. |
| 긴 진단 행 | 전체 제목과 설명이 줄바꿈되고 부모 행은 선택 가능, 내부 Disabled action은 비활성 |

## Sidekick · 외부 앱의 연결 표시

[현재 표시 구현](../../../fixthis-compose-sidekick/src/main/kotlin/io/github/beyondwin/fixthis/compose/sidekick/overlay/FixThisConnectionStatusHostLayout.kt)과 [상태 표시 테스트](../../../fixthis-compose-sidekick/src/test/kotlin/io/github/beyondwin/fixthis/compose/sidekick/overlay/FixThisConnectionStatusHostLayoutTest.kt)를 적용 기준으로 삼는다.

- 문구와 접근 가능한 이름은 `FixThis console waiting` 또는 `FixThis console connected`다. 시안의 Hidden은 비교 도구다. 실제 연결 여부는 기존 브리지 상태에서만 읽는다.
- 기존 별도 창을 유지한다. 상단 시스템 여백 아래 8dp, 끝에서 16dp, 가로·세로 안쪽 10 / 6dp, 아이콘 16dp, 간격 8dp, 글자 14sp 한 줄이다. 긴 문구는 말줄임하고 전체 접근 이름을 보존한다.
- 시안의 둥근 형태와 연결·대기 아이콘을 적용하되 기존 배경 알파 170과 아이콘만 움직이는 조건을 유지한다. 밝고 어두운 호스트 위에서 합성 후 대비를 검사한다. 충족이 어려우면 배경 변경을 별도 검토하고 기존 표시를 유지한다.
- 터치와 입력 초점을 받지 않는다. 호스트 레이아웃을 밀거나 권한을 더 요청하지 않는다. 중복 부착을 막고 분리할 때 창과 애니메이션을 정리한다.
- 시안의 별도 상단 행은 샘플에서만 여백으로 재현할 수 있다. 외부 앱 제목과의 겹침은 호스트마다 달라 실제 기기에서 확인해야 한다. 샘플에서도 연결 표시를 두 번 그리지 않는다.

기존 [샘플 연동 테스트](../../../sample/src/androidTest/java/io/github/beyondwin/fixthis/sample/SampleAppSmokeTest.kt)의 문구와 태그, 의미 정보는 회귀 기준이다.
