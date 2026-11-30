# Leafy 배포 (Windows 데스크톱 + Tailscale)

> ⚠ **`docker compose down -v` 를 하지 말 것.**
> `-v` 는 MinIO 볼륨(`leafy_minio_data`)을 지운다. 업로드 사진이 사라지고, 다음 기동 때
> **도감 이미지 217장(약 73MB)을 `www.nongsaro.go.kr` 에서 다시 받는다.**
> 네트워크 이상 탐지에는 이 다운로드가 위양성으로 잡힐 수 있다.
> 컨테이너만 내릴 때는 `docker compose down`(볼륨 유지)을 쓴다.

도커허브 이미지(`gicks/ai-ops-leafy-backend`, `gicks/ai-ops-leafy-frontend`)를 받아 실행한다.
같은 tailnet 에 있는 팀원만 `http://<Tailscale IP>` 로 접속할 수 있다.

| 구성 | 위치 | 밖으로 열린 포트 |
|---|---|---|
| 프론트 (nginx) | 컨테이너 | Tailscale IP 의 80 |
| 백엔드 | 컨테이너 | 없음 (nginx 가 `/api` 로 넘김) |
| MinIO (사진 저장소) | 컨테이너 | 없음 (nginx 가 `/files` 로 넘김) |
| PostgreSQL | Windows 에 직접 설치 | 5432 (이 PC 안에서만) |

## 1. 준비물

- Docker Desktop
- Tailscale (로그인 후 Connected 상태)
- PostgreSQL 17 (설치할 때 정한 `postgres` 관리자 비밀번호를 기억해 둔다)

## 2. DB 준비 (처음 한 번)

PowerShell 에서 실행한다. 새 비밀번호를 물으면 `.env` 의 `DB_PASSWORD` 로 쓸 값을 넣는다.

```powershell
& "C:\Program Files\PostgreSQL\17\bin\createuser.exe" -h 127.0.0.1 -U postgres -P leafy_user
& "C:\Program Files\PostgreSQL\17\bin\createdb.exe"   -h 127.0.0.1 -U postgres -O leafy_user leafy_dev
```

## 3. 설정 파일

이 `deploy` 폴더에서 `.env.example` 을 `.env` 로 복사하고 빈 값을 채운다.
`TAILSCALE_IP` 는 Tailscale 앱의 이 기기 IPv4 주소다.

## 4. 실행

```powershell
docker compose pull
docker compose up -d
docker compose logs -f backend
```

`Started LeafyApplication` 이 보이면 기동된 것이다.

### DB 연결이 거부될 때

로그에 `no pg_hba.conf entry for host "X.X.X.X"` 가 보이면, 컨테이너의 접속을 PostgreSQL 이 막은 것이다.
관리자 권한으로 `C:\Program Files\PostgreSQL\17\data\pg_hba.conf` 맨 아래에 그 주소를 허용하는 줄을 넣고
Windows 서비스에서 `postgresql-x64-17` 을 재시작한다.

```
host    leafy_dev    leafy_user    X.X.X.X/32    scram-sha-256
```

## 5. 식물 도감 데이터 넣기 (처음 한 번)

백엔드가 한 번 기동해 테이블이 만들어진 뒤 실행한다. 여러 번 실행해도 중복되지 않는다.

```powershell
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -h 127.0.0.1 -U leafy_user -d leafy_dev -f ..\db\seed\plant_species.sql
```

도감 이미지 217장은 **MinIO 볼륨이 비어 있는 첫 기동 때만** 농사로 원본에서 받아 MinIO 에 올린다.
완료되면 로그에 `[PlantImages] 도감 이미지 복구 완료` 가 남는다. 볼륨이 살아 있으면 다시 받지 않는다(`복구=0`).
외부 다운로드를 아예 막으려면 `.env` 가 아니라 compose 의 backend 환경변수에 `RESTORE_PLANT_IMAGES: "false"` 를 넣는다.

## 6. 접속 확인

팀원 PC(같은 tailnet)에서 `http://<TAILSCALE_IP>` 를 연다. 회원가입 후 로그인한다.

## 업데이트

```powershell
docker compose pull
docker compose up -d
```

## 데이터 백업

- 사진·도감 이미지: `leafy_minio_data` 도커 볼륨(compose 의 `name: leafy` 로 이름 고정).
  `docker compose down -v` 는 이 볼륨을 **삭제**하므로 쓰지 않는다. 지우면 도감 이미지 217장을 다시 받는다.
- DB: `pg_dump -h 127.0.0.1 -U leafy_user leafy_dev > leafy_backup.sql`

## 카카오 로그인을 다시 켜려면

`SPRING_PROFILES_ACTIVE` 를 `dev,kakao` 로 바꾸고 `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET`,
`KAKAO_REDIRECT_URI` 를 넣는다. 켜면 알림도 앱 안 알림함 대신 카카오톡으로 발송된다.

## 원 소스 IP (신뢰 프록시)

앱 로그의 `source_ip` 는 위조를 막기 위해 **신뢰 프록시에서 온 요청만** `X-Forwarded-For` 를 읽는다.

| 설정 | 위치 | 지금 값 | 뜻 |
|---|---|---|---|
| `TRUSTED_PROXIES` | backend | `10.203.0.10/32` | 백엔드 바로 앞 = 프론트 nginx 고정 IP |
| `TRUSTED_PROXIES` | frontend | 비움 | nginx 앞 = 아무것도 없음 |

- 도커 게이트웨이(`10.203.0.1`)는 **어느 쪽에도 넣지 않는다.** Docker Desktop 에서는 외부 요청이 모두 게이트웨이에서 온 것으로 보여서, 넣는 순간 위조가 그대로 통한다.
- 같은 이유로 Docker Desktop 에서는 팀원 요청의 `source_ip` 가 게이트웨이 주소로 남는다(위조는 막히지만 실제 Tailscale IP 는 보이지 않는다).
- **AIOps 스택의 nginx 가 이 앞에 붙으면**, 그 nginx 의 고정 IP 를 frontend 와 backend 의 `TRUSTED_PROXIES` 양쪽에 추가한다.


## AIOps Remediation 준비 (관리 API · nginx 관리 include · MinIO 앱 계정)

AIOps Remediation Controller 의 2차 조치(계정 잠금·세션 회수·기능 중지, nginx 경로 차단·속도 제한·점검 모드,
MinIO 익명 정책 제거·앱 키 중지)를 받을 수 있게 하는 설정이다.
계약은 graduation-project 의 `docs/remote/APP_API_EXECUTOR_CONTRACT.md`, `docs/remote/EDGE_STORAGE_HOST_ACTIONS.md` 다.

| 기능 | 이 compose 에서 하는 일 |
|---|---|
| 관리 API | 백엔드 `/api/admin/remediation/**`. `.env` 의 `LEAFY_REMEDIATION_API_KEY`(X-API-Key) 로만 열린다. 비어 있으면 꺼진다. 프론트 nginx 는 이 경로를 공개하지 않는다(404). |
| nginx 관리 include | 프론트에 `io.leafy.remediation=workload` 라벨, `./remediation-edge` → `/etc/nginx/remediation` bind mount. |
| MinIO 앱 계정 | `minio-init` 이 non-root 사용자(`MINIO_APP_USER`)와 그 아래 서비스 계정(`STORAGE_ACCESS_KEY`)을 만든다. 앱은 root 키를 쓰지 않는다. |

### 1. 기존 설치의 `.env` 옮기기 (한 번)

예전에는 앱이 MinIO root 키(`STORAGE_ACCESS_KEY`/`STORAGE_SECRET_KEY`)를 그대로 썼다. MinIO 데이터 볼륨의 root 계정은 그대로 두고 이름만 옮긴다.

1. 예전 `STORAGE_ACCESS_KEY` 값 → `MINIO_ROOT_USER`, 예전 `STORAGE_SECRET_KEY` 값 → `MINIO_ROOT_PASSWORD`
2. `MINIO_APP_USER=leafy-app`, `MINIO_APP_USER_PASSWORD`=새 난수
3. `STORAGE_ACCESS_KEY`=새 키 이름(root 와 다르게, 3~20자), `STORAGE_SECRET_KEY`=새 난수(8~40자)
4. `LEAFY_REMEDIATION_API_KEY`=새 난수(`.env.example` 의 생성 명령). 이 값은 AIOps 쪽 비밀 파일에도 넣는다.

값은 채팅·커밋에 남기지 않는다. 버킷은 이미 있으므로 `minio-init` 은 익명 읽기 정책을 다시 걸지 않는다(예전 앱이 걸어 둔 정책이 그대로 남는다).

### 2. 이미지와 기동

이 기능이 들어간 백엔드·프론트 이미지(develop 빌드)를 `BACKEND_TAG`·`FRONTEND_TAG` 에 넣고:

```powershell
docker compose pull
docker compose up -d
docker compose logs minio-init          # 마지막 줄 "minio-init: 완료"
docker compose ps minio-init            # Exited (0)
Get-Content .\remediation-edge\managed.conf   # "# Leafy remediation managed v1" 한 줄
docker exec leafy-frontend nginx -T | Select-String "remediation/managed.conf:|leafy_remediation"
```

`minio-init` 이 실패하면 백엔드가 뜨지 않는다(`service_completed_successfully`). 로그의 이유를 고친 뒤 `docker compose up -d` 를 다시 한다.
이미 있는 서비스 계정의 비밀을 바꾸려면 `mc admin user svcacct edit` 으로 바꾼 뒤 `.env` 를 맞춘다(minio-init 은 기존 비밀을 바꾸지 않는다).

### 3. 관리 API 를 AIOps PC 에 HTTPS 로 내보내기

Controller 는 HTTPS 만 호출한다. 백엔드는 이 PC 의 `127.0.0.1:18080` 에만 열려 있으므로 Tailscale Serve 로 내보낸다.

```powershell
tailscale serve --bg --https=8443 http://127.0.0.1:18080
tailscale serve status
```

AIOps PC 에서 확인(키는 파일에서 읽어 명령줄에 남기지 않는다):

```bash
curl -s -H "X-API-Key: $(cat /path/to/leafy_remediation_api_key)" https://<이 PC 의 MagicDNS 이름>:8443/api/admin/remediation/features/upload
# {"target":"leafy-backend","resource":{"id":"upload"},"version":"0","enabled":true,"last_operation":null}
```

키 없이 부르면 401, `LEAFY_REMEDIATION_API_KEY` 가 비어 있으면 404 다. 프론트(`http://<TAILSCALE_IP>/api/admin/remediation/...`)로는 항상 404 다.

### 4. 되돌리기

- 관리 API 끄기: `LEAFY_REMEDIATION_API_KEY` 를 비우고 `docker compose up -d backend`
- 남아 있는 계정 잠금·기능 중지는 Controller 의 복구 승인(UNLOCK_ACCOUNT·ENABLE_FEATURE)으로 푼다. 잠금은 만료 시각이 지나면 서버가 스스로 푼다.
- nginx 관리 include 는 Controller 의 RESTORE_NGINX 로 되돌린다. 손으로 고치면 실행기가 이후 계획을 거부한다.
