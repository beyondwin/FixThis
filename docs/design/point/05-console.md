# 05 · 데스크톱 콘솔

[목차](README.md) · [다음 장](06-android.md)

## 기본 화면

```text
┌ FixThis Studio ─── Connect ─ Preview ─ Annotate ─ Handoff ─── 2 ready  [Copy Prompt] [Save to MCP] ┐
│ 연결 안내 / 전역 오류 / 복구가 필요할 때만 확장하는 영역                                          │
├ History ──────────┬ Frozen for annotation                    − 100% + ┬ Annotations  3 ───────────┤
│ Today            │                 ┌───────────────────┐             │  1  Open feedback        │
│  Checkout polish │             1 ──┤ Open feedback     │             │     Comment              │
│  3 notes · 10:42 │                 │       28          │             │     Severity · Status    │
│                  │             2 ──┤ Priority feedback │             │     Target · Evidence    │
│ Yesterday        │                 │                   │             │     Diagnostics          │
│  …               │             3 ──┤ Navigation bar    │             │  2  Priority feedback    │
│                  │                 └───────────────────┘             │  3  Navigation bar       │
│ Device / Settings│                [Select   Annotate]                 │  상태별 편집 동작         │
└──────────────────┴───────────────────────────────────────────────────┴───────────────────────────┘
```

예시는 설명을 쓴 메모 2건과 미작성 1건이다. 실제 헤더는 누락 건수도 표시한다. 기기명, 시간, 제목, 개수는 실행 중인 세션에서 가져온다.

- 헤더 최소 68px, 좌우 22px. 이력 폭 `clamp(238px, 19vw, 306px)`, 편집기 폭 `clamp(342px, 26vw, 410px)`. 1440px에서 약 274 / 792 / 374px다. 패널 제목 줄은 최소 62px다.
- 작업대는 상태·확대 48px, 가용 공간을 모두 쓰는 미리보기, 도구 78px로 나눈다. 도구 막대는 하단 16px에 중앙 정렬한다. 서랍 전환은 [09장](09-accessibility.md)을 따른다.
- 이력 목록, 캔버스, 메모 본문만 각각 스크롤한다. 헤더와 연결 안내가 길어지면 아래로 확장한다. 높이가 부족하면 페이지 스크롤을 허용한다.

## 현재 조작의 새 위치

| 위치 | 유지할 요소 | 설계 결정 |
| --- | --- | --- |
| 헤더 | `workflowProgress`, `promptReadiness`, `copyPromptButton`, `sendAgentButton` | 항상 노출. 준비 문구는 처리 중·전달 완료·재저장·경고·누락·빈 상태를 구분 |
| 헤더 아래 | `connectionCard`, `connectionPrimaryAction`, `connectionDetails`, `error`, `stalenessBanner` | 첫 연결·오류 때 전체 폭. 연결이 안정되면 기기 영역에서 상세 접근. 전역 알림은 서랍 안에 숨기지 않음 |
| 이력 상단 | `historyPanel`, `sessions`, `sessionCount`, `historyToggleButton` | 선택 세션과 작업 중 표시, 열기·생성·닫기·삭제 경로 유지. 기존 정렬과 건수 계산을 유지하고 날짜 그룹에 실제 시각 사용 |
| 이력 하단 | `devicePicker`, `refreshDevicesButton`, `forgetDeviceButton` | 기기 선택·갱신·해제와 상태를 함께 둔다. 좁은 화면의 연결 카드에서도 기기 선택에 접근 가능 |
| Settings | `previewIntervalSelect`, `runtimeEvidencePolicy`, 서버 빌드 정보 | Manual / 1s / 2s / 5s 및 Auto / Manual / Off 구분. 진단 정책은 세션 단위 |
| 작업대 | `previewFrameStatus`, `snapshotImage`, `selectionOverlay`, 확대 버튼과 배율 | 상태가 핀이나 기기 제목을 덮지 않게 상단 줄 확보. 50~200%, 10%p 단위의 기존 배율 유지 |
| 캔버스 안내 | `draftLockBar`, `previewStaleBadge`, `canvasBlockedOverlay`, `canvasStaleNotice` | 고정 사유, 마지막 장면, 조작 차단, 최신 화면 사용을 구분. 차단 시 원인과 복구 동작 우선 |
| 작업대 하단 | `selectToolButton`, `annotateToolButton`, `toolStatus` | 도구 전환을 화면 선택으로 전파하지 않는다. 초안 취소와 실행 취소는 기존 경계 규칙 적용 |
| 메모 | `inspectorBody`, `pendingItems`, `draftItems`, `editorBack`, `inspectorFooter` | 로컬 초안과 저장 화면별 그룹 구분. 한 건만 펼치며 All annotations로 목록에 복귀. 세부 동작은 [04장](04-flow.md) 적용 |
| 최상위 | `sessionBoundarySheet`, `pendingRecoveryBanner`, `toastContainer` | 확인창은 열린 서랍보다 위. 닫힌 메모 서랍에 복구할 초안이 있으면 헤더에서도 발견 가능 |

기기 해제는 현행 [기기 처리](../../../fixthis-mcp/src/main/console/devices.js)의 Forget device 확인을 따른다. 계약 표의 `disconnectDeviceButton`과 [현재 마크업](../../../fixthis-mcp/src/main/resources/console/index.html)의 `forgetDeviceButton` 이름이 다르다. 현재 ID와 확인 동작을 유지한다. FixThis가 소유한 연결만 해제한다.

## 핀 좌표와 밀집 처리

**핀과 메모의 식별** · 초안은 현재 작업공간의 순번을 임시 표시하고 식별에는 `workspaceId + draftItemId`를 쓴다. 저장된 메모는 `itemId`로 선택하고 `sequenceNumber`로 표시한다. 삭제로 번호에 빈자리가 생겨도 유지한다. 접근 가능한 이름에도 표시 번호를 쓴다. 서로 다른 저장 화면의 핀을 겹쳐 그리지 않는다.

1. 원본 이미지 크기를 `W × H`, 실제 이미지가 그려진 사각형을 `(L,T,w,h)`로 둔다. 레터박스와 핀 여백을 뺀다. 크기가 0이면 로드까지 판정을 보류한다.
2. 포인터의 원본 좌표는 `x = clamp((clientX−L) W/w, 0, W)`, `y = clamp((clientY−T) H/h, 0, H)`다. 드래그 양 끝을 min/max로 정렬한다. 화면에 그릴 때는 `(L+xw/W, T+yh/H)`를 쓴다. 이미지 내부 오버레이는 L,T를 다시 더하지 않는다.
3. 대상 좌측 변의 `min(34px, 표시 높이/2)` 지점을 기본 종점으로 잡는다. 같은 행의 뒤쪽 열은 위쪽 중앙으로 연결하고 위 여백을 따라 꺾는다. 활성 상자에 2px 선과 9px 모서리 네 개를 둔다. 밝거나 어두운 사진에서도 경계가 보이도록 이중 선을 허용한다.
4. 왼쪽 레일에 30px 핀을 둔다. 기본 중심은 이미지 왼쪽에서 31px 바깥이다. 종점 높이와 표시 번호 순으로 정렬한다. 상단에서 아래로 중심 간격 40px을 확보한 뒤 하단을 넘는 핀은 역순으로 올린다. 위아래 18px을 비운다. 터치에서는 간격을 44px 이상, 끝 여백을 22px 이상으로 확장한다.
5. 가용 높이보다 많으면 활성 핀을 반드시 남기고 인접한 나머지를 `+N`으로 묶는다. 누르면 그 그룹의 번호와 대상 목록을 연다. 목록에서 선택한 항목을 즉시 드러낸다. 세 자리 이상 번호는 폭과 레일을 늘린다. 압축은 화면 표현에만 적용한다.
6. 배율·창 크기·스크롤·이미지 로드 때 위치를 다시 계산한다. 선과 장식은 이벤트를 통과시키고 핀 버튼만 클릭을 소비한다. 확대 시 레일도 이미지와 함께 스크롤하며 목록에서 선택하면 해당 영역을 보이게 한다.

**계산 예** · 1080 × 2400 원본을 (100, 80)부터 360 × 800으로 그린다. 포인터 (190, 280)은 원본 (270, 600)이다. 같은 행의 핀 6개가 첫 중심 200px에서 시작하면 여유가 있을 때 200, 240, 280, 320, 360, 400px에 온다. 핀을 밀어도 대상 좌표는 그대로다.

## 근거를 읽는 순서

1. 먼저 대상 종류, Label, 좌표, 역할, 텍스트·설명, 테스트 태그를 읽는다. 민감한 값은 기존 마스킹을 유지한다.
2. Evidence에 소스 후보 최대 3개, 근거와 신뢰도, 반복 인스턴스, 호출 위치, 이미지 종류, 경고를 둔다. 실제 값이 없으면 시안의 92%를 생성하지 않는다. 상호 운용 경계에는 주변 Compose 정보만 단서로 제시한다.
3. Diagnostics는 저장 항목에서만 제공한다. Auto는 MCP 전달 시 자동 수집, Manual은 수동 수집, Off는 둘 다 차단한다. Capture diagnostics / Capture again과 complete·partial·failed·unsupported, 경고, 시점과 제한된 요약만 보여 준다.
4. 검증 결과는 기존 이력·저장 메모에서 읽는다. `status=resolved`이면 연결된 영수증만 사용한다. pass는 verified, warn은 warning, 연결 ID가 없으면 unverified다. 미해결은 생성 시각과 ID 내림차순의 첫 결과가 fail일 때 verification failed를 붙인다. 그 밖의 조합은 임의로 배지를 만들지 않는다. 상세에는 판정·ID·시각·검사·단언·사용 가능한 전후 이미지를 둔다.
