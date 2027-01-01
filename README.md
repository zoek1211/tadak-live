<p align="center">
  <img src="desktop/app-icon.svg" width="128" alt="타닥 라이브 로고">
</p>

<h1 align="center">타닥 라이브</h1>

<p align="center">
  <b>불 켜면 모인다.</b><br>
  휴대폰 하나로 라이브를 켜면, 사람들이 불가에 둘러앉듯 모여 함께 보고 이야기하고 후원하는 방송 서비스입니다.
</p>

<p align="center">
  <a href="https://tadak.zoek.im"><img src="https://img.shields.io/badge/%EC%9B%B9%EC%97%90%EC%84%9C_%EB%B3%B4%EA%B8%B0-tadak.zoek.im-ff7a2f?style=for-the-badge&logo=googlechrome&logoColor=white" alt="웹에서 보기"></a>
  <a href="https://tadak.zoek.im/download"><img src="https://img.shields.io/badge/%EC%95%B1_%EB%B0%9B%EA%B8%B0-Windows_%C2%B7_macOS-16120f?style=for-the-badge&logo=tauri&logoColor=ffc56b" alt="앱 받기"></a>
  <a href="https://github.com/zoek1211/tadak-live/releases/latest"><img src="https://img.shields.io/github/v/release/zoek1211/tadak-live?style=for-the-badge&label=%EC%B5%9C%EC%8B%A0%20%EC%95%B1&color=ffc56b&labelColor=16120f" alt="최신 데스크톱 앱 버전"></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java_25-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 25"> <img src="https://img.shields.io/badge/Spring_Boot_4.1-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 4.1"> <img src="https://img.shields.io/badge/Thymeleaf-005F0F?style=flat-square&logo=thymeleaf&logoColor=white" alt="Thymeleaf"> <img src="https://img.shields.io/badge/WebRTC-333333?style=flat-square&logo=webrtc&logoColor=white" alt="WebRTC"> <img src="https://img.shields.io/badge/Tauri_2-24C8D8?style=flat-square&logo=tauri&logoColor=black" alt="Tauri 2"> <img src="https://img.shields.io/badge/TypeScript-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript"> <img src="https://img.shields.io/badge/Vite-646CFF?style=flat-square&logo=vite&logoColor=white" alt="Vite"> <img src="https://img.shields.io/badge/Docker-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker"> <img src="https://img.shields.io/badge/Caddy-1F88C0?style=flat-square&logo=caddy&logoColor=white" alt="Caddy"> <img src="https://img.shields.io/badge/Oracle_Cloud-F80000?style=flat-square" alt="Oracle Cloud"> <img src="https://img.shields.io/badge/Cloudflare-F38020?style=flat-square&logo=cloudflare&logoColor=white" alt="Cloudflare"> <img src="https://img.shields.io/badge/GitHub_Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="GitHub Actions">
</p>

- **라이브 방송:** 휴대폰 카메라·마이크로 송출하고 다른 화면에서 실시간으로 봅니다. 영상은 WebRTC로 기기끼리 직접 오가고, 서버는 연결(시그널링)만 이어 줍니다. 끝난 라이브는 다시 볼 수 없어 방송 목록에 보이지 않고, 방송한 사람만 머리글 닉네임 → 내 정보 → 내 라이브 기록(`/account/lives`, 최신순 20개씩)에서 찾아 지울 수 있습니다.
- **다시 보기:** 영상 파일을 올리거나 영상 주소를 넣어 녹화방송을 등록하고 바로 재생합니다.
- **회원과 댓글:** 회원가입·로그인한 사람만 방송을 만들고 댓글을 씁니다. 방송은 만든 사람만, 댓글은 쓴 사람만 고치고 지울 수 있고, 권한은 서버가 매번 검사합니다. 목록·시청·댓글 읽기는 로그인 없이 공개입니다.
- **로그인 유지:** 앱에서는 로그인하면 껐다 켜도 30일 동안 유지됩니다. 웹에서는 로그인 화면의 "30일 동안 로그인 유지"를 고른 경우에만 유지됩니다(공용 컴퓨터를 생각해 꺼짐이 기본). 로그아웃하면 서버의 토큰도 지워져 복사한 쿠키와 그 쿠키로 만든 세션도 더는 로그인되지 않습니다. 운영자 화면(`/admin/**`)은 비밀번호로 로그인한 세션만 들어갈 수 있습니다([ADR 0006](docs/adr/0006-remember-login-with-stable-db-token.md)).
- **로그아웃한 뒤의 뒤로 가기:** 로그아웃·탈퇴했거나 다른 회원이 로그인한 뒤 뒤로 가도, 전에 로그인해서 본 화면("내 정보" 등)은 다시 보이지 않고 서버에서 새로 받습니다. 로그인이 그대로면 뒤로 가기는 입력하던 글까지 그대로 되살립니다. 자바스크립트를 끈 브라우저에서는 옛 화면이 보일 수 있습니다.
- **회원 탈퇴:** 머리글 닉네임 → 내 정보 → 회원 탈퇴에서 비밀번호를 다시 넣어 탈퇴합니다. 내 방송·댓글은 지워지고, 후원 기록은 "탈퇴한 회원"으로 남습니다(회원 행은 익명화, [ADR 0005](docs/adr/0005-anonymize-member-on-deletion.md)). 탈퇴 비밀번호는 세션당 5번까지 틀릴 수 있고(계정 단위가 아니라 세션 단위), 로그인 자체의 시도 횟수 제한은 아직 없습니다. 다른 기기에 로그인해 있던 세션은 다음 요청에서 끊기고, 로그인 유지도 모두 끝납니다. 설정 `chzzk.account.deletion-enabled`(기본 꺼짐)로 켜고 끄며, 공개 서버는 [deploy/k3s/app.yaml](deploy/k3s/app.yaml)에서 켭니다. 지원 페이지(`/support`)에서도 계정 화면으로 안내합니다.
- **후원(장작 넣기):** 토스페이먼츠 테스트 결제로 방송한 사람에게 후원합니다. 서버가 토스에 승인을 다시 확인한 뒤에만 합계에 더합니다.
- **데스크톱 앱:** Windows·macOS 앱이 공개 서버의 방송 목록을 받아 보여 주고, 녹화방송을 앱 안에서 재생합니다.

<!-- 홈(방송 목록) 전체 화면. 로컬 서버에서 테스트 계정으로 라이브를 하나 켜고 찍었다. 디자인을 바꾸면 다시 찍어 이 파일을 바꾼다 -->
![타닥 라이브 홈: 노을 진 숲 앞의 라이브 화면, 장작에 앉은 타닥이와 옆에 앉기 버튼, 다시 보기 카드](docs/images/main-page.webp)

## 공개 주소

| 무엇 | 주소 |
| --- | --- |
| 웹 서비스 | <https://tadak.zoek.im> |
| 앱 받기(다운로드 페이지) | <https://tadak.zoek.im/download> |
| 개인정보처리방침 | <https://tadak.zoek.im/privacy> |
| 이용약관 | <https://tadak.zoek.im/terms> |
| 지원(문의) | <https://tadak.zoek.im/support> |
| 방송 목록 API | <https://tadak.zoek.im/api/broadcasts> |
| 상태 확인 | <https://tadak.zoek.im/actuator/health> |
| 데스크톱 설치 파일 | [GitHub Releases(최신)](https://github.com/zoek1211/tadak-live/releases/latest) |

> 도메인 전에 쓰던 임시 주소 `https://129-221-138-89.sslip.io` 도 같은 서버로 계속 응답합니다. 데스크톱 앱 0.1.5 이하가 이 주소를 기본값으로 들고 있기 때문입니다.

**도메인**

| 항목 | 내용 |
| --- | --- |
| 도메인 | `zoek.im` |
| 상태 | 등록 완료, 서비스 주소 `tadak.zoek.im` 연결 |
| 최초 등록 비용 | 10,768원 |
| 갱신 비용 | 18,854원(자동 갱신) |
| DNS | 네임서버를 Cloudflare로 두고 A 레코드 `tadak` → VM 예약 공인 IP(프록시 끔, DNS only). Caddy가 이 주소로 Let's Encrypt 인증서를 받습니다 |

도메인 외에 드는 비용은 없습니다(서버는 OCI Always Free 한도 안). 결제 수단 등 결제 정보는 저장소에 두지 않습니다.

## 목차

- [빠른 실행(로컬)](#빠른-실행로컬)
- [휴대폰으로 송출하기](#휴대폰으로-송출하기)
- [후원 켜기](#후원-켜기)
- [배포 구성](#배포-구성)
  - [서버 배포 설정](#서버-배포-설정)
  - [운영 DB 스키마 확인](#운영-db-스키마-확인)
  - [클라이언트 빌드·패키징 설정](#클라이언트-빌드패키징-설정)
  - [다운로드 페이지](#다운로드-페이지)
  - [개인정보처리방침·지원](#개인정보처리방침지원)
  - [운영자 설정과 신고 처리](#운영자-설정과-신고-처리)
  - [비밀 값과 결제 정보](#비밀-값과-결제-정보)
- [K3s 오토스케일](#k3s-오토스케일)
  - [K3s 설치와 이미지](#k3s-설치와-이미지)
  - [Deployment·Service·HPA와 공개 도메인 연결](#deploymentservicehpa와-공개-도메인-연결)
  - [최대 파드 수 산정](#최대-파드-수-산정)
  - [파드가 바뀌어도 남는 데이터](#파드가-바뀌어도-남는-데이터)
  - [단일 VM 장애의 영향](#단일-vm-장애의-영향)
  - [부하 도구와 확인 절차](#부하-도구와-확인-절차)
  - [검증 기록](#검증-기록)
- [재현 절차](#재현-절차)
- [방송 목록 API](#방송-목록-api)
- [데스크톱 앱](#데스크톱-앱)
- [모바일 앱(개발 중)](#모바일-앱개발-중)
- [환경변수](#환경변수)
- [기술 구성](#기술-구성)
- [이 프로젝트의 출발점](#이-프로젝트의-출발점)

## 빠른 실행(로컬)

필요한 것: JDK 25 이상 (Gradle은 래퍼가 내려받습니다)

```bash
./gradlew bootRun
```

브라우저에서 <http://localhost:8080> 을 엽니다. 방송을 만들거나 댓글을 쓰려면 머리글의 **회원가입** 으로 가입하세요(가입하면 바로 로그인됩니다). 8080 포트를 다른 프로그램이 쓰고 있다면 `PORT=9090 ./gradlew bootRun` 처럼 포트를 바꿉니다.

데이터(H2 DB 파일과 올린 영상)는 `./data` 에 저장되어 서버를 다시 켜도 남습니다. 처음 상태로 돌리려면 서버를 끄고 `data/` 를 지웁니다.

```bash
./gradlew test                     # 테스트 (일부는 Docker가 켜져 있어야 실행됨)
./gradlew bootJar && java -jar build/libs/chzzk-0.0.1-SNAPSHOT.jar   # jar로 실행
docker build -t tadak-live .       # 배포와 같은 컨테이너 이미지
```

## 휴대폰으로 송출하기

휴대폰 브라우저는 **HTTPS 주소에서만** 카메라·마이크를 엽니다. 공개 주소(<https://tadak.zoek.im>)는 이미 HTTPS라 휴대폰에서 바로 로그인 → **불 피우기** 로 방송을 시작하면 됩니다.

로컬 서버로 시험할 때는 cloudflared 임시 터널이 가장 간단합니다(계정·인증서 필요 없음).

1. [cloudflared](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/) 를 설치합니다 (macOS: `brew install cloudflared`).
2. 서버를 띄운 채로 다른 터미널에서 터널을 엽니다.

   ```bash
   cloudflared tunnel --url http://localhost:8080
   ```

3. 출력에 나오는 `https://<임의이름>.trycloudflare.com` 주소를 휴대폰에서 열고, 로그인한 뒤 **불 피우기** 로 방송을 시작합니다.
4. 컴퓨터 브라우저의 목록 "지금 타는 중"에서 그 라이브를 눌러 시청합니다.

서로 다른 네트워크라 영상이 안 오면 [TURN 중계](#turn-중계-켜기)를 켜세요. 직접 HTTPS(자체 서명 키스토어)와 카메라 권한 문제 해결은 [과제 문서의 휴대폰 연결 방법](docs/chzzk-assignment-README.md#휴대폰-연결-방법)에 있습니다.

## 후원 켜기

실제 돈이 오가지 않는 **테스트 결제** 만 씁니다.

1. [토스페이먼츠 개발자센터](https://developers.tosspayments.com)에서 **API 개별 연동 키** 의 테스트 키를 확인합니다. 클라이언트 키는 `test_ck_`, 시크릿 키는 `test_sk_` 로 시작합니다.
2. 두 값을 환경변수로 넣고 서버를 띄웁니다. 시크릿 키는 저장소에 커밋하지 마세요.

   ```bash
   TOSS_CLIENT_KEY=test_ck_<클라이언트키> TOSS_SECRET_KEY=test_sk_<시크릿키> ./gradlew bootRun
   ```

키가 하나라도 없으면 후원만 꺼진 채로 앱이 뜹니다. 공개 서버에서는 GitHub Secrets에 넣은 테스트 키를 배포가 VM에 넣습니다([비밀 값과 결제 정보](#비밀-값과-결제-정보)). 웹훅 등록 같은 자세한 내용은 [과제 문서의 4단계](docs/chzzk-assignment-README.md#4단계-도네이션)에 있습니다.

## 배포 구성

```text
 개발자 ── PR 병합 ──▶ main ──┬─▶ deploy.yml ─ 테스트 → arm64 이미지 → GHCR ─ SSH ─▶ OCI VM 한 대(2 OCPU·12GB, arm64)
                              │                                                       ├─ Docker: Caddy :80/:443 (Let's Encrypt)
                              │                                                       └─ K3s 단일 노드(네임스페이스 tadak)
                              │                                                            ├─ 백엔드 Deployment chzzk(2~4 파드, HPA)
                              │                                                            ├─ Service chzzk(NodePort 30080, VM 안에서만)
                              │                                                            └─ Postgres · Redis · 영상 볼륨(local-path)
                              └─▶ desktop.yml(desktop/ 바뀔 때) ─ Windows·macOS 빌드 ─▶ GitHub Release(latest)

 방문자 ── https://tadak.zoek.im ──▶ Caddy ──▶ 127.0.0.1:30080 ──▶ Service ──▶ 준비된 백엔드 파드
 데스크톱 앱 ── /api/broadcasts·영상 ──▶ 같은 주소          /download 의 받기 버튼 ──▶ GitHub Release 파일
```

설계와 완료 기준: [CAPABILITY-MAP.md](CAPABILITY-MAP.md)(모듈 지도) · [SPEC-vm-host.md](SPEC-vm-host.md) · [SPEC-backend-deploy.md](SPEC-backend-deploy.md) · [SPEC-broadcast-api.md](SPEC-broadcast-api.md) · [SPEC-desktop-app.md](SPEC-desktop-app.md) · [SPEC-download-page.md](SPEC-download-page.md) · [SPEC-mobile-app.md](SPEC-mobile-app.md) · [CAPABILITY-MAP-mobile.md](CAPABILITY-MAP-mobile.md) · [SPEC-ios-release.md](SPEC-ios-release.md). 작업 기록은 GitHub 이슈에, iOS 출시 절차와 결과는 [docs/release/ios.md](docs/release/ios.md)에 있습니다.

### 서버 배포 설정

**서버:** Oracle Cloud Always Free VM 한 대(싱가포르 리전), `VM.Standard.A1.Flex` 2 OCPU·12GB(arm64), Ubuntu 24.04. 무료 한도(A1 합계 4 OCPU·24GB) 안에서 가장 넉넉한 사양이라 골랐습니다. 만들기 전 점검에서 A1 한도가 모두 남아 있었고, 재고 부족 없이 첫 시도에 만들어졌습니다. 무료 한도 밖 자원은 쓰지 않으며, 과금이 생기면 바로 알 수 있게 월 1 USD 예산과 0.01 USD 초과 메일 알림을 걸어 두었습니다. 백엔드는 이 VM의 단일 노드 K3s에서 클러스터 모드(Postgres·Redis·공유 영상 볼륨)로 돌고, HPA가 부하에 따라 파드 수를 2~4개로 조절합니다([K3s 오토스케일](#k3s-오토스케일)).

**주소와 HTTPS:** 예약 공인 IP(인스턴스를 다시 만들어도 유지)에 Cloudflare DNS A 레코드 `tadak.zoek.im` 을 연결했습니다(Cloudflare 프록시는 쓰지 않음). 예전 sslip.io 임시 주소도 같은 Caddy가 함께 받습니다. Caddy가 Let's Encrypt 인증서를 받고 갱신하며, HTTP는 HTTPS로 넘깁니다. 인터넷에 열린 포트는 22·80·443뿐입니다. 백엔드는 K3s Service의 NodePort(30080)로만 닿는데, OCI 보안 목록과 OS 방화벽이 이 포트를 열지 않아 VM 안의 Caddy만 씁니다.

| 파일 | 하는 일 |
| --- | --- |
| [deploy/oci/preflight.sh](deploy/oci/preflight.sh) | 읽기 전용 점검: 홈 리전, 무료 한도 남은 양, 이미지. 아무것도 만들지 않음 |
| [deploy/oci/budget.sh](deploy/oci/budget.sh) | 월 예산·과금 알림 생성(알림 주소는 실행할 때 환경변수로만) |
| [deploy/oci/provision.sh](deploy/oci/provision.sh) | VCN·서브넷·보안 목록(22/80/443)·인스턴스·예약 IP 생성(있으면 재사용), CI 전용 `deploy` 사용자, 설정 업로드. 다시 실행해도 안전 |
| [deploy/oci/cloud-init.yaml](deploy/oci/cloud-init.yaml) | 인스턴스 첫 부팅: Docker 설치, OS 방화벽 80/443 개방 |
| [deploy/oci/verify.sh](deploy/oci/verify.sh) | 외부에서 확인: 인증서·HTTP→HTTPS·8080 차단, `--app` 이면 앱 화면·헬스·쿠키 Secure·목록 API·다운로드 링크 |
| [deploy/vm/compose.yaml](deploy/vm/compose.yaml) | VM의 Compose: Caddy만(호스트 네트워크, 80/443, 인증서 볼륨) |
| [deploy/vm/Caddyfile](deploy/vm/Caddyfile) | `reverse_proxy 127.0.0.1:30080`(K3s NodePort), 인증서 발급처를 Let's Encrypt로 고정 |
| [deploy/k3s/install.sh](deploy/k3s/install.sh) | VM에서 root로 한 번: 파드 대역 방화벽 허용, K3s 설치(Traefik·ServiceLB 끔, kubelet 예약 자원), `deploy` 사용자 kubeconfig |
| [deploy/k3s/](deploy/k3s/) | 매니페스트: [namespace.yaml](deploy/k3s/namespace.yaml), [data.yaml](deploy/k3s/data.yaml)(Postgres·Redis), [app.yaml](deploy/k3s/app.yaml)(영상 볼륨·Deployment·Service·HPA) |
| [deploy/vm/deploy.sh](deploy/vm/deploy.sh) | VM에서 `deploy` 사용자로: Secret·Postgres·Redis·백엔드 적용 → 롤아웃·`/actuator/health` 확인, 실패하면 `kubectl rollout undo` |
| [.github/workflows/load.yml](.github/workflows/load.yml) | 수동 실행: GitHub 러너에서 k6로 공개 주소에 부하 |
| [Dockerfile](Dockerfile) | JDK 25로 빌드 → JRE 25로 실행(비루트) |
| [.github/workflows/deploy.yml](.github/workflows/deploy.yml) | `main` 푸시·수동 실행: 테스트 → arm64 러너에서 이미지 빌드·GHCR(`ghcr.io/zoek1211/tadak-live:<커밋 SHA>`) → 고정 호스트 키로 SSH, 설정 업로드, `deploy.sh` |

배포는 롤링 업데이트(새 파드가 준비된 뒤 옛 파드를 내림)라 끊기지 않습니다. DB·세션·영상은 백엔드 파드 밖(Postgres·Redis·영상 볼륨)에 있어 재배포해도 남습니다. **백업은 아직 없습니다.** 수동 재배포는 `gh workflow run deploy.yml` 입니다.

### 운영 DB 스키마 확인

스키마는 `ddl-auto=update` 로 관리합니다. 인덱스를 만들지 못해도 경고 로그만 남고 서버는 그대로 뜰 수 있어, 엔티티에 인덱스나 열을 더한 배포 뒤에는 실제로 생겼는지 봅니다. enum 에 값을 더했을 때는 CHECK 제약도 봅니다: 열을 만들 때 허용 값 목록이 제약으로 들어갔다면 `update` 가 그 목록을 고치지 않아, 새 값을 처음 저장할 때 실패할 수 있습니다. 이 확인은 **미리 묻지 않고 해도 되는 예외**입니다. 조건은 두 가지입니다.

- **스키마 정보만 봅니다:** `pg_indexes`, `information_schema.tables`, `information_schema.columns`, `pg_constraint`(제약의 정의). 회원·방송 같은 테이블의 행은 읽지 않습니다. `pg_stats`(열의 실제 값 표본)와 `pg_stat_activity`(실행 중인 쿼리)에는 데이터가 섞여 있어 이 예외에 들어가지 않습니다.
- **연결을 읽기 전용으로 엽니다:** 아래의 `PGOPTIONS` 를 빼지 않습니다. 명령을 잘못 써도 데이터가 바뀌지 않게 하려는 것입니다.

```bash
# VM 에서. live_broadcast 를 확인할 테이블 이름으로 바꾼다
# 인덱스
kubectl -n tadak exec deploy/postgres -- env PGOPTIONS='-c default_transaction_read_only=on' psql -U chzzk -d chzzk -c "select indexname, indexdef from pg_indexes where tablename = 'live_broadcast'"
# 열
kubectl -n tadak exec deploy/postgres -- env PGOPTIONS='-c default_transaction_read_only=on' psql -U chzzk -d chzzk -c "select column_name, data_type, is_nullable from information_schema.columns where table_name = 'live_broadcast' order by ordinal_position"
# 제약(CHECK 의 허용 값 포함)
kubectl -n tadak exec deploy/postgres -- env PGOPTIONS='-c default_transaction_read_only=on' psql -U chzzk -d chzzk -c "select conname, pg_get_constraintdef(oid) from pg_constraint where conrelid = 'live_broadcast'::regclass"
```

기본 키 인덱스는 늘 나오므로, 인덱스나 열이 0행이면 빠진 것이 아니라 테이블 이름을 잘못 썼을 가능성이 큽니다.

### 클라이언트 빌드·패키징 설정

| 파일 | 하는 일 |
| --- | --- |
| [desktop/](desktop/) | Tauri 2 + TypeScript(Vite) 앱 소스, 테스트(`desktop/test`, Vitest) |
| [desktop/src-tauri/tauri.conf.json](desktop/src-tauri/tauri.conf.json) | 앱 이름·식별자(`live.tadak.desktop`)·창·CSP, 번들 설정(macOS ad-hoc 서명 `-`, 최소 macOS 11) |
| [desktop/src-tauri/capabilities/default.json](desktop/src-tauri/capabilities/default.json) | 권한: 로컬 앱 창에만 창 열기·브라우저 열기. 원격 웹 창에는 권한 없음 |
| [desktop/package.json](desktop/package.json) · [pnpm-lock.yaml](desktop/pnpm-lock.yaml) | 프런트엔드 의존성(pnpm 버전 고정) |
| [.github/workflows/desktop.yml](.github/workflows/desktop.yml) | PR(`desktop/` 변경): 테스트·타입 검사 + 빌드만. `main` 푸시(`desktop/` 변경): 버전 `0.1.<실행 번호>` 로 Windows NSIS `.exe`(x64)·macOS 유니버설 `.dmg` 빌드 → Release `desktop-v0.1.N`(latest)에 고정 이름으로 올림. iOS·Android 전용 파일이나 테스트만 바뀐 푸시는 빌드만 하고 릴리스는 건너뜀 |

- 앱이 붙는 서버 주소는 빌드할 때 저장소 변수 `TADAK_HOST` 로 정합니다(`VITE_TADAK_API_BASE=https://<TADAK_HOST>`).
- 설치 파일 이름은 고정입니다: `Tadak-Live-windows-x64-setup.exe`, `Tadak-Live-macos-universal.dmg`. 그래서 `https://github.com/zoek1211/tadak-live/releases/latest/download/<파일 이름>` 이 항상 최신 파일입니다.
- 코드 서명은 하지 않습니다(유료 인증서). macOS는 ad-hoc 서명만 해서 "손상된 앱" 대신 "확인할 수 없음" 경고가 뜨고, 다운로드 페이지의 안내대로 열 수 있습니다.

### 다운로드 페이지

`/download` 는 별도 서버 없이 **백엔드 안 Thymeleaf 페이지**로 들어 있어 백엔드와 함께 배포됩니다(위 `deploy.yml`). 설치 파일은 VM에 두지 않고 GitHub Release로 링크합니다.

| 파일 | 하는 일 |
| --- | --- |
| [download/DownloadController.java](src/main/java/kr/devcourse/chzzk/download/DownloadController.java) | `GET /download`(비로그인 공개) |
| [download/DesktopDownloads.java](src/main/java/kr/devcourse/chzzk/download/DesktopDownloads.java) | 설치 파일 주소 = 설정 `chzzk.desktop.download-base` + 고정 파일 이름 |
| [templates/download/index.html](src/main/resources/templates/download/index.html) | 페이지: OS별 받기, 지원 대상, macOS·Windows 경고 넘기는 법, 휴대폰 안내, "이 컴퓨터용" 표시 |
| [templates/fragments/layout.html](src/main/resources/templates/fragments/layout.html) | 모든 화면 머리글의 **앱 받기** 링크 |
| [application.properties](src/main/resources/application.properties) | `chzzk.desktop.download-base`(환경변수 `CHZZK_DESKTOP_DOWNLOAD_BASE`, 기본: GitHub Releases 최신) |

### 개인정보처리방침·지원

`/privacy`, `/support` 도 백엔드 안 Thymeleaf 페이지(비로그인 공개)이고, App Store Connect의 "개인정보 처리방침 URL"·"지원 URL"에 넣는 주소입니다. 계약: [SPEC-legal-pages.md](SPEC-legal-pages.md)

| 파일 | 역할 |
| --- | --- |
| [legal/LegalController.java](src/main/java/kr/devcourse/chzzk/legal/LegalController.java) | `GET /privacy`, `GET /terms`(이용약관, 가입 시 필수 동의), `GET /support` |
| [legal/LegalProperties.java](src/main/java/kr/devcourse/chzzk/legal/LegalProperties.java) | 연락 이메일 `chzzk.legal.contact-email`(환경변수 `CHZZK_LEGAL_CONTACT_EMAIL`, 기본 `support@zoek.im`), 시행일 `chzzk.legal.effective-date`, 탈퇴 안내·처리 범위를 고르는 `chzzk.account.deletion-enabled`, 중계 서버 안내를 고르는 TURN 키 설정(`live.TurnSettings`) |

처리방침은 코드가 실제로 저장하는 것만 적습니다. **저장하는 항목을 바꾸는 PR은 [privacy.html](src/main/resources/templates/legal/privacy.html)과 시행일도 함께 고칩니다.**

### 운영자 설정과 신고 처리

회원은 남의 댓글·방송·회원을 신고하고 다른 회원을 차단할 수 있습니다(App Store 심사 요건). 신고는 **운영자**가 `/admin/reports` 에서 처리합니다. 계약: [SPEC-ugc-moderation.md](SPEC-ugc-moderation.md)

**운영자 정하기.** 역할 테이블이 없고, 환경변수 `CHZZK_ADMINS` 에 `회원 번호:로그인 아이디` 쌍을 쉼표로 적습니다(예: `12:myloginid`). **둘 다 맞아야** 운영자입니다. 아이디만 보면 운영자가 탈퇴한 뒤 그 아이디로 새로 가입한 사람이, 번호만 보면 DB를 새로 만든 뒤 같은 번호를 받은 낯선 가입자가 운영자가 되기 때문입니다. 형식이 틀리면 앱이 뜨지 않습니다(조용히 운영자가 없어지는 것을 막으려고). 값이 없으면 운영자가 없습니다.

공개 서버에 운영자를 넣는 순서:

1. 공개 서버에서 운영자로 쓸 계정을 가입합니다.
2. 회원 번호는 화면에 나오지 않으므로 VM에서 DB를 한 번 조회합니다. **운영 DB의 행을 직접 다루는 것은 이 경우와 아래의 정지 해제만 허용한 예외**입니다(스펙 Boundaries). 행을 읽지 않는 [스키마 확인](#운영-db-스키마-확인)은 따로 허용합니다.
   ```bash
   # VM 에서. <내 아이디> 는 방금 가입한 로그인 아이디
   kubectl -n tadak exec deploy/postgres -- psql -U chzzk -d chzzk -c "select id, login_id from member where login_id = '<내 아이디>'"
   ```
3. GitHub Secret `CHZZK_ADMINS` 에 `번호:아이디` 를 넣습니다(`gh secret set CHZZK_ADMINS`). 저장소·이슈·PR에는 적지 않습니다.
4. `gh workflow run deploy.yml` 로 다시 배포합니다. 그 계정으로 로그인하면 머리글에 "신고 N"이 보입니다.

> **배포가 실패했다면 값을 고치고 다시 배포하세요. 자동으로 되돌려지지 않습니다.** 형식이 틀린 값은 배포 워크플로가 VM에 보내기 전에 걸러 냅니다(아무것도 바뀌지 않음). 그 검사를 통과했는데도 앱이 거절하는 값(번호 0, 같은 번호 두 번)은 K3s Secret에 이미 들어간 뒤라 `rollout undo` 로 돌아오지 않습니다. 기존 파드는 계속 떠 있어 서비스는 멀쩡해 보이지만, 새로 뜨는 파드는 전부 실패하므로 그대로 두면 안 됩니다.

> **DB를 새로 만들거나 초기화했다면** 회원 번호가 1부터 다시 매겨집니다. `CHZZK_ADMINS` 가 여전히 내 계정을 가리키는지 2번부터 다시 확인하세요. 번호와 아이디를 함께 보므로 낯선 사람이 운영자가 되지는 않지만, 내 계정이 운영자가 아니게 됩니다.

**신고 처리.** 신고는 24시간 안에 확인하기로 약관에 적었습니다. 알림 메일이 없으므로 하루에 한 번 로그인해 머리글의 신고 수를 봅니다.

| 처리 | 대상 | 결과 |
| --- | --- | --- |
| 콘텐츠 삭제 | 댓글·녹화방송·라이브 신고 | 콘텐츠를 지웁니다(녹화방송은 영상 파일도, 라이브는 끝낸 뒤). 같은 대상의 신고가 함께 닫힙니다 |
| 이용 정지 | 회원 신고 | 그 회원은 로그인할 수 없고, 남은 세션과 로그인 유지가 끊기고, 방송 중이던 라이브가 끝납니다. 콘텐츠는 남습니다. 운영자는 정지할 수 없습니다 |
| 문제 없음 | 모두 | 아무것도 바꾸지 않고 같은 대상의 신고를 닫습니다 |
| 이미 삭제된 신고 모두 닫기 | 대상이 사라진 신고 | 방송을 지우면 그 방송의 댓글 신고가 "이미 삭제됨"으로 남습니다. 한 번에 닫습니다 |

**정지된 회원의 탈퇴 요청(대리 탈퇴).** 정지된 회원은 로그인할 수 없어 `support@zoek.im` 으로 탈퇴를 요청합니다. 회원 정보에 이메일이 없어 보낸 사람이 계정 주인인지 확실히 알 수 없으므로, **닉네임과 그 계정으로 올린 방송 제목이나 쓴 댓글 하나를 답장으로 묻고, 맞지 않거나 확신이 없으면 처리하지 않습니다.** 확인되면 `/admin/reports` 아래의 "회원 대리 탈퇴"에 로그인 아이디를 넣습니다. 정지된 회원만 처리되고, 탈퇴 스위치(`CHZZK_ACCOUNT_DELETION_ENABLED`)가 꺼져 있으면 거절됩니다.

**정지 해제.** 화면이 없습니다. 드문 일이라 DB에서 합니다(위와 같은 예외).

```bash
kubectl -n tadak exec deploy/postgres -- psql -U chzzk -d chzzk -c "update member set suspended_at = null where login_id = '<아이디>'"
```

**감사 기록.** 이용 정지와 대리 탈퇴는 실행 기록에 운영자·대상의 회원 번호를 남깁니다(`kubectl -n tadak logs -l app=chzzk --prefix --tail=-1 | grep -E '이용 정지:|대리 탈퇴:'`). 파드가 여러 개라 `deploy/chzzk` 로 보면 그중 하나만 보이므로 라벨로 전부 봅니다(`--tail=-1` 이 없으면 라벨로 볼 때 파드마다 마지막 10줄만 나옵니다). 파드 로그라 그 파드가 없어지면 함께 사라집니다: 재배포, HPA가 파드를 줄일 때, 파드 재시작. 오래 남겨야 하는 기록이 아니라 "방금 누가 처리했나"를 보는 용도입니다.

### TURN 중계 켜기

셀룰러처럼 기기끼리 직접 연결되지 않는 네트워크에서는 [Cloudflare Realtime TURN](https://developers.cloudflare.com/realtime/turn/)이 라이브 영상을 중계합니다. 직접 연결이 되면 쓰지 않습니다. 키가 없으면 STUN만 쓰고, 배포는 그대로 됩니다.

1. Cloudflare 대시보드 → **Realtime** → **TURN Server** 에서 TURN 키를 만들고 키 ID와 비밀 토큰을 적어 둡니다. 토큰은 만들 때 한 번만 보입니다.
2. GitHub 저장소 → Settings → Secrets and variables → Actions 에 `CHZZK_TURN_KEY_ID`(키 ID), `CHZZK_TURN_KEY_API_TOKEN`(토큰)을 넣습니다.
3. `gh workflow run deploy.yml` 로 다시 배포합니다. 끄려면 두 Secret을 지우고 다시 배포합니다.

확인: 방송 중인 라이브 번호로 `curl -s https://<주소>/live/<번호>/ice-servers` 를 부르면 `turn:turn.cloudflare.com` 주소가 나옵니다. 안 나오면 파드 로그에서 `TURN` 을 찾습니다.

요금은 Cloudflare가 시청자·방송자에게 내보낸 중계 트래픽에 붙습니다(무료 구간 1,000GB를 넘으면 1GB에 0.05달러, [공식 FAQ](https://developers.cloudflare.com/realtime/turn/faq/) 2026-12-31 확인). 자격 증명은 방송마다 하나씩 발급하고 방송이 끝나면 무효로 만들지만, 방송 중에는 시청자가 꺼내 다른 데 쓸 수 있습니다. 남는 위험은 [ADR 0007](docs/adr/0007-cloudflare-turn-with-per-live-credentials.md)에 있습니다.

### 비밀 값과 결제 정보

저장소에는 실제 비밀 값과 결제 정보가 없습니다. 이름만 적어 두고 값은 아래 위치에만 있습니다.

| 무엇 | 어디에 |
| --- | --- |
| CI 배포용 SSH 비밀 키 | GitHub Secret `VM_SSH_KEY`(만든 사람 컴퓨터의 `~/.ssh/tadak_deploy` 에서 사용자가 직접 입력) |
| 토스 테스트 키 | GitHub Secret `TOSS_CLIENT_KEY`, `TOSS_SECRET_KEY`(사용자가 직접 입력) |
| Cloudflare TURN 키(선택) | GitHub Secret `CHZZK_TURN_KEY_ID`, `CHZZK_TURN_KEY_API_TOKEN`(사용자가 직접 입력, [TURN 중계 켜기](#turn-중계-켜기)) |
| 운영자(회원 번호:아이디) | GitHub Secret `CHZZK_ADMINS`(사용자가 직접 입력, [운영자 설정](#운영자-설정과-신고-처리)) |
| VM 주소·호스트 키(공개 정보) | GitHub 변수 `TADAK_HOST`, `VM_SSH_KNOWN_HOSTS` |
| VM의 실행 설정 | VM `/opt/tadak/.env`(권한 600, Caddy 주소) |
| 앱 비밀 값·DB 비밀번호 | K3s Secret `tadak/chzzk-secrets`. 토스·TURN 키와 운영자 설정은 배포할 때마다 GitHub Secrets 기준으로 다시 쓰고, DB 비밀번호는 첫 배포 때 VM에서 무작위로 한 번 만듦 |
| OCI 자원 ID·공인 IP 기록 | 로컬 `deploy/oci/.state.env`(gitignore) |
| OCI 로그인 | 로컬 `~/.oci/`(1시간짜리 세션 토큰) |
| 과금 알림 메일 주소 | OCI 예산 알림 설정에만(실행할 때 `TADAK_BUDGET_EMAIL` 로 넘김) |
| 클라우드 결제 수단 | OCI 콘솔 계정에만. 저장소·문서·이슈에 없음 |

비밀 값은 워크플로에서 `env:` 와 표준 입력으로만 넘겨 명령 줄과 로그에 나오지 않습니다. 배포 로그·이슈·저장소에서 키 형태 문자열이 없는 것을 확인했습니다(이슈 #16·#37).

## K3s 오토스케일

공개 서버(OCI VM 한 대)에 단일 노드 K3s를 올리고, 백엔드를 Deployment로 돌리며 HPA가 CPU 사용률에 따라 파드 수를 2~4개로 늘리고 줄입니다. 공개 주소 `https://tadak.zoek.im` 과 데스크톱 앱이 쓰는 백엔드 주소는 그대로입니다(기존 Caddy가 HTTPS를 받아 K3s Service로 넘김).

```text
 인터넷 ─443─▶ Caddy(Docker, 호스트 네트워크, Let's Encrypt)
                └─▶ 127.0.0.1:30080 ─▶ Service chzzk(NodePort) ─▶ 준비(readiness)된 파드만
                                                               ├─ chzzk-… ─┐
                                                               ├─ chzzk-… ─┼─▶ Postgres(회원·방송·댓글·후원)
                                                               └─ (HPA 2~4) ┼─▶ Redis(세션·라이브 상태·시그널링 중계)
                                                                            └─▶ 영상 볼륨 /data(local-path)
 Metrics Server(K3s 내장) ─ 파드 CPU ─▶ HPA chzzk(autoscaling/v2, 목표 50%) ─▶ Deployment chzzk replicas
```

### K3s 설치와 이미지

| 순서 | 명령 | 하는 일 |
| --- | --- | --- |
| 1 | `ssh -i ~/.ssh/tadak_oci ubuntu@<공인 IP> 'sudo bash -s' < deploy/k3s/install.sh` | [install.sh](deploy/k3s/install.sh): OCI Ubuntu 기본 REJECT 규칙 앞에 파드·서비스 대역(10.42/16, 10.43/16) 허용(부팅 때마다 K3s보다 먼저 넣는 systemd 서비스), `/etc/rancher/k3s/config.yaml` 작성, K3s stable 설치, `deploy` 사용자 kubeconfig |
| 2 | `gh workflow run deploy.yml`(또는 `main` 에 병합) | [deploy.yml](.github/workflows/deploy.yml) → VM의 [deploy.sh](deploy/vm/deploy.sh): 네임스페이스 → Secret → Postgres·Redis → 백엔드·Service·HPA → Caddy → 롤아웃·헬스 확인 |
| 3 | `kubectl get nodes` | 노드 1대(`tadak`, Ready) 확인 |

- **K3s 설정:** Traefik·ServiceLB는 끕니다(`disable`). 80/443은 이미 인증서를 가진 Caddy가 쓰고, 백엔드는 NodePort로 받기 때문입니다. kubelet에 `kube-reserved=cpu=250m,memory=1Gi`, `system-reserved=cpu=250m,memory=1Gi` 를 줘서 K3s 자체와 OS·Docker(Caddy) 몫을 파드 할당 가능 자원에서 뺍니다.
- **설치한 버전:** K3s `v1.37.3+k3s1`(stable 채널, 2026-12-08), 노드 OS Ubuntu 24.04.5, arm64.
- **이미지(arm64):** VM은 A1(arm64)입니다. 백엔드 이미지는 [deploy.yml](.github/workflows/deploy.yml)이 GitHub의 arm64 러너(`ubuntu-24.04-arm`)에서 기존 [Dockerfile](Dockerfile)로 `platforms: linux/arm64` 빌드해 `ghcr.io/zoek1211/tadak-live:<커밋 SHA>` 로 올립니다(에뮬레이션 없음). 패키지는 공개라 K3s(containerd)가 로그인 없이 받습니다. Postgres(`postgres:17.6-alpine`)와 Redis(`redis:7.4.5-alpine`)는 공식 다중 아키텍처 이미지라 linux/arm64 를 그대로 씁니다.

### Deployment·Service·HPA와 공개 도메인 연결

모두 [deploy/k3s/app.yaml](deploy/k3s/app.yaml)에 있고 네임스페이스는 `tadak` 입니다.

| 자원 | 설정 |
| --- | --- |
| Deployment `chzzk` | 이미지 `ghcr.io/zoek1211/tadak-live:<SHA>`, `SPRING_PROFILES_ACTIVE=cluster`. 컨테이너 **CPU 요청량 200m**·메모리 512Mi(상한 CPU 1·메모리 1Gi). **readinessProbe** `GET /actuator/health/readiness`(5초 간격, 3번 실패 시 제외), livenessProbe `/actuator/health/liveness`, startupProbe(최대 6분, A1에서 JVM 첫 시작이 느림). 롤링 업데이트 `maxSurge 1`·`maxUnavailable 0`, preStop 5초 |
| Service `chzzk` | `selector: app=chzzk`, 포트 8080, `type: NodePort`·`nodePort: 30080`. 준비된 파드만 엔드포인트에 들어가 요청을 받음 |
| HPA `chzzk` | `autoscaling/v2`, `scaleTargetRef: apps/v1 Deployment chzzk`, **minReplicas 2·maxReplicas 4**, **CPU 평균 사용률 목표 50%**(요청량 200m 대비). `behavior` 를 비워 기본값 사용: 확장은 바로, 축소는 안정화 5분 |
| 공개 HTTPS 경로 | 기존 HTTPS 프록시 [Caddy](deploy/vm/Caddyfile) `tadak.zoek.im { reverse_proxy 127.0.0.1:30080 }`. Caddy는 [compose.yaml](deploy/vm/compose.yaml)에서 `network_mode: host` 로 돌아 VM의 80/443을 받고 NodePort에 닿습니다. NodePort 30080은 OCI 보안 목록·OS 방화벽에서 열지 않아 인터넷에서 닿지 않습니다(밖에서 `http://<공인 IP>:30080` 접속 시 연결 안 됨 확인) |

### 최대 파드 수 산정

VM은 2 OCPU·12GB입니다. 노드가 파드에 내줄 수 있는 자원(`kubectl get node tadak -o jsonpath='{.status.allocatable}'`)은 kubelet 예약 뒤 **CPU 1500m, 메모리 약 9.6Gi** 입니다. 파드 배치는 요청량(requests) 합으로 정해지므로 CPU 요청량으로 셉니다(메모리는 여유가 커서 먼저 차지 않음).

| 항목 | CPU 요청량 | 메모리 요청량 |
| --- | --- | --- |
| 노드 할당 가능(allocatable) | 1500m | 약 9.6Gi |
| K3s 시스템 파드(CoreDNS 100m, Metrics Server 100m) | −200m | −140Mi |
| Postgres | −100m | −256Mi |
| Redis | −50m | −64Mi |
| **백엔드에 쓸 수 있는 양** | **1150m** | 약 9.1Gi |
| 백엔드 파드 1개 | 200m | 512Mi |
| 들어가는 백엔드 파드 수 | ⌊1150 ÷ 200⌋ = **5개** | 18개 |

5개 중 1개는 롤링 업데이트 여유(`maxSurge: 1`, 최대 파드 수일 때도 새 버전 파드 1개가 더 떠야 함)로 남겨 **maxReplicas = 4** 로 정했습니다. 최소 2개는 파드 하나가 교체·장애 중이어도 다른 하나가 요청을 받게 하려는 값입니다.

한계: 물리 CPU는 2코어뿐이라 파드 4개가 동시에 상한(1코어)까지 쓰면 서로 CPU를 나눠 씁니다. 그래서 파드를 늘려도 처리량이 2코어 이상으로 늘지는 않습니다. 이 구성에서 HPA가 주는 것은 부하에 맞춘 파드 수 조절과, 파드 하나의 JVM 스레드·GC가 병목일 때 요청을 나누는 효과입니다. 더 큰 부하는 노드를 늘려야 합니다(무료 한도 A1 합계 4 OCPU).

### 파드가 바뀌어도 남는 데이터

백엔드 파드에는 상태를 두지 않습니다(클러스터 모드, [ADR 0004](docs/adr/0004-cluster-mode-with-shared-stores-and-redis-relay.md)).

| 데이터 | 어디에 | 설정 |
| --- | --- | --- |
| 로그인 세션 | Redis(Spring Session, `chzzk:session`) | [application-cluster.properties](src/main/resources/application-cluster.properties). Redis는 AOF(`--appendonly yes`)로 PVC `redis-data` 에 기록 |
| 방송 상태(라이브 방·방송자 접속 기록·시그널링 중계) | Redis | 같은 파일, 파드 이름이 `CHZZK_INSTANCE_ID` |
| 회원·녹화방송·라이브 방송·댓글·후원 | Postgres | [data.yaml](deploy/k3s/data.yaml), PVC `postgres-data`(5Gi, local-path), 비밀번호는 Secret `chzzk-secrets` |
| 올린 영상 | 영상 볼륨 `/data/videos` | [app.yaml](deploy/k3s/app.yaml) PVC `chzzk-data`(10Gi). 단일 노드라 모든 백엔드 파드가 같은 RWO 볼륨을 마운트 |

확인(아래 [검증 기록](#검증-기록)): 로그인한 상태에서 `kubectl -n tadak rollout restart deploy/chzzk` 로 백엔드 파드 2개를 모두 새 파드로 바꾼 뒤에도 같은 쿠키로 로그인이 유지되고, 올린 영상과 댓글·방송 목록이 그대로였습니다.

### 단일 VM 장애의 영향

노드가 한 대뿐이라 HPA와 여러 파드는 **파드 장애**만 막습니다. VM 자체가 멈추면 모두 멈춥니다.

| 장애 | 영향 | 복구 |
| --- | --- | --- |
| 백엔드 파드 하나가 죽음 | readiness 실패로 Service에서 빠지고 나머지 파드가 받음. Deployment가 새 파드를 만듦 | 자동 |
| Postgres·Redis 파드가 죽음 | 다시 뜰 때까지 DB·세션이 필요한 요청(로그인·목록·쓰기·라이브)이 실패. 백엔드 readiness는 앱 상태만 봐서 파드는 Service에 남음. 데이터는 볼륨에 남음 | 자동(파드 재시작) |
| K3s·Caddy 프로세스 중단 | 사이트 전체 중단 | systemd·Docker `restart: unless-stopped` 가 다시 띄움 |
| VM 재부팅·정지·OCI 장애 | 사이트·API·데스크톱 앱 목록 전체 중단. 진행 중인 라이브와 접속이 끊김 | VM이 다시 뜨면 방화벽 서비스 → K3s → 파드 순으로 자동 복구 |
| VM 디스크 손실 | Postgres·Redis·영상 볼륨이 모두 같은 디스크라 **데이터 전부 손실**(백업 없음) | 재현 절차로 다시 만들고 데이터는 잃음 |

### 부하 도구와 확인 절차

부하 도구는 k6이고 스크립트는 [load/k6-load.js](load/k6-load.js)입니다(5단계 로컬 시험과 같은 파일). 공개 GET 경로(`/`, `/broadcasts`, 녹화방송 상세, 댓글)를 돌며 백엔드 CPU를 씁니다. 같은 VM의 CPU를 나눠 쓰지 않도록 부하는 VM 밖에서 보냅니다.

```bash
# GitHub 러너에서(재현용 워크플로)
gh workflow run load.yml -f target=https://tadak.zoek.im -f vus=150 -f hold=5m
# 또는 로컬에서(아래 기록은 이 방법)
TARGET=https://tadak.zoek.im VUS=150 HOLD=5m RAMP_UP=1m RAMP_DOWN=30s k6 run load/k6-load.js
```

VM에서(`deploy` 사용자) 부하 전·중·후를 봅니다.

```bash
kubectl get nodes                         # 작업 전후 노드 1대
kubectl -n tadak top pods                 # Metrics Server 지표
kubectl -n tadak get hpa -w               # TARGETS(CPU %)와 REPLICAS 변화
kubectl -n tadak get pods -l app=chzzk -w # 파드 생성·준비·종료
curl -s https://tadak.zoek.im/api/broadcasts   # 같은 HTTPS 주소에서 목록·저장 데이터
```

### 검증 기록

2026-12-08 UTC(한국 시간 12-09 새벽)에 공개 서버에서 실행한 기록입니다. 원본 로그는 [docs/k3s/load-2026-12-08/](docs/k3s/load-2026-12-08/)에 있습니다.

**부하 조건:** k6 v2.4.0, 로컬(Mac, 가정 인터넷)에서 `https://tadak.zoek.im` 으로. 가상 사용자 0→150(1분) → 150 유지(5분) → 0(30초). 시험 데이터는 녹화방송 3개(올린 영상)와 댓글. 15:49:30 시작, 15:56:01 종료.

| 시점 | 노드 | HPA `TARGETS` / `REPLICAS` | 파드 |
| --- | --- | --- | --- |
| 전(15:49:22) | `tadak` 1대 Ready | `cpu: 5%/50%` / 2 | `chzzk` 2개 Running, 각 14~16m CPU·약 350Mi |
| 중(15:49:54) | 1대 | `cpu: 199%/50%` → HPA가 4개로 확장 | 새 파드 2개 Pending → ContainerCreating → Running |
| 중(15:50:09) | 1대 | `cpu: 397%/50%` / 4 (최댓값) | 새 파드가 아직 준비 전(JVM 시작) |
| 중(15:51:26) | 1대 | `cpu: 219%/50%` / 4 | 새 파드 2개 준비 완료(15:51:21, 15:51:26), 4개 모두 요청 받음 |
| 중(15:52~15:56) | 1대 | `cpu: 178~208%/50%` / 4 | 4개 유지(최대 파드 수에 닿아 더 늘지 않음) |
| 끝(15:56:01) | 1대 | `cpu: 187%/50%` → 15:56:55 `6%/50%` / 4 | 부하가 끝나 CPU가 떨어져도 안정화 시간(5분) 동안 4개 유지 |
| 후(16:01:25) | 1대 | `cpu: 5%/50%` → **2개로 축소** | 파드 2개 Terminating, 2개 남음(각 7~10m CPU) |
| 후(16:01:40) | `tadak` 1대 Ready | `cpu: 5%/50%` | `chzzk` 2개, Postgres·Redis 각 1개 Running |

**k6 결과:** 요청 82,915건(초당 212.5건), 실패 0%, 응답 시간 중앙값 370ms·p95 1.85s·최대 8.5s. 체크 66,332건 모두 통과(임계값 `p(95)<3000ms`, 실패율 5% 미만 통과).

**해석:** 부하 시작 30초 안에 CPU가 목표(50%)를 넘어 HPA가 최대 4개까지 늘렸고, 새 파드는 준비되기까지 약 90초 걸렸습니다(A1에서 JVM 시작). 4개가 된 뒤에도 평균 사용률이 목표의 약 4배였는데, 물리 CPU 2코어를 다 써서 처리량이 더 늘지 않는 상태입니다([최대 파드 수 산정](#최대-파드-수-산정)의 한계). 부하가 끝난 뒤 기본 안정화 시간(5분)이 지나 최소 2개로 줄었습니다.

**같은 HTTPS 주소의 데이터:** 부하 전·후와 백엔드 파드 교체 뒤에 `https://tadak.zoek.im/api/broadcasts` 가 녹화방송 3개를 돌려주고, 올린 영상(`/videos/….mp4`, 200)과 댓글이 그대로 보였습니다.

## 재현 절차

처음부터 같은 구성을 만드는 순서입니다(지금 공개 서버는 이 순서로 만들어져 있습니다). 계정 로그인·약관 동의·결제 수단 등록·비밀 값 입력은 사람이 직접 합니다.

**1. 준비**

- OCI 계정(Always Free, 무료 인스턴스 회수를 피하려면 종량제로 전환하되 무료 한도 안 자원만 사용), 이 저장소를 가진 GitHub 계정
- 로컬 도구: `brew install oci-cli jq shellcheck` (데스크톱 앱까지 빌드하려면 Rust, Node.js, pnpm)

**2. OCI 자원 만들기**

```bash
oci session authenticate --profile-name tadak --region <홈 리전>   # 브라우저 로그인(세션 1시간)
deploy/oci/preflight.sh                              # 무료 한도 점검(아무것도 만들지 않음)
TADAK_BUDGET_EMAIL=<알림 받을 주소> deploy/oci/budget.sh   # 과금 알림
TADAK_HOST=<도메인> deploy/oci/provision.sh          # 네트워크·VM·예약 IP·Caddy·deploy 사용자(재실행 안전)
deploy/oci/verify.sh                                 # HTTPS·인증서·포트 확인
```

`TADAK_HOST` 를 빼면 임시 주소 `<IP를 대시로>.sslip.io` 를 씁니다. 도메인을 쓸 때는 DNS A 레코드가 먼저 그 공인 IP를 가리켜야 인증서가 나옵니다(처음이면 sslip.io로 만든 뒤 레코드를 걸고 `TADAK_HOST` 를 넣어 다시 실행). `provision.sh` 가 끝나면 공인 IP와 주소를 출력하고, CI 배포 키 `~/.ssh/tadak_deploy` 를 만들어 둡니다.

**3. GitHub 설정**(값은 터미널에 직접 입력, 채팅·이슈에 붙이지 않음)

```bash
gh secret set VM_SSH_KEY < ~/.ssh/tadak_deploy
gh secret set TOSS_CLIENT_KEY
gh secret set TOSS_SECRET_KEY
gh variable set TADAK_HOST --body "<도메인>"   # 도메인이 없으면 <IP를 대시로>.sslip.io
gh variable set VM_SSH_KNOWN_HOSTS --body "$(ssh-keyscan -t ed25519 <공인 IP> 2>/dev/null)"
```

저장소 설정에서 자동 병합을 켜고 `main` 에 필수 검사 `test` 를 걸면, PR이 테스트를 통과한 뒤에만 배포됩니다.

**4. K3s 설치**(VM에 한 번, 관리 계정으로)

```bash
ssh -i ~/.ssh/tadak_oci ubuntu@<공인 IP> 'sudo bash -s' < deploy/k3s/install.sh
```

**5. 배포와 확인**

```bash
gh workflow run deploy.yml                           # 또는 main 에 PR 병합
deploy/oci/verify.sh --app                           # 앱·헬스·쿠키·목록 API·다운로드 링크까지 확인
```

`desktop/` 을 바꾼 커밋이 `main` 에 들어가면 `desktop.yml` 이 설치 파일을 Release에 올립니다(iOS·Android 전용 파일이나 테스트만 바뀌면 올리지 않음, 처음 한 번은 `gh workflow run desktop.yml`). 그 뒤 `/download` 의 받기 버튼이 그 파일을 내려줍니다.

**6. 손으로 확인**: 공개 주소에서 회원가입·로그인, 녹화방송 업로드·재생, 댓글, 다른 계정으로 장작 넣기(토스 테스트 결제), 휴대폰으로 불 피우기. 데스크톱 앱을 받아 목록·재생·웹 화면이 되는지.

## 방송 목록 API

데스크톱 앱 같은 클라이언트가 방송 목록을 받아 자기 화면에 그리고, 녹화방송은 직접 재생하도록 공개 API를 둡니다. 로그인이 필요 없고 읽기만 합니다. 계약 전체는 [SPEC-broadcast-api.md](SPEC-broadcast-api.md)에 있습니다.

```bash
curl -s https://tadak.zoek.im/api/broadcasts | jq
```

```json
{
  "live": [
    { "id": 3, "title": "저녁 산책 라이브", "ownerNickname": "타닥이", "status": "ON_AIR",
      "startedAt": "2026-11-22T10:20:00Z", "endedAt": null, "viewerCount": 2, "viewerCapacity": 5,
      "watchUrl": "https://tadak.zoek.im/live/3" }
  ],
  "recorded": [
    { "id": 2, "title": "첫 녹화", "ownerNickname": "타닥이", "registeredAt": "2026-11-22T10:03:00Z",
      "videoSource": "UPLOADED", "playbackUrl": "https://tadak.zoek.im/videos/….mp4",
      "watchUrl": "https://tadak.zoek.im/broadcasts/2" }
  ]
}
```

| 필드 | 설명 |
| --- | --- |
| `live[]` | 라이브 방송. 방송 중(`status: ON_AIR`)이 먼저, 그다음 종료(`ENDED`), 각각 최신순. 웹 목록(`/broadcasts`)은 종료된 라이브를 보여 주지 않습니다 |
| `recorded[]` | 녹화방송, 최신순 |
| `id`, `title` | 방송 번호와 제목 |
| `ownerNickname` | 방송한 회원의 닉네임. 소유자 없는 옛 방송은 `null` |
| `startedAt` / `endedAt` / `registeredAt` | ISO-8601 UTC 시각(`…Z`). 방송 중이면 `endedAt` 은 `null` |
| `viewerCount` / `viewerCapacity` | 지금 보고 있는 시청자 수와 정원. 종료된 라이브는 `viewerCount: 0` |
| `videoSource` | `UPLOADED`(이 서버에 올린 영상) 또는 `EXTERNAL`(다른 곳의 영상 주소) |
| `playbackUrl` | 녹화 영상 주소. 올린 영상은 이 서버의 절대 주소이고 `Range` 요청(`206`)으로 탐색할 수 있습니다. 외부 영상은 등록한 주소 그대로 |
| `watchUrl` | 웹 시청 화면의 절대 주소. 라이브 시청·로그인·댓글·후원은 이 화면에서 합니다 |

- 주소는 요청을 받은 주소 기준으로 만듭니다. 공개 서버에서는 `https://` 공개 주소가 됩니다.
- 회원 번호와 로그인 아이디는 넣지 않습니다.
- 다른 출처(예: 데스크톱 앱 웹뷰 `tauri://localhost`)에서 `fetch` 할 수 있도록 `/api/**` 의 `GET` 은 모든 출처를 허용합니다(CORS). 쿠키는 실리지 않습니다. 화면 경로는 CORS를 열지 않습니다.
- 필드는 추가만 하고 이름이나 뜻을 바꾸지 않습니다. 클라이언트는 모르는 필드를 무시하면 됩니다.

## 데스크톱 앱

Windows·macOS용 앱입니다. 공개 서버의 [방송 목록 API](#방송-목록-api)로 "지금 타는 중"·"다시 보기"를 보여 주고, 녹화방송은 앱 안에서 바로 재생하고 댓글도 그 자리에서 씁니다(앞뒤로 넘기기 가능). 라이브 시청·로그인·회원가입은 웹 화면을 **같은 창에서** 엽니다. 창은 늘 하나이고, 한 번 로그인하면 화면을 오가거나 앱을 껐다 켜도 로그인이 유지됩니다(30일). 로그인하면 상단의 **로그인**·**회원가입** 대신 **내 계정**이 보이고, 눌러서 연 내 정보 화면에서 로그아웃합니다.

- **목록으로 돌아가기:** 웹 화면 맨 위의 **"앱 목록으로"** 막대나 로고를 누릅니다. 뒤로 가기는 macOS `⌘[`·트랙패드 스와이프, Windows `Alt+←`, 마우스 뒤로 버튼입니다.
- **브라우저로 열기:** 막대 오른쪽에 있습니다. 앱 창에서 막히는 일이 있으면 지금 화면을 기본 브라우저로 엽니다. 라이브 카드와 플레이어에도 같은 버튼이 있습니다.
- **장작 넣기:** 결제는 앱 안에서 하지 않습니다. **브라우저에서 장작 넣기**를 누르면 그 방송이 기본 브라우저에서 열립니다(브라우저에서 로그인이 필요할 수 있습니다).
- **불 피우기(macOS):** 처음 열면 macOS가 카메라와 마이크를 쓸지 묻습니다. 거절했다면 **시스템 설정 → 개인정보 보호 및 보안 → 카메라, 마이크**(macOS 12 이하는 **시스템 환경설정 → 보안 및 개인 정보 보호**)에서 각각 Tadak Live를 켠 뒤 앱을 완전히 끄고 다시 여세요. 카메라를 쓸 수 없다고 나오는 예전 앱은 새 설치 파일로 다시 설치하거나 **브라우저로 열기**를 쓰면 됩니다.
- 예전에 설치한 앱은 웹 화면을 새 창으로 엽니다. 새 설치 파일을 받아 다시 설치하면 위 방식으로 바뀝니다.

| 운영체제 | 파일 |
| --- | --- |
| Windows 10·11 (x64) | [Tadak-Live-windows-x64-setup.exe](https://github.com/zoek1211/tadak-live/releases/latest/download/Tadak-Live-windows-x64-setup.exe) |
| macOS 11 이상 (Apple Silicon·Intel 겸용) | [Tadak-Live-macos-universal.dmg](https://github.com/zoek1211/tadak-live/releases/latest/download/Tadak-Live-macos-universal.dmg) |

코드 서명을 하지 않은 앱이라 처음 열 때 macOS·Windows가 경고를 띄웁니다. 경고를 넘기고 처음 실행하는 순서는 **[앱 받기 페이지(/download)](https://tadak.zoek.im/download)** 에 있습니다. 사이트 머리글의 **앱 받기**로도 들어갈 수 있습니다. macOS 설치본은 실제로 설치해 확인했고, Windows 설치본은 CI 빌드까지 확인했습니다(실기기 확인 대기).

**로컬에서 실행·빌드**(필요한 것: Rust, Node.js, pnpm):

```bash
cd desktop
pnpm install
pnpm test && pnpm typecheck
pnpm tauri dev                                                  # 공개 서버에 붙는 개발 모드 앱
VITE_TADAK_API_BASE=http://localhost:8080 pnpm tauri dev         # 로컬 서버(./gradlew bootRun)에 붙이기
pnpm tauri build --target universal-apple-darwin --bundles dmg   # macOS 설치 파일
```

개발 모드(`pnpm tauri dev`)의 앱 화면은 `http://localhost:1420` 이라 서버가 그리는 "앱 목록으로" 막대의 주소(`tauri://localhost/`)와 다릅니다. 막대는 빌드한 앱에서 확인하고, 개발 모드에서는 뒤로 가기로 돌아오세요. macOS의 불 피우기도 빌드한 앱에서 확인합니다(카메라·마이크 선언은 `tauri build` 가 앱을 만들 때 들어갑니다).

## 모바일 앱(개발 중)

데스크톱 앱과 같은 코드(`desktop/`)로 만드는 iOS·Android 앱입니다. 아직 스토어에 올리지 않았고, iOS는 개발 빌드로 iPhone에서 확인하고 있습니다. Android는 대상 생성부터 남아 있습니다([#99](https://github.com/zoek1211/tadak-live/issues/99)). 계약: [SPEC-mobile-app.md](SPEC-mobile-app.md) · 출시 기록: [docs/release/ios.md](docs/release/ios.md)

데스크톱 앱과 다른 점:

- 목록으로 돌아가는 길: iOS는 웹 화면 맨 위의 **"앱 목록으로"** 막대와 왼쪽 가장자리 스와이프입니다. Android는 시스템 뒤로 가기 버튼으로 돌아가도록 설계했고, Android 대상을 만든 뒤 확인합니다([#99](https://github.com/zoek1211/tadak-live/issues/99)).
- iOS 앱은 User-Agent 끝에 앱 표시(`TadakLiveApp (ios)`, 데스크톱은 `(macos)`·`(windows)`)를 붙이고, 서버는 이것을 보고 휴대폰 앱 안에서는 **장작 넣기(후원)와 머리글의 "앱 받기"를 숨깁니다.** Android 앱은 아직 표시를 붙이지 않아 후원이 보입니다([#99](https://github.com/zoek1211/tadak-live/issues/99)에서 붙일 예정). 후원은 웹 브라우저에서 그대로 쓸 수 있습니다. 앱 표시는 화면 표시에만 쓰고 권한 판단에는 쓰지 않습니다.

**iOS 개발 실행**(필요한 것: macOS, Xcode와 iOS 플랫폼, CocoaPods, 위 데스크톱 준비물):

```bash
rustup target add aarch64-apple-ios aarch64-apple-ios-sim
cd desktop
pnpm install
pnpm tauri ios dev "<시뮬레이터 이름>"        # 시뮬레이터: 먼저 시뮬레이터를 켜 두고 기기 이름을 지정해야 기기 선택에서 멈추지 않습니다
APPLE_DEVELOPMENT_TEAM=<팀 ID> pnpm tauri ios run "<iPhone 이름>"   # USB로 연결한 iPhone에 설치
```

- **이 저장소의 번들 ID(`im.zoek.tadaklive`)는 유료 팀에 등록돼 있어, 서명은 유료 팀 ID로만 됩니다.** 무료 개인 팀으로 서명하면 Xcode가 번들 ID를 그 팀에 등록하려다 실패합니다. 다른 번들 ID로 시험하다가 개인 팀에 잡히면 유료 팀에서 그 ID를 다시 쓸 수 없으니 주의하세요(처음 정한 `im.zoek.tadak`이 그렇게 됐습니다).
- 빌드하면 Tauri가 팀 ID를 `gen/apple/…/project.pbxproj`의 `DEVELOPMENT_TEAM`에 적을 수 있습니다. 팀 ID는 환경변수로만 넣기로 했으니 그 줄은 커밋하지 마세요. 실수로 커밋하면 `pnpm test`(`test/mobile-identifier.test.ts`)가 실패합니다.
- `gen/apple` 안의 스킴·빌드 설정은 `gen/apple/project.yml`에서 바꾸고, Xcode의 Edit Scheme이나 빌드 설정 화면에서 저장하지 마세요. 빌드할 때 `project.yml`로 Xcode 프로젝트를 다시 만들기 때문에 Xcode에서 저장한 형식(스킴 `version` 1.7 등)과 매번 diff가 납니다. 빌드 뒤 `git status`에 `DEVELOPMENT_TEAM` 두 줄 말고 다른 차이가 보이면 이 규칙이 깨진 것입니다.
- 유료 팀으로 서명한 개발 빌드는 무료 개인 팀(7일)과 달리 프로비저닝 프로파일이 1년 동안 유효합니다. 만료되면 같은 `ios run`으로 다시 설치하세요.
- iPhone 설치는 **터미널에서** 하세요. Xcode의 ▶︎(Run)는 빌드 스크립트에 쓰는 PATH에 Homebrew·`~/.cargo/bin`이 빠져 `pnpm: command not found`로 실패합니다.
- 앱 화면은 지금 체크아웃한 `desktop/src`를 빌드해 넣습니다. 최신 화면을 보려면 최신 `main`에서 빌드하세요.
- 앱 안 웹 화면을 살펴보려면 iPhone 설정 → 앱 → Safari → 고급 → **웹 속성**을 켜고, Mac Safari의 개발자용 메뉴에서 기기와 페이지를 고릅니다(디버그 빌드만 보입니다).

**Android 개발 실행**: [#99](https://github.com/zoek1211/tadak-live/issues/99)에서 Android 대상을 만든 뒤 `pnpm tauri android dev`로 실행합니다. 준비물(Android Studio, SDK·NDK, `ANDROID_HOME`·`NDK_HOME`, Android Studio에 들어 있는 JDK를 가리키는 `JAVA_HOME`)은 그 이슈에 정리돼 있습니다.

## 환경변수

모두 선택 사항이고, 예시는 [.env.example](.env.example)에 있습니다. 비밀 값(TURN 키, 키스토어 비밀번호, 토스 시크릿 키)은 커밋하지 말고 실행 환경에서만 설정하세요. 변수 이름의 `CHZZK_` 접두어는 출발점이었던 과제 이름을 그대로 쓴 것입니다.

| 변수 | 기본값 | 설명 |
| --- | --- | --- |
| `PORT` | `8080` | 서버 포트 |
| `CHZZK_DATA_DIR` | `./data` | DB 파일과 올린 영상(`videos/`)이 저장되는 디렉터리 |
| `CHZZK_MAX_UPLOAD_SIZE` | `2GB` | 올릴 수 있는 영상 최대 크기 |
| `CHZZK_VIEWER_CAPACITY` | `5` | 라이브 하나를 동시에 볼 수 있는 시청자 수 |
| `CHZZK_BROADCASTER_JOIN_TIMEOUT` | `30s` | 라이브를 시작한 뒤 방송자가 접속해야 하는 제한 시간 |
| `CHZZK_STUN_URL` | `stun:stun.l.google.com:19302` | WebRTC STUN 서버 |
| `CHZZK_TURN_KEY_ID` / `CHZZK_TURN_KEY_API_TOKEN` | (없음) | Cloudflare Realtime TURN 키. 둘 다 있어야 중계가 켜지고, 없으면 STUN만 씀([TURN 중계 켜기](#turn-중계-켜기)) |
| `CHZZK_SSL_ENABLED` | `false` | `true` 면 앱이 직접 HTTPS로 서비스(공개 서버는 Caddy가 HTTPS를 맡아 끔) |
| `CHZZK_SSL_KEY_STORE` / `CHZZK_SSL_KEY_STORE_PASSWORD` / `CHZZK_SSL_KEY_STORE_TYPE` | (없음) / (없음) / `PKCS12` | HTTPS 키스토어 |
| `TOSS_CLIENT_KEY` / `TOSS_SECRET_KEY` | (없음) | 토스페이먼츠 테스트 키. 둘 다 있어야 후원이 켜짐 |
| `TOSS_CONNECT_TIMEOUT` / `TOSS_READ_TIMEOUT` | `5s` / `10s` | 토스 API 제한 시간 |
| `CHZZK_DESKTOP_DOWNLOAD_BASE` | `https://github.com/zoek1211/tadak-live/releases/latest/download` | 앱 받기 페이지(`/download`)의 설치 파일 주소 앞부분. 파일 이름(`Tadak-Live-windows-x64-setup.exe`, `Tadak-Live-macos-universal.dmg`)은 고정 |
| `CHZZK_MOBILE_IOS_URL` | (없음) | iPhone 앱의 App Store 주소. 있으면 `/download` 에 받기 링크가, 없으면 준비 중 안내가 보임. 공개 서버 값은 `deploy/k3s/app.yaml` |
| `CHZZK_COOKIE_SECURE` | `false` | `true` 면 로그인 세션 쿠키와 로그인 유지 쿠키에 Secure를 붙임. HTTPS 프록시 뒤 배포에서만 켬(공개 서버는 배포가 켬. 로컬 `http://localhost` 에서 켜면 로그인이 유지되지 않음) |
| `CHZZK_ACCOUNT_DELETION_ENABLED` | `false` | `true` 면 회원 탈퇴(내 정보 화면의 탈퇴, 운영자 대리 탈퇴)가 켜짐. 공개 서버는 배포가 켬 |
| `CHZZK_ADMINS` | (없음) | 운영자. `회원 번호:로그인 아이디` 쌍을 쉼표로. 둘 다 맞아야 운영자이고, 형식이 틀리면 앱이 뜨지 않음([운영자 설정](#운영자-설정과-신고-처리)) |
| `CHZZK_LEGAL_CONTACT_EMAIL` | `support@zoek.im` | 처리방침·지원 페이지에 공개되는 연락 이메일 |
| `SPRING_PROFILES_ACTIVE` | (없음) | `cluster` 면 클러스터 모드: 여러 인스턴스가 Postgres·Redis·영상 디렉터리를 함께 씀(공개 서버 K3s). 없으면 단독 모드(H2) |
| `CHZZK_DB_URL` / `CHZZK_DB_USERNAME` / `CHZZK_DB_PASSWORD` | `jdbc:postgresql://localhost:5432/chzzk` / `chzzk` / (없음) | 클러스터 모드 Postgres 접속. 공개 서버는 Service `postgres` 와 Secret `chzzk-secrets` |
| `CHZZK_REDIS_HOST` / `CHZZK_REDIS_PORT` | `redis` / `6379` | 클러스터 모드 Redis(세션·라이브 상태·시그널링 중계) |
| `CHZZK_INSTANCE_ID` | 호스트 이름 | 클러스터 모드 인스턴스 이름(K3s는 파드 이름) |

## 기술 구성

| 영역 | 사용 기술 |
| --- | --- |
| 백엔드 | Java 25, Spring Boot 4.1(Spring MVC, Security, Data JPA, WebSocket, Validation, Actuator) |
| 화면 | Thymeleaf 서버 렌더링, 순수 CSS·JavaScript(글꼴 Gowun Batang·Pretendard) |
| 실시간 방송 | WebRTC P2P 영상, WebSocket 시그널링, STUN·TURN |
| 결제 | 토스페이먼츠 테스트 결제(서버가 승인 다시 확인) |
| 데이터 | PostgreSQL 17·Redis 7·영상 볼륨(공개 서버 = 클러스터 모드), 파일 기반 H2 + 로컬 디스크(로컬 단독 모드) |
| 데스크톱 앱 | Tauri 2(Rust), TypeScript, Vite |
| 인프라 | OCI Always Free VM(arm64), K3s 단일 노드(Deployment·Service·HPA, Metrics Server), Caddy 2(Docker, Let's Encrypt HTTPS), Cloudflare DNS |
| CI/CD | GitHub Actions → GHCR(서버 이미지) · GitHub Releases(데스크톱 설치 파일) |
| 테스트 | JUnit 5, Spring Boot Test, Testcontainers, Vitest, k6(부하 시험: 공개 서버, 로컬 kind) |

- 설계 결정: [docs/adr/](docs/adr/)
  - [WebRTC P2P 라이브](docs/adr/0001-webrtc-p2p-live.md)
  - [송출 키 대신 로그인한 소유자 검사](docs/adr/0002-live-owner-session-replaces-broadcast-key.md)
  - [토스 테스트 결제와 서버 승인 확인](docs/adr/0003-toss-test-payment-with-server-confirmation.md)
  - [클러스터 모드: 공유 저장소와 Redis 중계](docs/adr/0004-cluster-mode-with-shared-stores-and-redis-relay.md)
  - [Cloudflare TURN 과 라이브별 단기 자격 증명](docs/adr/0007-cloudflare-turn-with-per-live-credentials.md)
- 용어: [GLOSSARY.md](GLOSSARY.md)

## 이 프로젝트의 출발점

타닥 라이브는 Codemit 과제 "치지직 만들기"로 만든 서비스에 새 이름과 화면 테마를 입힌 것입니다. 커밋 기록은 그대로 이어지고, 단계별 제출 태그는 [zoek1211/chzzk](https://github.com/zoek1211/chzzk)에 있습니다. 제출 당시 README(단계별 구현 범위, 직접 확인 절차, 테스트 목록)는 [docs/chzzk-assignment-README.md](docs/chzzk-assignment-README.md)에 그대로 옮겨 두었습니다.
