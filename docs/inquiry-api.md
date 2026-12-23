# 1:1 문의 API 계약과 비회원 문의 정책 (#299, #301, #303)

OpenAPI 계약은 서버의 `/v3/api-docs/web`(앱은 `/v3/api-docs/app`)이 기준이고, 이 문서는 그 계약을 풀어 쓴 것입니다.
예시의 이메일·전화번호는 모두 가짜 값입니다. 실제 개인정보로 시험하지 않습니다.

## API 목록

| method | path | 로그인 | 설명 |
|---|---|---|---|
| POST | `/api/v1/support/inquiries` | 선택 | 문의 접수. 비회원도 가능 |
| GET | `/api/v1/support/inquiries` | 필요 | 내 문의 목록 |
| GET | `/api/v1/support/inquiries/{inquiryId}` | 필요 | 내 문의 하나 |
| DELETE | `/api/v1/support/inquiries/{inquiryId}` | 필요 | 답변 전 내 문의 취소 |
| POST | `/api/v1/support/guest-inquiries/lookup` | 없음(문의번호 + 비밀번호) | 비회원 문의 조회 |
| POST | `/api/v1/support/guest-inquiries/cancel` | 없음(문의번호 + 비밀번호) | 답변 전 비회원 문의 취소 |
| GET·PATCH | `/api/v1/admin/inquiries/**` | 관리자 | 목록·상세·답변(관리자 API, 조회도 감사 로그에 남음) |

공통 응답 형식: 성공은 `{"success":true,"code":"SUCCESS","message":"OK","data":...,"timestamp":"..."}`,
실패는 `{"success":false,"code":"<오류 코드>","message":"...","errors":[{"field":"...","reason":"..."}],"timestamp":"..."}`(`errors`는 입력 오류일 때만).
인증은 `Authorization: Bearer {Access 토큰}`입니다.

## 소유권·인증 규칙

- 회원이 로그인한 채로 접수한 문의만 그 회원의 것입니다(`member_id`). 목록·상세·취소는 자기 문의만 다룹니다.
- 남의 문의, 비회원으로 접수한 문의, 취소한 문의, 없는 문의는 모두 똑같이 404 `INQUIRY_NOT_FOUND`입니다(다른 사람의 문의가 있는지 알 수 없게).
- 비회원 문의는 회원 API로 볼 수 없고, 문의번호와 접수 때 정한 비밀번호로 조회·취소합니다(아래 "비회원 문의 조회·취소"). 답변은 남긴 연락처로도 전달하고, 응답에 연락처는 돌려주지 않습니다.
- 토큰이 없거나 만료·폐기됐으면 401 `UNAUTHORIZED`(만료는 `TOKEN_EXPIRED`)입니다.

## 내 문의 목록 `GET /api/v1/support/inquiries`

| 파라미터 | 기본값 | 규칙 |
|---|---|---|
| `page` | 0 | 0부터 |
| `size` | 20 | 최대 100(넘으면 100) |
| `sort` | `id,desc` | `id` 또는 `createdAt`, `,asc`·`,desc`. 다른 기준은 400 `INVALID_INPUT` |

응답 `data`(PageResponse): `content`(아래 InquiryResponse 배열), `page`, `size`, `totalElements`, `totalPages`.

InquiryResponse:

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | number | 문의 ID |
| `inquiryType` | string | 문의 유형(최대 50자) |
| `title` | string | 제목 |
| `content` | string | 내용 |
| `answer` | string \| null | 답변. 답변 전이면 null |
| `status` | `RECEIVED` \| `ANSWERED` | 접수 / 답변 완료 |
| `createdAt` | string | 문의 시각(`2026-12-17T10:00:00`, 서울 시간) |

보유 기간이 지나 개인정보를 지운 문의는 `title`·`content`가 `(보유 기간이 지나 삭제됨)`, `answer`가 null로 보입니다.

```http
GET /api/v1/support/inquiries?page=0&size=20&sort=createdAt,desc
Authorization: Bearer {Access 토큰}

200
{"success":true,"code":"SUCCESS","message":"OK","data":{
  "content":[{"id":12,"inquiryType":"배송","title":"배송 문의","content":"언제 오나요?","answer":null,
              "status":"RECEIVED","createdAt":"2026-12-17T10:00:00"}],
  "page":0,"size":20,"totalElements":1,"totalPages":1},"timestamp":"2026-12-17T10:00:01+09:00"}
```

오류: 401 `UNAUTHORIZED`·`TOKEN_EXPIRED`, 400 `INVALID_INPUT`(정렬 기준), 429 `TOO_MANY_REQUESTS`(요청 제한).

## 내 문의 하나 `GET /api/v1/support/inquiries/{inquiryId}`

응답 `data`는 InquiryResponse 하나입니다. 오류: 401, 404 `INQUIRY_NOT_FOUND`(위 소유권 규칙).

## 문의 취소 `DELETE /api/v1/support/inquiries/{inquiryId}`

- 답변 전(`RECEIVED`) 내 문의를 지웁니다. 되돌릴 수 없습니다. 성공하면 200, `data`는 null입니다.
- 답변이 달린 문의는 409 `INQUIRY_ANSWERED`, 남의·비회원·이미 취소한·없는 문의는 404 `INQUIRY_NOT_FOUND`입니다.
- 관리자 답변과 동시에 들어와도 조건 확인과 삭제를 쿼리 하나로 하므로 답변이 달린 문의는 지워지지 않습니다.
- 다시 보내면 404입니다. 화면은 404를 "이미 취소됨"으로 보여 줘도 됩니다.

## 문의 접수 `POST /api/v1/support/inquiries`

요청 본문:

| 필드 | 필수 | 서버 검증 |
|---|---|---|
| `inquiryType` | 예 | 공백만은 안 됨, 50자 이하(앞뒤 공백은 지우고 저장) |
| `title` | 예 | 공백만은 안 됨, 200자 이하(앞뒤 공백은 지우고 저장) |
| `content` | 예 | 공백만은 안 됨, 5000자 이하 |
| `contactPhone` | 비회원은 전화·이메일 중 하나 | `^\d{2,3}-?\d{3,4}-?\d{4}$`, 하이픈을 빼고 저장 |
| `contactEmail` | 비회원은 전화·이메일 중 하나 | 이메일 형식, 255자 이하 |
| `privacyAgreed` | 비회원은 `true` 필수 | 회원은 생략 가능(가입 때 동의) |
| `guestPassword` | 아니요 | 비회원이 나중에 조회·취소할 때 쓸 비밀번호. 공백 없이 ASCII 영문·숫자·특수문자 8~64자. 보내지 않으면 나중에 조회·취소할 수 없음. 회원이 보낸 값은 쓰지 않음 |

요청 헤더 `Idempotency-Key`(선택): 1~128자 ASCII 영문·숫자·`._:-`. 접수 화면을 열 때 UUID를 하나 만들고, 응답을 못 받아 다시 보낼 때 같은 값을 씁니다.

응답: 201, `data`는 InquiryResponse, 헤더 `Idempotency-Replayed: true|false`(true면 새로 만들지 않고 처음 접수 건을 돌려줌).

```http
POST /api/v1/support/inquiries
Content-Type: application/json
Idempotency-Key: 3f1c2a7e-0d7b-4c55-9a51-6a1f2f0e9b10

{"inquiryType":"교환","title":"사이즈 교환","content":"L로 바꾸고 싶어요",
 "contactEmail":"guest@example.com","contactPhone":"010-0000-0000","privacyAgreed":true,
 "guestPassword":"fake-pass-1"}

201  Idempotency-Replayed: false
{"success":true,"code":"SUCCESS","message":"OK","data":{"id":31,"inquiryType":"교환",
 "title":"사이즈 교환","content":"L로 바꾸고 싶어요","answer":null,"status":"RECEIVED","createdAt":"2026-12-17T10:05:00"},
 "timestamp":"2026-12-17T10:05:00+09:00"}
```

| 오류 | 상황 |
|---|---|
| 400 `INVALID_INPUT` | 필수값 누락·길이·형식 오류(`errors`에 항목별 사유), 비회원인데 연락처가 둘 다 없음 |
| 400 `PRIVACY_CONSENT_REQUIRED` | 비회원인데 `privacyAgreed`가 true가 아님 |
| 400 `IDEMPOTENCY_KEY_INVALID` | `Idempotency-Key` 형식 오류 |
| 409 `IDEMPOTENCY_KEY_CONFLICT` | 같은 키로 다른 내용(또는 다른 사람)의 접수가 이미 있음 |
| 429 `TOO_MANY_REQUESTS` | IP별 요청 제한. `Retry-After`(초) 뒤에 다시 보냄 |
| 429 `INQUIRY_DAILY_LIMIT_EXCEEDED` | 비회원이 같은 전화번호나 이메일로 24시간에 5건을 넘게 접수함(`Retry-After` 없음) |

## 비회원 문의 조회·취소

`POST /api/v1/support/guest-inquiries/lookup`(조회), `POST /api/v1/support/guest-inquiries/cancel`(취소). 비밀번호가 주소·접속 로그에 남지 않도록 둘 다 POST 본문으로 받습니다.

```http
POST /api/v1/support/guest-inquiries/lookup
Content-Type: application/json

{"inquiryId":31,"password":"fake-pass-1"}
```

- `inquiryId`는 접수 응답의 `id`(문의번호), `password`는 접수할 때 보낸 `guestPassword`입니다. 접수 완료 화면에서 문의번호를 꼭 보여 줍니다(서버가 따로 알려 주지 않음).
- 조회 응답 `data`는 InquiryResponse(답변 포함)이고 연락처는 없습니다. 취소는 200, `data`는 null이며 되돌릴 수 없습니다.
- 비밀번호를 잊으면 다시 정할 수 없습니다. 답변은 남긴 연락처로 받습니다.

| 오류 | 상황 |
|---|---|
| 400 `INVALID_INPUT` | `inquiryId`나 `password`가 없음 |
| 404 `INQUIRY_NOT_FOUND` | 틀린 비밀번호, 없는·취소한·삭제된 문의, 비밀번호 없이 접수한 문의, 회원 문의(이유를 구분하지 않음) |
| 409 `INQUIRY_ANSWERED` | 취소만. 답변이 달린 문의 |
| 429 `INQUIRY_PASSWORD_LOCKED` | 한 문의번호에 첫 실패부터 1시간 동안 10번 틀림(조회·취소를 함께 셈). 그 시간이 끝날 때까지 맞는 비밀번호도 받지 않음 |
| 429 `TOO_MANY_REQUESTS` | IP별 요청 제한(조회·취소를 합쳐 1분 10번) |

## 비회원 문의 정책

### 입력 검증

위 표의 검증을 서버가 모두 합니다(Bean Validation + 서비스 검증). 화면 검증을 건너뛰어도 같은 오류가 납니다.

### 요청 제한·스팸 방지

- 접속 IP마다 1분에 10번까지 받습니다(`RATE_LIMIT_PER_MINUTE`, 기본 10). 넘으면 429와 `Retry-After`. 로그인·재발급과는 따로 셉니다.
- 같은 접수를 다시 보내면 새로 만들지 않습니다(아래 중복 처리).
- 같은 전화번호나 같은 이메일(대소문자 무시)로는 첫 접수부터 24시간 동안 5건까지 받습니다(`GUEST_INQUIRY_DAILY_LIMIT`). 넘으면 429 `INQUIRY_DAILY_LIMIT_EXCEEDED`. 다시 보낸 접수는 세지 않고, 취소해도 접수한 수는 줄지 않습니다. 회원에게는 적용하지 않습니다.
- 남의 연락처를 적어 그 연락처의 하루 한도를 채울 수 있습니다. 이때 주인은 다른 연락처를 적거나 로그인해서 접수합니다.
- 횟수를 세는 Redis 키에는 연락처를 그대로 두지 않고 서버 키로 해시합니다.
- 로봇 확인(캡차)은 없습니다.

### 동의 기록

- 비회원은 `privacyAgreed=true`가 있어야 접수됩니다. 접수할 때 동의 시각(`privacy_agreed_at`)과 그때 시행 중인 개인정보 처리방침 버전(`privacy_policy_version`)을 문의에 함께 저장합니다.
- 회원이 `privacyAgreed=true`를 보내면 같은 방식으로 남기고, 보내지 않으면 가입 때 동의로 갈음합니다.
- 동의 기록은 개인정보를 지운 뒤에도 분쟁 근거로 남깁니다.

### 멱등성·중복 처리

| 경우 | 동작 |
|---|---|
| 같은 `Idempotency-Key` + 같은 내용, 7일 안 | 처음 접수 건을 201로 돌려줌(`Idempotency-Replayed: true`). 동시에 들어와도 DB unique 키로 한 건만 남음 |
| 같은 `Idempotency-Key` + 다른 내용 | 409 `IDEMPOTENCY_KEY_CONFLICT` |
| 7일이 지난 키 | 새 접수로 받음(예전 건의 키는 비움) |
| 키 없음 + 같은 사람(회원 ID, 비회원은 같은 전화번호나 이메일)이 같은 유형·제목·내용·연락처를 1분 안에 다시 보냄 | 처음 접수 건을 돌려줌. 거의 동시에 들어온 두 요청까지는 막지 못하므로 재전송이 있는 화면은 키를 보냄 |

"같은 내용"은 유형·제목(앞뒤 공백 제외)·내용·연락처(전화는 하이픈 제외, 이메일은 앞뒤 공백 제외)·`guestPassword`가 모두 같은 것입니다.

### 개인정보 접근·보유·파기

| 항목 | 정책 |
|---|---|
| 수집 항목 | 연락처(전화·이메일 중 하나 이상), 문의 유형·제목·내용, 조회용 비밀번호(선택, BCrypt 해시로만 저장) |
| 접근 | 비회원 본인은 문의번호와 비밀번호로 조회(응답에 연락처 없음). 그 밖에는 관리자만 `/api/v1/admin/inquiries/**`로 보고, 관리자 조회는 감사 로그에 남음 |
| 보유 | 답변한 문의는 마지막 변경 후 3년(`INQUIRY_PERSONAL_DATA_RETENTION_DAYS`, 기본 1095일, 1095 미만으로는 설정 불가). 답변하지 않은 비회원 문의는 마지막 변경(보통 접수) 후 3개월(`UNANSWERED_GUEST_INQUIRY_RETENTION_MONTHS`, 기본 3). 답변 전 회원 문의는 지우지 않음 |
| 파기 | 매일 05:30 작업이 연락처·이메일·제목·내용·답변·관리자 메모·비밀번호 해시를 지우고 `personal_data_purged_at`을 채움. 유형·상태·동의 기록은 남김. 답변하지 않은 비회원 문의는 동의 기록까지 행 전체를 지움 |
| 취소 | 회원·비회원이 취소한 문의는 바로 행을 지움 |
| 로그 | 연락처·내용·비밀번호·토큰·`Idempotency-Key`를 로그에 남기지 않음 |

## 확인 방법

- 서버 테스트: `GuestInquiryAccessTests`, `GuestInquiryLimitTests`, `PersonalDataRetentionTests`, `InquiryCancelAndDuplicateTests`, `CustomerApiTests`, `MemberApiGapsTests`, `ConsentApiTests`.
- 디버그 환경에서 직접 확인: [디버그용 비운영 환경](debug-environment.md).
