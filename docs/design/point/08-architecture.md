# 08 · 제품 적용 기술 설계

[목차](README.md) · [다음 장](09-accessibility.md)

## 변경 경계

```text
Compose debug app → Sidekick → 로컬 브리지 → 데스크톱 fixthis-mcp
                                              ├─ 세션·이력·근거·로컬 MCP 큐
                                              └─ HTTP / SSE → 브라우저 상태 → Point 화면
브라우저 입력 → 기존 명령과 효과 → 허용된 동작만 기기 또는 세션에 반영
```

`:app`과 콘솔은 같은 시각 규칙을 각 플랫폼에서 구현한다. `:fixthis-compose-sidekick`은 연결 표시만 다룬다. `:fixthis-compose-core`에는 색, DOM, Android UI, 브라우저 DTO, MCP, CLI, 파일 경로 의존성을 추가하지 않는다. [브리지 규약](../../reference/bridge-protocol.md), HTTP 경로·필드, MCP 도구, 프롬프트 형식, 저장 필드와 릴리스 런타임은 그대로 둔다.

## 소스별 적용 지점

아래 웹 경로는 [콘솔 소스](../../../fixthis-mcp/src/main/console/) 기준이다. 독립 시안의 시연 데이터와 전역 상태를 제품에 옮기지 않는다.

| 변경 | 먼저 볼 파일 | 구체적인 책임 |
| --- | --- | --- |
| 셸과 토큰 | [index.html](../../../fixthis-mcp/src/main/resources/console/index.html), [styles.css](../../../fixthis-mcp/src/main/resources/console/styles.css) | 기존 ID, data 속성, 테스트 선택자와 조작 이름 유지. 표시 순서, 레이아웃, CSS 변수 변경 |
| 시작과 상태 | `main.js`, `consoleApp.js`, `application/consoleStore.js`, `adapters/browserRenderer.js` | 기존 상태 저장소와 각 상태 기계의 읽기 경로를 사용한다. 서랍 열림과 복귀 초점은 화면 수명 안에서 관리 |
| 연결·이력 | `devices.js`, `connection.js`, `history.js`, `historySessionRow.js` | 기존 요약과 복구 중복 제거 결과를 렌더링. 이력용 데이터를 새로 조립하거나 반복 요청하지 않는다. |
| 작업대 | `presentation/previewRegionView.js`, `presentation/canonicalRenderingView.js`, `presentation/selectionOverlayView.js` | 프레임과 입력 처리를 유지한다. 핀 배치는 좌표·표시 번호·가용 크기를 받는 순수 계산으로 분리 |
| 주석 | `annotations.js`, `presentation/annotationListView.js`, `presentation/annotationDetailView.js`, `inspectorFooter.js` | 공통 표시 번호와 활성 항목을 이용한다. 편집 가능 여부와 삭제 판정은 기존 로직에서 받는다. |
| 복구 | `editorState.js`, `boundaryPolicy.js`, `boundaryDialogVariants.js`, `pendingRecoveryUi.js` | 선택지와 저장 경계를 유지하고 모달과 작은 창의 시트에 같은 모델 사용 |
| 전달 | `presentation/promptReadinessView.js`, `prompt.js`, `runtimeEvidence.js`, `verificationReceipt.js` | 준비 문구·잠금·복사·저장·진단·영수증의 결과를 표시. 숨은 저장을 유발하는 미리보기 금지 |
| Android | [FixThisTheme.kt](../../../sample/src/main/java/io/github/beyondwin/fixthis/sample/FixThisTheme.kt), `components/`, `screens/` | 기존 밝은 테마에 대응하는 어두운 테마와 역할별 값 추가. 데이터 모델과 의미 트리 검증을 보존 |

렌더러가 네트워크나 세션 값을 직접 바꾸지 않게 한다. 현재 연결·미리보기·폴링 상태 일부는 `consoleApp.js`에서 기존 `state` 필드로도 투영된다. 이번 작업은 그 경로를 제거하거나 상태 저장소를 교체할 필요가 없다.

## 비동기 처리 불변 조건

- [동기화 설계](../../architecture/console-state-sync-design.md)에 따라 첫 snapshot을 기준으로 삼는다. 연결이 정상일 때는 `session-updated`, `sessions-updated`, `preview-ready`와 기기·연결 이벤트를 기존 적용 경로로 전달한다. 변경 후 화면을 맞추려고 주기적인 요청을 추가하지 않는다.
- 연결이 끊기면 기존 세션·미리보기 폴링으로 복구한다. 재연결 시 양쪽을 중지하고 replay-overflow는 전체 새로고침으로 처리한다. 검증 결과 전용 타이머나 별도 이벤트 스트림을 만들지 않는다.
- 저장·삭제·수정·실행 취소와 늦은 응답은 요청한 세션, 작업공간, 세대가 유효할 때만 반영한다. 화면, 전후 이미지와 항목 변경에 소유 세션 ID를 명시한다. 닫힌 세션의 응답이 새 화면에 나타나지 않아야 한다.
- 실시간 프레임, 고정 초안, 저장된 근거 화면은 수명이 다르다. 주석 작성 중에는 실시간 프레임이 활성 이미지와 좌표를 대체할 수 없다.

## 보존 데이터와 개인정보

| 소유자 | 기준 |
| --- | --- |
| 브라우저 | schema-v2 `fixthis.workspace.<sessionId>.<workspaceId>`와 `fixthis.workspace.index.<sessionId>` 유지. 고정 문맥, revision, 항목과 이력 보존. 지원하지 않는 옛 형식의 임의 복원 금지 |
| 세션 저장소 | `workspaceId + draftItemId`를 `clientWorkspaceId + clientDraftItemId`로 대응. 재시도 시 동일 항목 중복 생성 금지. 일부만 새 항목이면 기존 근거 화면 재사용 |
| 진단 정책 | 새 세션은 Auto, 필드가 없는 이전 세션은 Manual. 세션별 변경 순서를 보장하며 브라우저 개인 설정에 저장하지 않는다. |
| 근거와 영수증 | 제한된 요약만 표시. 원시 수집 본문, 토큰, 민감한 입력을 도구 설명·복사·로그로 확장하지 않는다. 표시 문자열은 이스케이프하고 URL 식별자는 개별 인코딩한다. |

## 빌드와 비용

[빌드 스크립트](../../../scripts/build-console-assets.mjs)가 `// @requires` 순서로 번들을 생성한다. 소스만 수정하고 기존 생성 절차를 사용한다. `app.js`, 소스맵, 빌드 메타데이터를 직접 편집하지 않는다. 현재 JS 한도는 원본 247,000 B, gzip 62,500 B다. 글꼴과 아이콘의 별도 크기도 기록한다.

프레임당 이미지 영역을 한 번 측정하고 핀의 정렬·배치를 마친 뒤 DOM에 반영한다. 포인터가 움직여도 이력 전체를 다시 만들지 않는다. 초안 입력 중 편집 노드를 교체하지 않는다. 기존 이벤트 처리기, 빌드 정보와 개발 모드 재로딩을 유지한다.
