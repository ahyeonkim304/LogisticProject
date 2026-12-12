# 무료 상시 운영 가이드 (Oracle Cloud Always Free + HTTPS)

목표: **비용 0원 · 24시간 운영 · 보안 유지**

```
인터넷 ──443──▶ Caddy(자동 HTTPS) ──▶ Spring Boot 앱(컨테이너, 외부 비공개)
                                          │ TLS(tcps)
                                          ▼
                              Oracle Autonomous DB (Always Free, 접속 IP 제한)
```

| 구성 | 사용 서비스 | 비용 |
|------|-------------|------|
| 서버(VM) | Oracle Cloud **Always Free** 컴퓨트 (Ampere A1 또는 AMD Micro) | 무료 |
| DB | Oracle **Always Free Autonomous Database** (이 앱이 Oracle 전용이라 그대로 사용 가능) | 무료 |
| 도메인 | [DuckDNS](https://www.duckdns.org) 무료 서브도메인 | 무료 |
| HTTPS 인증서 | Let's Encrypt (Caddy 가 자동 발급/갱신) | 무료 |

> **알아둘 점**
> - 가입 시 신용/체크카드 본인 확인이 필요합니다. Always Free 리소스만 쓰면 청구되지 않으며, **"Pay As You Go 로 업그레이드"는 하지 마세요.**
> - Always Free 에도 한도가 있습니다 (VM 은 Always Free 라벨이 붙은 Shape 만, 부트볼륨 합계 200GB 이하). 콘솔에서 항상 **"Always Free-eligible"** 표시를 확인하세요.
> - 서울/춘천 리전은 A1 인스턴스가 "Out of capacity" 로 안 만들어질 때가 있습니다. 이럴 땐 시간대를 바꿔 재시도하거나 **AMD Micro(1GB)** 를 쓰세요 (아래 7번 메모리 설정 참고).
> - Oracle 은 장기간 거의 유휴 상태인 Always Free VM 을 회수할 수 있습니다. 콘솔의 알림 메일을 확인하고, 이 앱은 정기적으로 사용하세요.

---

## 1. Oracle Cloud 계정 / DB 만들기 (콘솔에서 직접)

1. <https://www.oracle.com/cloud/free/> 에서 가입 (홈 리전은 가입 후 변경 불가 → **Korea Central (Seoul)** 권장).
2. **Autonomous Database 생성**: 워크로드 *Transaction Processing*, 배포 *Serverless*, **"Always Free" 토글 ON**, DB 버전 19c 이상.
   - ADMIN 비밀번호는 길고 무작위로 설정(비밀번호 관리자에 저장).
   - **네트워크 접근**: "Secure access from allowed IPs and VCNs only" 선택 → 4번에서 VM 공인 IP 를 추가합니다. (DB 가 인터넷 전체에 열리지 않게 하는 핵심 설정)
   - **Require mutual TLS (mTLS) authentication** 은 **끄기** (지갑 파일 없이 TLS 로 접속하기 위함).
3. 생성 후 **Database actions → SQL** 에서 앱 전용 계정을 만듭니다 (ADMIN 계정을 앱이 쓰지 않게):

```sql
CREATE USER fulfill_app IDENTIFIED BY "강력한_DB_비밀번호" DEFAULT TABLESPACE data QUOTA 500M ON data;
GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE TO fulfill_app;
```

4. **DB Connection** 버튼 → *TLS authentication: TLS* 로 놓고 `…_high` 서비스의 연결 문자열을 복사해 둡니다 (`.env.example` 의 `DB_URL` 형식 참고).

## 2. VM 만들기

1. **Compute → Instances → Create**: 이미지 *Ubuntu 22.04/24.04*, Shape 는 **Always Free-eligible** (Ampere `VM.Standard.A1.Flex` 1 OCPU/6GB 이상 권장, 안 되면 `VM.Standard.E2.1.Micro`).
2. SSH 공개키를 등록하고(비밀번호 로그인 없음), 공인 IP 를 할당합니다. **공인 IP 를 기록**해 두세요.
3. **네트워킹(보안 목록/NSG) 인바운드 규칙** — 이것만 엽니다:
   - TCP **80**, **443** : `0.0.0.0/0`
   - TCP **22** (SSH) : **내 집/사무실 공인 IP/32 만** (가능하면 전 세계에 열지 않기)
4. 1번의 DB 설정으로 돌아가 **Access Control List 에 VM 공인 IP 를 추가**합니다.

## 3. 무료 도메인

1. <https://www.duckdns.org> 에서 서브도메인(예: `mylogistics`) 생성 → 값에 **VM 공인 IP** 입력.
2. 최종 주소: `https://mylogistics.duckdns.org`

## 4. VM 준비 (SSH 접속 후)

```bash
# 방화벽: Oracle 의 Ubuntu 이미지는 iptables 로 80/443 이 막혀 있어 직접 열어야 합니다
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80  -j ACCEPT
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
sudo iptables -I INPUT 6 -m state --state NEW -p udp --dport 443 -j ACCEPT
sudo apt-get update && sudo apt-get install -y iptables-persistent && sudo netfilter-persistent save

# Docker 설치
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER && newgrp docker

# 보안 업데이트 자동 적용
sudo apt-get install -y unattended-upgrades && sudo dpkg-reconfigure -plow unattended-upgrades
```

## 5. 앱 배포

```bash
git clone https://github.com/ahyeonkim304/LogisticProject.git && cd LogisticProject
cp .env.example .env && chmod 600 .env
nano .env        # DOMAIN, ACME_EMAIL, DB_URL, DB_USERNAME, DB_PASSWORD, ADMIN_INITIAL_* 입력
docker compose up -d --build
docker compose logs -f app      # "Started MainFulfillmentApplication" 이 보이면 성공
```

- 최초 1회는 `.env` 의 `DDL_AUTO=update` 로 테이블이 자동 생성됩니다. **생성이 끝나면 `DDL_AUTO=validate` 로 바꾸고** `docker compose up -d` 로 재적용하세요.
- 브라우저에서 `https://내도메인` 접속 → 로그인 화면 → `.env` 의 `ADMIN_INITIAL_ID` / `ADMIN_INITIAL_PASSWORD` 로 로그인.
- 로그인 후 `.env` 의 `ADMIN_INITIAL_PASSWORD` 값은 DB 에는 해시로만 저장됩니다. 서버 파일의 평문이 신경 쓰이면 값을 지워도 됩니다 (이미 계정이 있으면 사용되지 않음).

## 6. 운영

| 작업 | 명령 |
|------|------|
| 상태/로그 | `docker compose ps` / `docker compose logs -f --tail=100 app` |
| 업데이트 | `git pull && docker compose up -d --build` |
| 재시작 | `docker compose restart app` |
| 관리자 비밀번호 분실 | `.env` 에서 `ADMIN_INITIAL_PASSWORD` 변경 + `ADMIN_RESET_PASSWORD=true` → `docker compose up -d` → **완료 후 false 로 되돌리고 다시 up -d** |
| 중지 | `docker compose down` (데이터는 DB 에 있으므로 유지) |

- **백업**: Autonomous DB 는 자동 백업이 켜져 있습니다. 추가로 화면의 *CSV 다운로드* 로 주기적 내보내기를 권장합니다.
- 서버 재부팅 후에도 `restart: unless-stopped` 로 자동 기동됩니다.

## 7. 메모리가 작을 때 (AMD Micro 1GB)

`.env` 에 아래를 추가하고 VM 에 스왑을 만드세요.

```
JAVA_TOOL_OPTIONS=-Xmx384m -XX:+ExitOnOutOfMemoryError
APP_MEM_LIMIT=700m
```
```bash
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

---

## 적용된 보안 조치 요약

| 영역 | 내용 |
|------|------|
| 인증 | 모든 화면/API 로그인 필수 (원래는 URL 직접 호출 시 인증 없이 동작). 비밀번호 **BCrypt**, 비밀번호 검증 추가 (원래는 ID 만 확인) |
| 무차별 대입 | 같은 IP 또는 같은 ID 로 15분 안에 5회 실패 시 잠금 |
| CSRF | 모든 POST/PUT/DELETE 에 토큰 필수 (`csrf.js` 가 자동 첨부), 로그아웃은 POST |
| XSS | JSP 출력 전부 `<c:out>` 이스케이프, 검색 결과 렌더링 이스케이프, jQuery 자체 호스팅 + CSP 헤더 |
| 서버 간 연동 | 쇼핑몰/제조사 콜백 2개는 `X-Api-Key`(16자 이상)로만 허용, 키 미설정 시 완전 차단. 관리자 세션으로는 호출 불가 |
| 세션/쿠키 | HttpOnly, Secure(운영), SameSite=Lax, 세션 고정 공격 방어, 30분 만료 |
| 헤더 | CSP, HSTS, X-Frame-Options=DENY, nosniff, Referrer-Policy, Permissions-Policy |
| 비밀값 | DB 비밀번호/관리자 비밀번호/API 키는 코드가 아니라 `.env` (운영 프로파일은 기본값 없음 → 누락 시 기동 실패) |
| DB | 앱 전용 최소 권한 계정, DB 는 VM IP 에서만 접속 가능, TLS 암호화 |
| 컨테이너 | 비루트 사용자, 읽기 전용 FS, 모든 capability 제거, 앱 포트 외부 비공개 (Caddy 만 80/443) |
| 오류/로그 | 스택트레이스·내부 메시지 응답 미노출, SQL 로그 비활성화 |
| 기타 | CSV 다운로드 수식(Excel) 인젝션 방지, 업로드 2MB 제한, Spring Boot 2.5 → 2.7.18 (보안 패치) |

### 그래도 남아 있는 한계
- 관리자 계정은 단일 권한(ADMIN)입니다. 계정별 권한 구분이 필요하면 별도 개발이 필요합니다.
- 로그인 잠금은 메모리 기반이라 앱 재시작 시 초기화됩니다 (단일 서버 전제).
- 2단계 인증(OTP)은 없습니다. 더 강하게 막고 싶다면 Caddyfile 에 접속 허용 IP 제한(`@blocked not remote_ip …`)이나 Basic Auth 를 앞단에 추가할 수 있습니다.
