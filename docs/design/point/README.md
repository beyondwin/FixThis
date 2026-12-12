# FixThis Point 설계서

**고칠 곳을 짚고, 그 자리에서 설명하세요.**

개발자가 결제 버튼을 짚고 “글자를 키워도 금액이 보이게 해 주세요”라고 적는다. 작업을 넘긴 뒤에도 같은 화면과 번호를 찾아 수정 전후를 비교할 수 있어야 한다. 이 흐름을 기준으로 화면 배치, 색, 문구, 저장 동작을 정했다.

**Status** · Point is implemented on `main`. See the [design prototype](https://fixthis-demo.vercel.app/), [console tour](../../guides/feedback-console-tour.md) and [current contract](../../reference/feedback-console-contract.md).

**Design baseline** · 2026-12-12 · FixThis `10508c49` · Offline prototype `FixThis-Point/FixThis.html`

The following Korean design notes and [implementation brief](IMPLEMENT.md) preserve the original scope and review criteria.

## 먼저 볼 세 가지

1. [콘솔 배치와 핀 좌표](05-console.md)에서 시안의 외부 핀을 실제 스크린샷에 연결하는 방식을 확인한다.
2. [Android 화면](06-android.md)에서 다섯 탭을 가진 검증 앱과 외부 앱에 보이는 연결 표시의 경계를 확인한다.
3. [구현 계획](11-delivery.md)에서 첫 시범 구현과 전체 전환의 완료 조건을 확인한다.

## 문서 지도

| 장 | 설계 대상 | 여기서 결정할 내용 |
| --- | --- | --- |
| [01 브랜드](01-brand.md) | 심벌, 그래픽, 문구 | 주홍색을 언제 쓰고 어떤 표현으로 결과를 알릴까 |
| [02 디자인 시스템](02-system.md) | 라이트·다크, 글자, 간격 | 웹과 Compose가 어떤 값을 공유할까 |
| [03 컴포넌트](03-components.md) | 공통 요소와 화면 전용 요소 | 선택, 비활성, 대기, 실패를 어떻게 구분할까 |
| [04 사용자 흐름](04-flow.md) | 진입부터 검증까지 | 무엇이 저장되고 어느 때 확인을 받을까 |
| [05 데스크톱 콘솔](05-console.md) | 이력, 캔버스, 편집기 | 기존 조작을 어디에서 찾고 번호는 어디에 놓을까 |
| [06 Android](06-android.md) | 샘플 5개 화면과 Sidekick | 검증용 대상을 어떻게 유지할까 |
| [07 인터랙션](07-interaction.md) | 포인터, 키보드, 모션 | 입력과 화면 갱신이 겹칠 때 무엇을 우선할까 |
| [08 기술 설계](08-architecture.md) | 상태 소유권, 소스, 빌드 | 어떤 층을 바꾸고 어떤 계약을 유지할까 |
| [09 접근성과 반응형](09-accessibility.md) | 좁은 창, 확대, 보조 기술 | 공간이 부족해도 무엇을 남길까 |
| [10 검증](10-quality.md) | 시안 12개 상태와 제품 회귀 | 어떤 관찰 결과가 통과를 의미할까 |
| [11 구현 계획](11-delivery.md) | 순서, 의존성, 되돌리기 | 어디까지 검증하고 다음 단계로 갈까 |

## 시안과 제품의 경계

| 구분 | 결정 |
| --- | --- |
| 채택한 시각 방향 | F 포인터, 중성 바탕, 활성 핀과 메모의 같은 색과 번호, 3열 작업대, Home 등고선, 두 테마 |
| 제품 적용 제안 | 기존 동작을 유지하며 배치를 변경한다. 시스템 테마 연동, 좁은 화면의 메모 서랍, 핀 밀집 처리와 터치 크기 보정은 이번 설계에서 구체화했다. |
| 시안 전용 | 하단 Console / Android / Brand / Components / States, All screens, 초기화, 가상 기기와 가상의 진단·검증 결과는 배포 화면에서 제외한다. |
| 별도 확장 후보 | 독립 Preview prompt, 집중 보기, 추가 단축키, 샘플의 실제 검색·북마크·이슈 간 이동은 동작 범위를 별도 검토한다. [차이 목록](11-delivery.md)을 따른다. |
| 기존 제약 | Compose 디버그 빌드와 로컬 데스크톱만 지원한다. 외부 앱에는 연결 상태만 표시한다. 수집 범위, 전송 방식과 저장 형식은 유지한다. |

## 기준 자료와 변경 관리

화면 동작은 현재 코드와 [콘솔 계약](../../reference/feedback-console-contract.md), [상태 동기화](../../architecture/console-state-sync-design.md), [모듈 경계](../../guides/project-map.md)를 따른다. 이 설계서의 새 동작은 구현과 검증을 거친 뒤 해당 계약에 반영한다. 문서에 나오는 영문 예시는 기존 계약 라벨을 우선한다.

시안은 저장소 밖에서 별도 보관한다. 아래 SHA-256으로 검토본을 식별한다. 원본이 없어도 01~09장의 수치, 화면 순서, 상태표로 구현을 검토할 수 있다.

| 자료 | SHA-256 |
| --- | --- |
| `FixThis.html` | `e9a79f1339cd52237badb1c9c8c8b78d3d2b520432737d4eb2bd2b2f4e8b7087` |
| `Point.svg` | `7679836fa4ec00aef55f1eb46404ac9cef58429fa9f3fc30c1c10f9f65c36ebb` |
| `source/style.css` | `f75376a65578796fde5b3d6607706345d794e540ae47d1df8e830330a5343608` |

시각 기준이 바뀌면 해당 장의 값과 10장의 관련 검사를 함께 갱신한다. 저장소에는 검증용 화면 캡처, 세션 데이터, 개인 경로를 넣지 않는다.
