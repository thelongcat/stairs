# Stairs — MINI · MORE · MAX

갤럭시용 오프라인 우선 습관 형성 앱입니다. Kotlin과 Jetpack Compose로 만들며, 습관과 기록은 기기 내부의 Room 데이터베이스에 저장합니다.

## Android Studio에서 실행하기

1. Android Studio에서 이 폴더를 `Open`으로 엽니다.
2. Gradle 동기화가 끝나면 Android 기기 또는 에뮬레이터를 선택합니다.
3. `app` 실행 구성을 실행합니다. APK는 `Build > Build Bundle(s) / APK(s) > Build APK(s)`에서 만들 수 있습니다.

JDK 17과 Android SDK Platform 35가 필요합니다. Gradle Wrapper가 포함되어 있습니다.

## 현재 구현 범위

- 상단 이모지 탭으로 전환하는 습관별 월간 기록 달력
- MINI, MORE, MAX, SKIP 하루 한 번 기록 및 메모
- 각 단계에 여러 실행 항목과 AND/OR 달성 조건 설정
- 달력/기록 목록에서 과거 기록 확인 및 수정
- 매일, 요일 반복, N주 간격, N개월 간격 일정
- 월간 일정의 특정 날짜, 말일, N번째 요일 규칙
- 반복 일정 이력을 보존해 과거 예정일 기준 실천률 계산
- 습관별 시간 알림 및 알림에서 오늘 기록 화면 열기
- 단계별 간단 통계
- JSON 백업 내보내기와 기존 데이터 교체/합치기 가져오기
- 인터넷 연결 없이 사용하는 로컬 저장 구조

## 이후 검토

- 실제 Galaxy에서 알림 권한과 절전 정책 동작 확인
- 데이터베이스 버전 업그레이드와 백업 호환성 관리
- 홈 화면 위젯
