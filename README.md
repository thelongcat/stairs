# Stairs — MINI · MORE · MAX

갤럭시용 습관 형성 앱의 첫 Android 네이티브 프로토타입입니다. Kotlin과 Jetpack Compose로 만들었고 기록은 기기 안에 저장됩니다.

## Android Studio에서 실행하기

1. Android Studio에서 이 폴더를 `Open`으로 엽니다.
2. Gradle 동기화가 끝나면 Android 기기 또는 에뮬레이터를 선택합니다.
3. `app` 실행 구성을 실행합니다. APK는 `Build > Build Bundle(s) / APK(s) > Build APK(s)`에서 만들 수 있습니다.

현재 프로젝트에는 Gradle Wrapper가 포함되어 있지 않아 Android Studio가 설치된 Gradle을 사용합니다. JDK 17과 Android SDK Platform 35가 필요합니다.

## 들어 있는 기능

- 오늘 화면에서 습관별 월간 기록 달력 확인
- MINI, MORE, MAX, SKIP 중 오늘의 수행 단계와 메모 기록
- 새 습관과 각 단계의 실천 기준, 하루 알림 시간 설정
- 습관별 단계 통계 화면
- Android 알림과 홈 화면 위젯 기본 구현
- 데이터는 별도 계정 없이 앱의 SharedPreferences에 로컬 저장

## 다음 개발 단계

- 알림 시간 편집·삭제와 기기 재시작 후 알림 복원
- 달력의 날짜별 기록 열람 및 수정
- 위젯에서 오늘 기록 화면으로 바로 진입
- Room 기반 데이터베이스, 접근성 및 화면 크기 대응
- 실제 Galaxy 기기에서 알림 권한, 절전 정책, 위젯 렌더링 확인
