# Bubbling

**Bubbling**은 떠다니는 비눗방울을 통해 익명으로 고민을 나누고, 실시간 채팅·캐릭터 이동·미니게임·외부 링크 기반 채팅방 배경음악(BGM)을 함께 즐길 수 있는 **Java 21 + TCP 소켓 + Java Swing** 데스크톱 애플리케이션입니다.

---

## 주요 기능

- **회원 인증 및 프로필**
  - 회원가입, 로그인, 로그아웃, 비밀번호 변경
  - 6종 프로필 캐릭터 선택(곰, 토끼, 고양이, 여우, 개구리, 펭귄)
- **비눗방울(고민 방) 탐색 및 관리**
  - 카테고리별 필터, 방 생성/수정/삭제, 공개방 즉시 참여 및 비공개방 참여 요청·승인·거절
  - 공감(하트) 반응, 실시간 접속자 수, 만료 시간 관리
- **실시간 채팅방**
  - 2~4인 실시간 채팅 및 대화 기록 조회, 대화 종료·퇴장
  - 배경 화면 내 클릭 기반 캐릭터 이동 동기화 및 말풍선 스택, 입력 중(`typing`) 애니메이션 표시
- **채팅방 외부 링크 배경음악 (BGM)**
  - 방장이 유튜브 등 외부 링크를 설정·변경·종료할 수 있으며 기본값은 미설정
  - 방 입장 및 링크 변경 시 자동 재생(반복 재생 없음), 방장 세션 자체 대기열을 통한 다음 곡 자동 이어받기
  - 채팅방 좌측 상단 오버레이 플레이어에서 모든 참여자가 곡 정보 확인, 음소거 토글, 볼륨 조절 가능
- **미니게임 & 랭킹**
  - 사이드바 **게임** 진입점(별도 창)
  - **공룡 달리기**, **좋아하는 아이템 잡기**(프로필 캐릭터별 아이템)
  - 서버 점수 자동 저장 및 게임별 **최고 점수 · 누적 점수 · 평균 점수** 랭킹 조회

---

## 프로젝트 구조 및 기술 스택

### 모듈 구성 (`settings.gradle`)

```text
bubbling/
├── common/     # TCP 메시지 프로토콜(MessageType, MessageEnvelope), JsonCodec, 공용 DTO/Enum
├── server/     # TCP 소켓 서버, 핸들러, 서비스, 인메모리 저장소, 시드 데이터 로더
└── client/     # Java Swing(FlatLaf) UI, 세션/프로토콜 클라이언트, BGM 재생기, 미니게임
```

### 기술 스택

- **Language / Build**: Java 21, Gradle Wrapper (`gradlew` / `gradlew.bat`)
- **UI**: Java Swing, FlatLaf `3.6.1`, Java2D 커스텀 드로잉
- **Network / Codec**: Java TCP Socket, Gson `2.13.1` (`common` 모듈)
- **Server Auth / Logging**: jBCrypt `0.4`, SLF4J `2.0.20`, Logback `1.6.6`
- **External BGM Tools**: `yt-dlp`, `ffmpeg` → Java Sound API(`SourceDataLine`) PCM 스트리밍
- **Test**: JUnit 5 (`junit-jupiter`), Mockito `5.18.0` (`server`)

---

## 사전 요구사항

1. **JDK 21** 이상 설치
2. **`yt-dlp` 및 `ffmpeg`** *(채팅방 외부 링크 배경음악 재생 시 필요)*
   - 미설치 상태에서도 회원가입·채팅·미니게임 등 다른 모든 기능은 정상 동작하며, 직접 `.wav` 링크를 제외한 유튜브 등 외부 링크 재생 시에만 설치 안내가 표시됩니다.

---

## `yt-dlp` 및 `ffmpeg` 설치 방법

클라이언트는 외부 링크(유튜브 등)에서 오디오 스트림을 추출하기 위해 **`yt-dlp`**를, Java 표준 `SourceDataLine`용 44.1kHz 16-bit 스테레오 PCM으로 실시간 디코딩하기 위해 **`ffmpeg`**를 사용합니다.

### 1. Windows (권장: `winget` 설치)

PowerShell 또는 명령 프롬프트에서 아래 두 명령어를 순서대로 실행합니다.

```powershell
winget install yt-dlp.yt-dlp
winget install Gyan.FFmpeg
```

설치 후 **새 터미널과 IDE(IntelliJ 등)를 다시 시작한 다음**, 아래 명령어로 `PATH` 등록과 버전을 확인합니다.

```powershell
yt-dlp --version
ffmpeg -version
```

> 참고: 이미 열려 있는 IDE나 터미널은 변경된 `PATH`를 반영하지 못하므로 반드시 재시작해야 합니다.

### 2. Windows (수동 설치 / `tools` 번들 폴더 배치)

`PATH`를 수정하지 않고 프로젝트 또는 배포 폴더에 직접 포함해 실행하려면 아래 경로에 바이너리를 배치할 수 있습니다.

1. `yt-dlp.exe` 다운로드: [yt-dlp 공식 릴리즈](https://github.com/yt-dlp/yt-dlp/releases)에서 Windows용 `yt-dlp.exe` 다운로드
2. `ffmpeg.exe` 다운로드: [Gyan.dev FFmpeg 빌드](https://www.gyan.dev/ffmpeg/builds/) (`ffmpeg-release-essentials.zip`) 또는 [BtbN FFmpeg 릴리즈](https://github.com/BtbN/FFmpeg-Builds/releases) 압축 해제 후 `bin\ffmpeg.exe` 준비
3. 프로젝트 실행 루트(또는 빌드 산출물 루트)의 아래 폴더에 두 파일을 배치:

```text
bubbling/
└── tools/
    └── windows/
        ├── yt-dlp.exe
        └── ffmpeg.exe
```

### 3. macOS (Homebrew)

```bash
brew install yt-dlp ffmpeg
yt-dlp --version
ffmpeg -version
```

*(수동 번들 폴더를 사용할 경우 `tools/macos/yt-dlp`, `tools/macos/ffmpeg` 경로를 인식합니다.)*

### 4. Linux (Ubuntu / Debian 기준)

```bash
sudo apt update && sudo apt install -y ffmpeg
mkdir -p ~/.local/bin
curl -L https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp -o ~/.local/bin/yt-dlp
chmod a+rx ~/.local/bin/yt-dlp
```

`~/.local/bin`이 `PATH`에 포함되어 있는지 확인하고 버전을 점검합니다.

```bash
yt-dlp --version
ffmpeg -version
```

*(수동 번들 폴더를 사용할 경우 `tools/linux/yt-dlp`, `tools/linux/ffmpeg` 경로를 인식합니다.)*

### 5. 클라이언트 실행 파일 탐색 우선순위 및 수동 경로 지정

클라이언트의 `BgmToolConfig`는 아래 우선순위로 `yt-dlp`와 `ffmpeg` 경로를 찾습니다.

1. **코드 명시 경로** (`BgmToolConfig` 생성자 전달 시)
2. **JVM 시스템 프로퍼티**
   ```text
   -Dbubbling.ytdlp.path="C:\path\to\yt-dlp.exe"
   -Dbubbling.ffmpeg.path="C:\path\to\ffmpeg.exe"
   ```
3. **환경변수**: `BUBBLING_YTDLP_PATH`, `BUBBLING_FFMPEG_PATH`
4. **`client/src/main/resources/client.properties` 선택 설정 키**
   ```properties
   bgm.ytdlp.path=C:/path/to/yt-dlp.exe
   bgm.ffmpeg.path=C:/path/to/ffmpeg.exe
   ```
5. **실행 위치 번들 폴더**: `tools/windows/` (OS별 `tools/macos/`, `tools/linux/`) 및 `tools/`
6. **OS `PATH`**

### 6. BGM 재생 문제 해결 (트러블슈팅)

- **"실행 파일을 찾을 수 없어 배경음악을 재생할 수 없어요" 알림이 뜨는 경우**
  - `winget install` 직후라면 IDE 및 실행 중인 클라이언트를 완전히 종료 후 재시작하세요.
  - 계속 인식되지 않으면 `where.exe yt-dlp`, `where.exe ffmpeg`(Windows) 또는 `which yt-dlp ffmpeg`(macOS/Linux)로 실제 경로를 확인한 뒤 JVM 옵션(`-Dbubbling.ytdlp.path`, `-Dbubbling.ffmpeg.path`)이나 `tools/windows/` 폴더에 직접 지정하세요.
- **유튜브 특정 링크 재생이 갑자기 실패하는 경우**
  - 유튜브 추출 규칙 변경에 대응하려면 `yt-dlp`를 최신 버전으로 업데이트하세요.
    ```powershell
    yt-dlp -U
    ```
  - 비공개, 삭제됨, 연령 제한, 지역 제한 영상은 외부 추출이 차단될 수 있습니다.

---

## 설정 및 실행 방법

### 1. 서버 · 클라이언트 기본 설정

- **서버 설정** (`server/src/main/resources/server.properties`)
  ```properties
  server.port=8088
  server.max-clients=10
  bubble.max-per-user=1
  bubble.default-expiration=3600
  ```
- **클라이언트 설정** (`client/src/main/resources/client.properties`)
  ```properties
  server.host=127.0.0.1
  server.port=8088
  client.width=1600
  client.height=900
  client.min-width=1000
  client.min-height=600
  ```
- *(선택)* 개발용 더미 데이터 시딩이 필요할 때는 `server/src/main/resources/seed.properties`(Git 추적 제외)에 아래 옵션을 설정할 수 있습니다.
  ```properties
  seed.enabled=false
  seed.users=false
  seed.bubbles=false
  seed.chats=false
  ```

### 2. 빌드 및 단위 테스트

Windows (PowerShell):

```powershell
# 전체 테스트
.\gradlew.bat test

# 모듈별 컴파일 / 테스트
.\gradlew.bat :common:test
.\gradlew.bat :server:test
.\gradlew.bat :client:classes
.\gradlew.bat :client:test
```

macOS / Linux:

```bash
./gradlew test
./gradlew :client:test
```

### 3. 애플리케이션 실행 순서

1. **서버 실행**: IDE에서 `server/src/main/java/ServerApplication.java`의 `main()` 실행 (기본 포트 `8088`)
2. **클라이언트 실행**: IDE에서 `client/src/main/java/bubbling/client/ClientApplication.java`의 `main()` 실행 (여러 클라이언트 실행 가능)

---

## 서드파티 및 라이선스 안내

- 공룡 달리기 미니게임 스프라이트(`client/src/main/resources/game/200-offline-sprite.png`): Chromium 오픈소스 프로젝트 BSD-3-Clause 라이선스 적용 ([THIRD_PARTY_LICENSE_TREX.txt](client/src/main/resources/game/THIRD_PARTY_LICENSE_TREX.txt) 참고)
- 외부 BGM 도구: `yt-dlp` (Unlicense), `ffmpeg` (LGPL/GPL — 별도 설치 또는 번들 도구로 실행 시 외부 프로세스로 호출)
