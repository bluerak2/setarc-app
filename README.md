# SETARC (셋아크) v0.4 — Android (완전 무료 · 플레이스토어 출시 준비 완료)

**SETARC (Set + Arc)**는 RIR 기반 점진적 과부하 코칭, 주 2회 분할 루틴 추천, 실시간 근육 회복 히트맵, 음악 방해 없는 상단바 스마트 휴식 타이머를 광고·결제 없이 완전 무료로 제공하는 안드로이드 운동 기록 앱입니다.

## v0.4 주요 구성
- **앱 이름 / 패키지 ID**: `SETARC` / `app.setarc.workout`
- **상표권·법적 심사 대응**:
  - 모든 체성분 관련 UI를 `체성분(Body Composition)`으로 통일
  - 비의료 피트니스 면책 고지, 오픈소스 라이선스(`Capacitor · MIT`), 개인정보처리방침·이용약관(`https://bluerak2.github.io/setarc-policy/`) 연결
- **기존 REPUP 백업 호환**: 기존 앱에서 `JSON 백업`한 파일을 `SETARC`의 `설정 → 백업 복원`으로 불러오면 운동 기록과 루틴이 그대로 복원됩니다.
- **GitHub Actions 자동 빌드**:
  - `.github/workflows/build-apk.yml`: `package.json` 버전을 자동 읽어 `SETARC-v0.4-APK` (`SETARC-v0.4-android.apk`) 생성
  - `.github/workflows/build-release-aab.yml`: Play Store 업로드용 `SETARC-v0.4-PlayStore-AAB` (`app-release.aab`) 생성
