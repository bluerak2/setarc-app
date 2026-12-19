# 락핏(RAKFIT) 1.0.5 — Android APK 저장소

- 앱 표시 이름: **락핏** · applicationId `app.setarc.workout` 유지(기존 설치 위에 덮어쓰기 업데이트 → 기록 승계)
- 웹 빌드: https://bluerak2.github.io/rakfit/ · 문서: `docs/`
- 빌드: main push 시 GitHub Actions 가 `https://bluerak2.github.io/rakfit/index.html`·`manifest.json`·`sw.js` 를 받아 APK 생성 → Release `v1.0.5` 자산 `RAKFIT-v1.0.5-android.apk` (versionCode 572 · applicationId `app.setarc.workout` · 같은 서명 키 `setarc-dev.jks` 로 덮어쓰기 업데이트)
- 핵심 루틴 23종 AI 3초 루프 영상(1.0.5): 종목 클릭 라이트박스와 상세 히어로에서만 12프레임 WebP(504×504, 250ms×12 = 3.0초/루프)를 base64 인라인으로 재생. 목록·카드는 기존 96px 정지 썸네일(`EX_ART_THUMB_MAP`) 유지, 나머지 218종은 기존 2프레임 레드 WebP(`EX_ART_MAP`) 폴백. `localStorage` 키·데이터·브랜드는 그대로
- 리브랜딩(1.0.4): 웹·앱 표시명을 **락핏 / RAKFIT** 으로 통일(이전 이름 표기 제거). `localStorage` 키(`setarc_app_v1` 등)·내부 마이그레이션 플래그·위젯 ID(`sw_*`, `SetarcWidgetProvider`)·`setarc-apply` 프로토콜은 그대로 유지
- `한 줄 식단` **내 식단**(1.0.3): 오전 4가지 조합 회전(프로틴+바나나 25g / 그릭요거트+바나나 13g / 프로틴+그릭요거트 36g / 그릭요거트+견과+바나나 17g) · 운동 후 28g · 점심 39g 고정 + 간식 선택 회전 + 저녁은 목표에서 고정 합계를 뺀 나머지를 집밥·알리오올리오·소불고기 200g+밥·참치캔+밥·달걀+그릭요거트에 달걀·참치캔·그릭요거트로 자동 매칭
- 홈 화면 2×2 위젯: 안쪽 여백 18dp 좌우·16dp 상하, `gravity="center_vertical"`, 라벨 13sp · 제목 25sp Bold · 본문 3줄 15sp · 세로 막대 3.5dp×14dp, 22dp 라운드·매우 은은한 약 1dp 테두리, 기본 블루(#5091FA)·앱의 6색 테마 연동, 위젯 피커 라벨 **락핏** (`native-android/widget/`, `SetarcWidgetProvider.java`)

## 이전 버전 문서 (참고)

### v2.3 주요 업데이트
1. **버튼 문구 간결화 (`루틴 시작` · `운동 시작`)**:
   - 길었던 `자유 운동 바로 시작`, `마음대로 기록`, `루틴 없이 종목 골라서 바로 기록` 문구를 모두 빼고 **`운동 시작`**으로 깔끔하게 줄였습니다.
   - 루틴대로 진행하는 버튼은 홈과 운동 탭 모두 **`루틴 시작`**으로 통일했습니다.
2. **운동 구성 후 타이머 시작 (대기 상태 유지)**:
   - **`운동 시작`**으로 들어가 종목을 고르거나 빈 화면을 열어도 바로 시간이 흐르지 않고 **`운동 구성 · 시작 전` (`00:00:00`)** 상태로 열립니다.
   - 종목 추가·순서·무게·세트를 모두 구성한 뒤 하단의 **`운동 시작하기`** 버튼을 눌렀을 때부터 타이머가 시작됩니다.
