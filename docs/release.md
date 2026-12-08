# 새 판 내놓기 (일반 사용자용 설치 파일)

일반 사용자는 공개 다운로드 레포 **UHI-team/MOMMY-play**(소스 없음, 설치 파일과 안내만)에서 한 줄로 설치한다.
소스는 이 비공개 레포에 두고, 여기서 만든 패키지를 그 레포의 릴리스에 올린다.

| 무엇 | 어디 |
|---|---|
| 패키지 만드는 스크립트 | `scripts/package.sh` (jpackage, Java 포함 앱. 맥은 `.app`, 윈도우는 `MOMMY.exe` 폴더) |
| 자동 빌드 | `.github/workflows/package.yml` (맥 Apple Silicon·맥 Intel·윈도우) |
| 공개 레포에 올릴 파일 | `packaging/play/` (README.md, install.sh, install.ps1) |
| 앱 아이콘 | `packaging/icons/` (표지 그림의 단추 눈 인형) |

**모든 push·릴리스는 uhiteam 계정으로 한다** (`PUSH_ACCOUNT=uhiteam`, gh 는 `gh auth switch --user uhiteam` 뒤에).

## 순서

1. 코드를 고치고 테스트(`./gradlew test`)를 통과시킨 뒤 커밋·push 한다.
2. **서버와 클라이언트의 판을 맞춘다.** 프로토콜이 바뀌었으면 서버도 새 판으로 올린다.
   ```bash
   scripts/deploy-aws.sh 54.116.78.201 ~/Downloads/mommy-seoul-key.pem
   ```
3. GitHub → Actions → **게임 패키지 만들기** → Run workflow (버전 예: `1.0.1`). 또는:
   ```bash
   gh workflow run package.yml --repo UHI-team/MOMMY -f version=1.0.1
   ```
4. 다 돌면 zip 세 개를 받는다 (하루 뒤 지워진다).
   ```bash
   gh run download <실행 번호> --repo UHI-team/MOMMY --dir build/release
   ```
5. 공개 레포에 릴리스를 만든다. 파일 이름은 설치 스크립트가 찾는 이름 그대로여야 한다:
   `MOMMY-mac-arm64.zip`, `MOMMY-mac-x86_64.zip`, `MOMMY-windows-x64.zip`
   ```bash
   gh release create v1.0.1 --repo UHI-team/MOMMY-play --title "MOMMY 1.0.1" --notes "바뀐 점…" build/release/*/*.zip
   ```
   설치 스크립트는 항상 **최신 릴리스**(`releases/latest/download/…`)를 받으므로, 테스터는 같은 한 줄을 다시 치면 업데이트된다.

## 참고

- 맥에서 직접 만들 때(`scripts/package.sh`)는 지금 맥의 칩(arm64 또는 x86_64)용만 만들어진다. 바탕화면(iCloud) 폴더에서는 앱 서명이 막혀서 스크립트가 임시 폴더에서 만든다.
- 앱에는 서명(개발자 인증)이 없다. 한 줄 설치(curl·PowerShell)로 받으면 맥·윈도우 경고가 거의 뜨지 않는다. 브라우저로 zip 을 직접 받으면 맥은 "확인되지 않은 개발자", 윈도우는 SmartScreen 경고가 뜰 수 있다.
- 클라이언트는 옵션 없이 켜지면 팀 서버(`GameConfig.PUBLIC_HOST`)로 접속한다.
- 비공개 레포의 Actions 무료 사용량은 한 달 2,000분(맥은 10배로 센다). 새 판을 낼 때만 돌린다.
