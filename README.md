# REPUP v0.4 — Android (완전 무료 · 플레이스토어 심사 대응 에디션)

## v0.4 주요 업데이트
1. **상표권 · 법적 심사 완벽 대응**:
   - 앱 전체 UI·영문 번역·설명에서 '인바디(InBody)' 표기를 **'체성분(Body Composition)'**으로 전면 교체 (기존 저장 데이터 100% 호환 유지)
   - **비의료 피트니스 면책 문구**를 체성분 탭·온보딩·설정·이용약관에 명시
   - **설정 → 앱 정보 · 법적 고지**에 **오픈소스 라이선스(Capacitor · MIT)**, **개인정보처리방침**, **이용약관** 보기 및 GitHub Pages 링크 연결
   - **완전 무료(광고 없음 · 결제 없음 · QA 테스트 버튼 제거)** 구성
2. **GitHub Pages 법적 문서 내장 (`docs/`)**:
   - `docs/index.html`, `docs/privacy.html`, `docs/terms.html` 포함 (GitHub Settings → Pages → `/docs` 활성화 시 즉시 공개)
3. **UX/UI 정교화 (4개 실무 디자인 가이드 반영)**:
   - Pretendard 단일 폰트 우선 적용 및 폰트 두께 3단계(400/600/700) 계층 정리
   - 70:25:5 컬러 절제(비클릭 영역 포인트 컬러 축소) 및 카드 여백 확대
   - 모바일 손가락 터치 영역(최소 38~42px) 및 작은 폰트 가독성 개선(최소 12px+)
   - 3줄 이상 설명 문구 좌측 정렬 전환 및 폴더블·태블릿(600px+) 일관 반응형 대응
4. **APK 버전명 자동 동기화 해결**:
   - `.github/workflows/build-apk.yml`과 `scripts/patch-android.mjs`가 `package.json`의 버전을 자동으로 읽어 `REPUP-v0.4-android.apk` / `REPUP-v0.4-APK`로 자동 출력합니다.
