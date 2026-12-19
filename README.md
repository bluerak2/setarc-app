# FITCODEX 1.0.2 (핏코덱스) — Android APK 저장소 (구 SETARC)

- 앱 표시 이름: **핏코덱스** · applicationId `app.setarc.workout` 유지(기존 설치 위에 덮어쓰기 업데이트 → 기록 승계)
- 웹 빌드: https://bluerak2.github.io/fitcodex/ · 문서: `docs/`
- 빌드: main push 시 GitHub Actions 가 `https://bluerak2.github.io/fitcodex/index.html`·`manifest.json` 을 받아 APK 생성 → Release `v1.0.2` 자산 `FITCODEX-v1.0.2-android.apk` (versionCode 569 · applicationId `app.setarc.workout` · 같은 서명 키 `setarc-dev.jks` 로 덮어쓰기 업데이트)
- 홈 화면 2×2 위젯(1.0.2 리뉴얼): 작은 상단 라벨 + 큰 제목(23sp) + 세로 포인트 막대 3줄 큰 글씨(14sp), 18dp 라운드·1dp 테두리, 기본 블루(#5091FA)·앱의 6색 테마 연동 (`native-android/widget/`, `SetarcWidgetProvider.java`)

# SETARC v2.3 — Android & iPhone PWA

## v2.3 주요 업데이트
1. **버튼 문구 간결화 (`루틴 시작` · `운동 시작`)**:
   - 길었던 `자유 운동 바로 시작`, `마음대로 기록`, `루틴 없이 종목 골라서 바로 기록` 문구를 모두 빼고 **`운동 시작`**으로 깔끔하게 줄였습니다.
   - 루틴대로 진행하는 버튼은 홈과 운동 탭 모두 **`루틴 시작`**으로 통일했습니다.
2. **운동 구성 후 타이머 시작 (대기 상태 유지)**:
   - **`운동 시작`**으로 들어가 종목을 고르거나 빈 화면을 열어도 바로 시간이 흐르지 않고 **`운동 구성 · 시작 전` (`00:00:00`)** 상태로 열립니다.
   - 종목 추가·순서·무게·세트를 모두 구성한 뒤 하단의 **`운동 시작하기`** 버튼을 눌렀을 때부터 타이머가 시작됩니다.
