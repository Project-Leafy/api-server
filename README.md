<div align="center">

<img src="https://raw.githubusercontent.com/Project-Leafy/.github/main/assets/banner.svg" alt="Leafy 배너" width="100%">

# Leafy API Server

</div>

> **사진 한 장으로 식물을 알아보고, AI로 진단하고, 때맞춰 챙겨 주는 반려식물 케어 서비스 _Leafy_ 의 백엔드**입니다.

![Java](https://img.shields.io/badge/Java_17-007396?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot_3.5-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?logo=postgresql&logoColor=white)
![AWS](https://img.shields.io/badge/AWS_EC2·RDS·S3-232F3E?logo=amazonaws&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white)
![GitHub Actions](https://img.shields.io/badge/GitHub_Actions-2088FF?logo=githubactions&logoColor=white)

| 저장소 | 역할 |
| :-- | :-- |
| **api-server** (여기) | REST API, AI·외부 API 연동, 알림 스케줄러, 추천 배치 |
| [frontend](https://github.com/Project-Leafy/frontend) | 모바일 웹 화면 (HTML/CSS/Vanilla JS) |

---

## ✨ 이 서버가 하는 일

| 기능 | 설명 | 핵심 API |
| :-- | :-- | :-- |
| 📷 **AI 식물 식별** | 사진을 [Plant.id](https://plant.id)로 보내 종을 식별하고, 내 식물 등록에 필요한 정보를 돌려줍니다. 사전에 없는 종은 설명을 생성해 저장합니다. | `POST /api/v1/plants/identify` |
| 🩺 **AI 건강 진단** | 잎 사진을 Plant.id 건강 진단에 보내 병해충을 판별하고 병명·확률·처방을 기록합니다. 진단 후 D+2 관리 팁, D+5 상태 확인 알림을 보냅니다. | `POST /api/v1/diagnosis` |
| 🪴 **내 식물 관리** | 반려식물 등록·수정·삭제, 상태(건강/아픔/시듦) 관리, 관리 팁·적정 온습도 조회 | `/api/v1/my-plants` |
| 📔 **성장 일지** | 식물별 사진 일지 작성, 전체 식물 일지 피드 | `/api/v1/plants/{id}/journal`, `/api/v1/journal/feed` |
| 📅 **관리 일정** | 물주기·분갈이·비료 일정 등록과 조회 | `/api/v1/schedules` |
| 🔔 **스마트 알림** (카카오톡) | 매일 08시 오늘의 관리 알림 (기상청 단기예보로 비 오는 날은 문구 조정), 09시 진단 후속 케어, 10시 입양 기념일(D+1 … D+730) 알림 | 스케줄러 |
| 🌱 **맞춤 식물 추천** | 설문(빛·경험·반려동물 등)에 사용자 기록 분석을 더해 식물 253종 중 상위 10개를 추천합니다. 반려동물이 있으면 독성 식물을 제외합니다. | `POST /api/v1/recommendations` |
| 🔐 **카카오 로그인** | OAuth2 로그인 후 JWT 발급 | `GET /login/kakao` |

> 전체 API는 서버 실행 후 Swagger UI(`/swagger-ui.html`)에서 확인할 수 있습니다.

---

## 🏗️ 아키텍처

```mermaid
flowchart LR
    U["📱 사용자<br/>(모바일 웹)"] --> N["Nginx<br/>정적 파일 + /api 프록시"]
    N --> S["Spring Boot<br/>api-server"]
    S --> DB[("PostgreSQL<br/>AWS RDS")]
    S --> S3[("AWS S3<br/>이미지 · 식물 데이터")]
    S -->|식별·진단| P["Plant.id API"]
    S -->|로그인·알림| K["Kakao OAuth / 메시지"]
    S -->|날씨| W["기상청 단기예보"]
    S -->|식물 원천 데이터| G["농사로 · 공기정화식물 API"]
```

<details>
<summary>AWS 인프라 구성도 보기</summary>

<img width="1047" alt="AWS 인프라 구성도" src="https://github.com/user-attachments/assets/2d44e5af-b3dc-4660-a736-0f783f5fe265" />
<img width="731" alt="배포 흐름" src="https://github.com/user-attachments/assets/28b4afa4-1832-42f4-bcb7-68ad79b767ee" />

</details>

**배포:** `main`에 push하면 GitHub Actions가 bootJar 빌드 → Docker Hub 푸시 → EC2에서 컨테이너를 교체합니다 ([`deploy.yml`](.github/workflows/deploy.yml)).

### 백그라운드 작업

| 시각 (KST) | 작업 | 위치 |
| :-- | :-- | :-- |
| 03:00 | 사용자 물주기 패턴·성공/실패 식물 특성 분석 → 추천 가중치 갱신 | `recommendation/scheduler/AnalysisScheduler` |
| 08:00 | 오늘 일정(물주기·분갈이·비료) 알림, 날씨 반영 | `notification/scheduler/NotificationScheduler` |
| 09:00 | 진단 후속 케어 (D+2 팁, D+5 상태 확인) | 〃 |
| 10:00 | 입양 기념일 알림 | 〃 |

---

## 📁 코드 구조

도메인별 패키지(`controller / service / repository / domain / dto`)로 나뉩니다.

```
src/main/java/com/leafy
├── plant/            # 식물 식별, 내 식물, 식물 사전 데이터(농사로 배치 + GPT 보강, 캐시)
├── diagnosis/        # AI 건강 진단과 진단 이력
├── journal/          # 성장 일지
├── schedule/         # 관리 일정
├── notification/     # 카카오 메시지, 기상청 날씨, 알림 스케줄러
├── recommendation/   # 맞춤 추천 점수 계산, 사용자 패턴 분석 배치
├── user/             # 사용자 정보, 위치
└── global/           # 보안(OAuth2·JWT), S3 업로드, Swagger, 공통 설정
```

---

## 🚀 로컬 실행

**준비물:** JDK 17, PostgreSQL

```bash
git clone https://github.com/Project-Leafy/api-server.git
cd api-server
createdb leafy_dev            # UTF-8 데이터베이스
# 프로젝트 루트에 아래 변수로 .env 파일을 만든 뒤
./gradlew bootRun             # 기본 프로필: dev
```

`.env`에 필요한 변수 (값은 팀 노션 참고, 저장소에 커밋하지 않습니다):

| 변수 | 용도 |
| :-- | :-- |
| `DB_USERNAME_DEV`, `DB_PASSWORD_DEV` | 로컬 PostgreSQL 계정 |
| `JWT_SECRET_KEY_DEV` | JWT 서명 키 |
| `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET` | 카카오 로그인·메시지 |
| `PLANT_ID_API_KEY` | Plant.id 식별·진단 |
| `AWS_ACCESS_KEY`, `AWS_SECRET_KEY`, `S3_BUCKET_NAME` | 이미지 업로드 |
| `NONGSARO_API_KEY`, `AIR_PURIFIY_KEY`, `OPENAI_API_KEY` | 식물 원천 데이터 수집·설명 보강 (관리자 배치, 데이터 테스트) |

실행 후 👉 http://localhost:8080/swagger-ui.html

---

## 🗄️ DB 스키마

스키마는 **Flyway**가 관리합니다 (`src/main/resources/db/migration`). Hibernate는 엔티티와 테이블이 같은지 검증만 합니다(`ddl-auto: validate`).

- 스키마를 바꿀 때는 엔티티 수정과 함께 `V2__설명.sql`처럼 새 마이그레이션 파일을 추가합니다. 이미 적용된 파일은 고치지 않습니다.
- Flyway 도입 전에 만들어진 DB는 처음 기동할 때 V1 기준선으로 표시만 되고, 테이블과 데이터는 그대로 유지됩니다.

---

## 🧪 테스트

```bash
./gradlew test          # Docker 필요 (PostgreSQL 16 컨테이너를 띄운다)
```

- `characterization/`: 리팩토링 전 API의 **현재 동작**을 고정한 테스트입니다. `현재_버그_`로 시작하는 테스트는 고쳐야 할 동작을 기록한 것이라, 그 동작을 고치는 PR에서 기대값을 함께 바꿉니다.
- 외부 의존은 대역으로 바꿉니다. 파일 저장소는 Mockito, Plant.id는 MockWebServer를 씁니다.
- `FlywayBaselineTest`: 이미 운영 중인 DB에 Flyway를 처음 켰을 때 기존 테이블과 데이터를 건드리지 않는지 확인합니다.
- 외부 API를 실제로 호출하는 데이터 수집 스크립트는 기본 테스트에서 빠져 있습니다. 필요할 때만 `./gradlew dataPipeline --tests '<클래스>'`로 실행합니다.

---

## 🤝 협업 규칙

- **브랜치:** `main`(배포) ← 기능 브랜치(`feat/…`, `fix/…`)에서 PR, 1명 이상 승인 후 병합
- **커밋:** `feat` · `fix` · `docs` · `style` · `refactor` · `test` · `chore` 접두사 사용 (예: `feat: 카카오 소셜 로그인 API 구현`)
