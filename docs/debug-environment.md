# 디버그용 비운영 환경 (#301)

운영 서버·운영 DB와 완전히 분리된 디버그 서버를 이 PC의 Docker로 띄웁니다. 앱·웹 개발 빌드의 API 주소를 여기로 돌려 시험합니다.

| 항목 | 값 |
|---|---|
| API 주소 | `http://localhost:18080` (이 PC에서만 열림) |
| Swagger | `http://localhost:18080/swagger-ui/index.html` |
| OpenAPI | `http://localhost:18080/v3/api-docs/web`, `/app`, `/admin` |
| DB | MySQL 8.4 `127.0.0.1:13306` (`shopping`, 계정은 `compose.debug.yaml`의 디버그 전용 값) |
| Redis | `127.0.0.1:16379` |
| 설정 | `local` 프로파일(`application-local.yaml`). CORS는 `http://localhost:3000`(웹), `http://localhost:5173`(관리자) |
| 관리자 계정 | `application-local.yaml`의 `admin.bootstrap` 값(저장소에 공개된 개발용 계정) |

Android 에뮬레이터에서는 `http://10.0.2.2:18080`, iOS 시뮬레이터에서는 `http://localhost:18080`으로 접속합니다.

## 실행·정리

```powershell
docker compose -f compose.debug.yaml up -d --build
```

```powershell
docker compose -f compose.debug.yaml down -v
```

`down -v`는 디버그 DB까지 지웁니다. 데이터를 남기려면 `-v`를 빼세요.

## 데이터 규칙

- 실제 개인정보를 넣지 않습니다. 이메일은 `@example.com`, 전화번호는 `010-0000-0000`처럼 가짜 값을 씁니다.
- 회원은 `POST /api/v1/auth/signup`으로 가짜 이메일로 만듭니다.
- 운영 `.env`, 운영 DB 덤프, 운영 키를 이 환경에 넣지 않습니다.

## 확인 시나리오

### 로그인 세션 확인 ([docs/auth-session.md](auth-session.md))

1. 앱 로그인 `POST /api/v1/app/auth/login`을 두 번 해서 기기 A·B 세션을 만든다.
2. 기기 A의 Refresh 토큰 R1로 `POST /api/v1/app/auth/refresh` → 새 토큰 R2·A2를 받지만 쓰지 않는다(응답 유실 흉내).
3. R1로 `POST /api/v1/app/auth/logout` → 200.
4. R2로 재발급 → 401, A2로 `GET /api/v1/me` → 401. 기기 B의 재발급은 200.
5. 같은 로그아웃을 다시 보내도 200.
6. 기기 B에서 `DELETE /api/v1/me`(탈퇴) → B의 재발급·Access 토큰 모두 401.

### 1:1 문의 확인 ([docs/inquiry-api.md](inquiry-api.md))

1. 비회원으로 `Idempotency-Key`를 붙여 두 번 접수 → 같은 `id`, 두 번째 응답 헤더 `Idempotency-Replayed: true`.
2. 같은 키로 내용을 바꿔 접수 → 409 `IDEMPOTENCY_KEY_CONFLICT`.
3. `privacyAgreed` 없이 비회원 접수 → 400 `PRIVACY_CONSENT_REQUIRED`.
4. 회원으로 접수 → 목록·상세 → 취소 200 → 상세 404. 다른 회원의 취소는 404, 답변된 문의 취소는 409 `INQUIRY_ANSWERED`.
5. 1분 안에 같은 IP에서 11번 접수 → 429와 `Retry-After`.
6. 비회원으로 `guestPassword`를 넣어 접수 → 응답의 `id`와 비밀번호로 `POST /api/v1/support/guest-inquiries/lookup` 200, 틀린 비밀번호는 404 → `cancel` 200 → 다시 조회 404.
7. 같은 이메일로 내용을 바꿔 6번 접수 → 6번째는 429 `INQUIRY_DAILY_LIMIT_EXCEEDED`.

### 상품 여러 개 상세

`GET /api/v1/products/details?ids=1,2,3` → 보이는 상품만 요청 순서대로. 51개 이상이면 400.

## OPEN_QUESTIONS

- **공유 staging 서버가 없습니다.** 지금 비운영 환경은 각자 PC의 이 디버그 환경뿐이라 실기기·외부 테스터는 접속할 수 없습니다.
  공유 staging(주소, 승인된 테스트 계정 관리, 운영과 분리된 DB·키)을 둘지, 둔다면 어디에 둘지 정해야 합니다.
