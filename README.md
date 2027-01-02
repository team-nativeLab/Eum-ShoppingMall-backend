# Eum-ShoppingMall-backend
이음산업건설 쇼핑몰 백엔드

## 데이터베이스 마이그레이션

MySQL 스키마는 Flyway로 관리합니다. 빈 데이터베이스는 Hibernate가 엔티티 매핑을 검증하기 전에 `src/main/resources/db/migration`의 버전별 스크립트를 적용합니다. 이미 적용한 마이그레이션은 고치지 않습니다. 엔티티를 바꾸는 변경에 다음 번호의 `V<number>__description.sql` 파일을 함께 추가합니다.

V56은 2026-12-07 공개 응답 스냅샷에서 확인된 손상 콘텐츠를 고객 화면에서 격리하고 관리자 재입력 표시를 남깁니다. 복구 대상 ID와 원본 문구가 없어 복원하지 않은 약관 본문은 [운영 데이터 복구 내역](docs/data-repair-v56.md)을 참고하세요. 운영에서는 API 배포와 별도로 마이그레이션 전용 작업을 실행해야 합니다.

재고·수량·가격·금액 컬럼에는 CHECK 제약(`ck_<테이블>_<컬럼>`, 재고·금액은 0 이상, 수량은 1 이상)을 둡니다. 새로 만드는 같은 종류의 컬럼에도 붙입니다. 앱 코드가 제약을 어기면 `409 CONCURRENT_UPDATE`가 됩니다.

`test` 프로파일은 마이그레이션 스크립트가 MySQL 전용이므로 H2 스키마 자동 생성을 쓰고 Flyway를 끕니다. CI는 빈 MySQL 8.4 데이터베이스에서 `ddl-auto: validate`로 애플리케이션을 띄웁니다. 마이그레이션이 실패하거나 엔티티와 맞지 않으면 필수 검사인 `Validate database migrations`에서 막힙니다.

운영(ECS)에서는 API 서버가 뜰 때 마이그레이션하지 않습니다(#131). 마이그레이션 전용 계정을 받는 일회성 `migrate` 작업(`SPRING_PROFILES_ACTIVE=prod,migrate`)이 Flyway를 적용하고 Hibernate 검증까지 마친 뒤 종료 코드 0으로 끝나고(`MigrationOnlyRunner`), API는 `SPRING_FLYWAY_ENABLED=false`와 DML 전용 앱 계정으로 뜹니다. CI의 `Validate database migrations`도 이 `migrate` 프로파일로 돌려 종료 코드 0을 확인합니다. 절차는 `docs/deployment-aws.md`의 "DB 계정과 마이그레이션"을 따릅니다.

`local` 프로파일도 Flyway와 Hibernate 검증을 씁니다. 이전에 Hibernate `update`로 만든 로컬 데이터베이스를 보존하려고, 이미 있는 로컬 스키마를 버전 1로 베이스라인 처리합니다. 이 베이스라인은 로컬에서만 씁니다. 운영에서는 자동 베이스라인을 켜지 않습니다. 기존 운영 데이터베이스에 Flyway를 연결하기 전에는 스키마를 확인하고 직접 베이스라인을 잡습니다. 첫 마이그레이션은 기본 카테고리나 관리자 계정을 만들지 않으며, 이 데이터는 계속 애플리케이션 부트스트랩이 맡습니다.

쓰지 않는 스키마: 휴대폰 본인인증을 없애면서(#250) V43의 `member.phone_verified_at` 컬럼과 `identity_verification_use` 테이블은 코드가 더 읽지 않습니다. 이미 적용한 마이그레이션이라 파일은 남기고, 정리는 새 마이그레이션으로 합니다.

## 관리자 내부 메모와 상태 변경 이력

- **내부 메모(#223):** 관리자 주문(`PATCH /api/v1/admin/orders/{orderId}`)과 1:1 문의(`PATCH /api/v1/admin/inquiries/{inquiryId}`)에 `adminMemo`(2,000자)를 보내면 저장하고, 빈 문자열이면 지웁니다. 고객 응답에는 없고, 개인정보 보관 기간이 지나면 다른 개인정보와 함께 지웁니다.
- **상태 변경 이력(#223):** 관리자 주문·1:1 문의·상품 문의 상세에 `statusHistory`(`status`, `occurredAt`, `note`)가 오래된 것부터 있습니다. 주문은 접수·결제·입금·만료·취소처럼 시스템이 바꾼 상태와 관리자 상태 변경을 모두 남기고, 문의는 접수·답변 등록·답변 취소를 남깁니다. `note`는 정해 둔 문구만 씁니다. 이력이 생기기 전의 데이터는 남아 있던 시각(접수·결제·취소·답변)으로 채웠습니다. 상품 문의 목록에는 이력을 싣지 않습니다.
- **주문 상태 변경:** `PATCH /api/v1/admin/orders/{orderId}`는 `PAID→PREPARING→SHIPPED→DELIVERED`를 한 단계씩만 허용합니다. `SHIPPED`로 바꿀 때 택배사·송장번호가 이미 있거나 같은 요청에 있어야 합니다(없으면 400 `INVOICE_REQUIRED`). 결제 전·입금·취소·만료 상태는 이 경로에서 바꾸지 않습니다. 상태·송장 변경은 환불·재고·쿠폰·적립금에 영향을 주지 않습니다.
- **관리자 주문 취소:** `POST /api/v1/admin/orders/{orderId}/cancel`은 `WAITING_DEPOSIT`, `PAID`, `PREPARING`에서만 됩니다. `PENDING`은 이 경로로 취소할 수 없어 409 `CANCEL_NOT_ALLOWED`이며, 만료 작업이 처리합니다. 입금 대기 주문은 `EXPIRED`, 결제 완료 주문은 PG 전액 환불 뒤 `CANCELED`가 됩니다. 주문 생성 때 예약한 재고·쿠폰·사용 적립금을 복구하고 결제 주문의 판매 수량도 줄입니다. PG 응답이 불명확하면 `CANCEL_REQUESTED` 상태로 202 `CANCEL_PENDING_CONFIRMATION`을 주고 보정 작업이 확인합니다. 일부 취소는 지원하지 않습니다.
- **내 1:1 문의:** 고객은 `GET /api/v1/support/inquiries`(목록)와 `GET /api/v1/support/inquiries/{inquiryId}`(하나, #234)로 답변을 봅니다. 남의 문의나 비회원으로 접수한 문의는 404입니다.
- **1:1 문의 수정:** 보낸 항목만 바꿉니다. `answer`를 보내면 답변완료로 바꾸고 고객에게 알리며, 빈 문자열이면 답변을 지우고 접수 상태로 되돌립니다(상품 문의와 같습니다).

## 관리자 주문 취소 API

관리자는 `POST /api/v1/admin/orders/{orderId}/cancel`을 쓸 수 있습니다. JSON 본문에 200자 이하의 `reason`을 필수로 보냅니다.

- **결제 완료·상품 준비 중 주문:** 결제사를 통해 전액 환불합니다.
- **결제 대기 주문:** 만료 처리하고 잡아 둔 재고를 풉니다.
- **가상계좌 입금 대기 주문:** 만료되기 전에 결제사에서 취소하고 재고를 풉니다.
- **처리하지 않는 경우:** 배송 중이거나 배송 완료된 주문과 부분 환불은 이 API로 처리하지 않습니다. 반품(부분 환불)은 아래 "취소·반품·교환 신청"으로 합니다.

취소에 성공하면 관리자 주문 상세 응답에 `cancelReason`, `cancelledByMemberId`, `cancelledAt`이 들어갑니다.

주문 목록·상세 응답의 `cancellable`은 지금 취소할 수 있는지입니다(#231). 고객 응답은 결제 완료·상품 준비 중일 때, 관리자 응답은 위의 결제 대기·입금 대기까지 `true`입니다(`OrderStatus.CUSTOMER_CANCELLABLE`, `ADMIN_CANCELLABLE`). 화면은 이 값으로 취소 버튼을 보여 주고, 취소 규칙을 따로 두지 않습니다.

## 가상계좌 환불 계좌

입금까지 끝난 가상계좌 주문은 돈을 돌려받을 계좌가 있어야 토스페이먼츠에서 취소됩니다(#241). 결제 취소 API에 `refundReceiveAccount`로 함께 보냅니다.

- **언제:** 주문 상세의 `refundAccountRequired`가 true(가상계좌, 입금 완료)면 고객 취소(`POST /api/v1/orders/{orderNo}/cancel`)와 관리자 취소 본문에 `refundAccount`(`bankCode`, `accountNumber`, `holderName`)를 보냅니다. 없으면 400 `REFUND_ACCOUNT_REQUIRED`입니다. 카드 등 다른 결제 수단과 입금 전 가상계좌는 보내지 않습니다(보내도 쓰지 않음).
- **값:** `bankCode`는 `GET /api/v1/refund-banks`(로그인 없이)의 `code`입니다. 토스페이먼츠 은행 코드 표의 두 자리 코드(예: 신한 `88`, KB국민 `06`)이고 목록은 `RefundBank`에 있습니다. 목록에 없는 코드는 400 `INVALID_INPUT`입니다. `accountNumber`는 숫자 6~20자리(숫자 사이의 하이픈은 빼고 씀), `holderName`은 50자 이하입니다.
- **예금주 확인(계좌인증):** `TOSS_BANK_ACCOUNT_VERIFICATION_ENABLED=true`면 취소하기 전에 토스페이먼츠 계좌인증(`POST /v2/bank-accounts/verify-holder-name`)으로 계좌번호와 예금주가 맞는지 확인합니다. 다르면 400 `REFUND_ACCOUNT_HOLDER_MISMATCH`입니다. 화면에서 미리 확인하려면 `POST /api/v1/orders/{orderNo}/refund-account/verify`를 부르고 `{"valid": true}`를 받습니다.
  - 계좌인증은 결제와 따로 토스페이먼츠에 신청해야 하고 호출마다 비용이 듭니다. 결제와 같은 시크릿 키를 씁니다.
  - 끄면(기본) 확인 API는 503 `BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED`이고, 취소할 때 토스페이먼츠가 계좌를 확인합니다.
  - 은행 점검 시간(매일 23:30~00:30)에는 확인 API가 503 `BANK_ACCOUNT_VERIFICATION_UNAVAILABLE`일 수 있습니다. 취소는 막지 않습니다. 토스페이먼츠가 취소할 때 계좌번호·예금주를 다시 확인하므로, 계좌인증을 쓸 수 없으면 미리 확인하지 않고 취소를 요청합니다.
  - 남의 계좌 예금주를 알아보는 데 쓰지 못하게, 확인 API는 환불 계좌가 필요한 본인 주문에만 쓰고(아니면 400 `REFUND_ACCOUNT_NOT_REQUIRED`) IP별로 요청을 제한합니다.
- **토스페이먼츠가 거절하면:** 예금주가 다르면 400 `REFUND_ACCOUNT_HOLDER_MISMATCH`, 계좌번호·은행이 틀렸거나 입금할 수 없는 계좌면 400 `REFUND_ACCOUNT_INVALID`입니다. 주문은 취소 전 상태로 돌아가므로 계좌를 고쳐 다시 보냅니다. 환불은 취소 요청 2일 뒤에 들어갑니다(토스페이먼츠 기준).
- **보관:** 계좌번호·예금주는 주문 ID에 묶어 AES-256-GCM으로 암호화해 `order_refund_account`에 둡니다(키는 `JWT_SECRET`에서 뽑음). 결제사 응답이 없어 취소 보정 작업이 같은 요청을 다시 보낼 때만 쓰고, 취소가 끝나거나 되돌려지면 바로 지웁니다. 로그에는 남기지 않습니다.

## 결제 정보 보관

결제 기록은 법정 보관 기간(5년) 동안 남으므로 필요한 값만 저장합니다(#144).

- **PG 응답 원문:** 저장하지 않습니다. 카드 번호 일부·승인번호 같은 결제 수단 정보가 들어 있고, 화면과 정산에 쓰는 값은 따로 저장합니다. 결제 분쟁 때는 Toss 결제 조회 API(`paymentKey`)로 원문을 다시 받습니다. 예전에 저장한 `payment.pg_raw` 값은 남아 있습니다.
- **가상계좌:** 입금이 끝나거나 입금 기한이 지나면 계좌 번호는 끝 4자리만, 입금자명은 첫 글자만 남깁니다(예: `********5678`, `홍**`). 입금이 취소돼 다시 입금 대기가 되면 Toss가 알려 준 계좌 정보로 되살립니다.

## 고정 콘텐츠 API

지원하는 콘텐츠 코드는 `company`, `terms`, `privacy-policy`입니다. 고객은 `GET /api/v1/contents/{code}`로 읽습니다(예: `GET /api/v1/contents/company`). 관리자는 `GET /api/v1/admin/contents`와 `GET /api/v1/admin/contents/{code}`로 저장된 콘텐츠를 조회하고, `PUT /api/v1/admin/contents/{code}`에 `{ "title": "...", "body": "..." }`를 보내 만들거나 수정합니다. 본문은 일반 텍스트이고 HTML 태그는 거절합니다. 서버는 법적 문구를 미리 넣어 두지 않습니다. 이용약관·개인정보 처리방침은 아래 약관·정책 문서로 버전과 시행일을 붙여 관리하며, `terms`·`privacy-policy`는 이전 방식으로 남아 있습니다.

## 약관·정책 문서

- **종류:** `terms`(이용약관), `privacy`(개인정보 처리방침), `guide`(이용안내), `shipping`(배송 안내). 버전마다 한 행으로 저장해 이전 내용을 그대로 보관합니다.
- **고객(로그인 없이):** `GET /api/v1/legal-documents/{type}`은 시행일이 오늘이거나 지난 공개 버전 중 가장 최근 것입니다. `?version=2.0`을 붙이면 그 공개 버전(이전·시행 예정)을 줍니다. `GET /api/v1/legal-documents/{type}/versions`는 공개 버전 목록(시행 예정 포함, 본문 제외, `current`는 지금 시행 중인 버전)입니다. 없으면 404(`LEGAL_DOCUMENT_NOT_FOUND`)입니다.
- **관리자:** `PUT /api/v1/admin/legal-documents/{type}`에 `{version, title, body, effectiveAt(시행일, 예: 2026-11-01), published}`를 보냅니다. 같은 버전이 있으면 고치고 없으면 새로 만듭니다. 시행 중이거나 지난 공개 버전(`locked`)은 고칠 수 없어 409(`LEGAL_DOCUMENT_LOCKED`)이고, 바꾸려면 새 버전으로 등록합니다. `GET /api/v1/admin/legal-documents`는 종류별로 시행일이 가장 늦은 버전, `GET /api/v1/admin/legal-documents/{type}/versions`는 공개하지 않은 버전까지 모든 버전입니다.
- **운영:** 약관을 바꿀 때는 새 버전을 시행일과 함께 미리 공개해 두면 시행일에 자동으로 바뀌고, 그 전까지는 버전 목록에서 시행 예정으로 보입니다. 본문은 평문이고 HTML 태그는 거절합니다.

## 홈 편성과 사업자 정보

- **홈 편성:** 관리자는 `GET /api/v1/admin/home`으로 읽고 `PUT /api/v1/admin/home`으로 통째로 저장합니다. 히어로 슬라이드(5개까지), 프로모션 배너(6개까지), 배송·서비스 안내(8개까지), 베스트 상품 ID(100개까지)를 함께 보내야 하고, 빠진 목록은 지운다는 뜻으로 보지 않고 400으로 거절합니다. 배송·서비스 안내는 항목마다 `visible`(보내지 않으면 `true`)로 고객 홈에 보일지 정합니다. 하단 견적 문의 띠(`ctaBand`)는 견적 기능과 함께 빠졌고, 이전에 저장한 편성이나 이전 화면이 보내는 값은 무시합니다. 목록 항목의 `id`는 관리자 화면이 만들며 같은 목록 안에서 겹치면 400(`HOME_ITEM_ID_DUPLICATED`)입니다.
- **고객 홈:** `GET /api/v1/home`이 기존 `banners`·`newProducts`와 함께 `heroSlides`, `promoBanners`, `serviceBenefits`, `featuredProducts`를 줍니다. 저장한 적이 없으면 빈 목록입니다. 숨긴 배송·서비스 안내는 빠집니다. 베스트 상품은 관리자가 고른 순서대로 고객에게 보이는 상품(판매중·품절)만 주며, 숨기거나 삭제한 상품은 저장돼 있어도 빠집니다. 저장 즉시 상품 조회 캐시를 비웁니다.
- **프로모션 문구:** `promoBanners`는 화면 표시 순서대로 내려오며 `title`은 줄 순서대로 담은 문자열 배열, `description`은 줄바꿈을 포함한 단일 문자열입니다. JSON 예: `{"title":["현장을 위한","맞춤 안전 솔루션"],"description":"공간과 환경에 맞는\n최적의 솔루션을 제안합니다."}`. 기존 세 카드(`mock-promo-1` 설계도, `mock-promo-2` 콘크리트 공간, `mock-promo-3` 숲 이미지)의 제목·설명은 V50이 카드 ID로 찾아 복원합니다. V49가 설명을 깨진 값(`base64:type15:...`)으로 저장한 것도 V50이 바로잡습니다. 카드 ID, `imageUrl`, `tone`, `destination`, 카드 순서는 바꾸지 않습니다. 전체 응답 예시는 OpenAPI의 `GET /api/v1/home` 응답에 있습니다.
- **입력 제한:** 이미지는 업로드 API가 돌려준 주소나 웹이 함께 배포하는 정적 이미지(`/assets/...`)만 받고, 외부 주소는 400(`INVALID_HOME_IMAGE_URL`)입니다. 이동 경로(`destination`, `secondaryCta.destination`)는 `/`로 시작하는 사이트 안 경로나 `https://` 주소만 받습니다. `javascript:`, `http://…`, `//…`, 호스트 앞에 계정 정보를 붙인 주소(`https://shop.example@evil.example`)는 400입니다. 히어로의 상단 문구(`eyebrow`)는 필수입니다. 홈 편성의 업로드 이미지는 참조 없는 이미지 정리가 지우지 않습니다.
- **사업자 정보:** 푸터의 사업자·고객센터 정보는 누구나 `GET /api/v1/company`로 읽고, 저장하기 전에는 404(`CONTENT_NOT_FOUND`)입니다. 관리자는 `GET`·`PUT /api/v1/admin/company`로 읽고 통째로 저장합니다(저장 전 `GET`은 `data: null`). 상호, 대표자, 사업자등록번호(`000-00-00000`), 주소, 이메일, 고객센터 번호·운영 시간은 필수입니다. 통신판매업 신고번호와 개인정보 보호책임자는 비워 둘 수 있지만 전자상거래법상 사이트에 표시해야 하는 항목이므로 운영 전에 채웁니다.
- **팝업:** 웹 홈은 로그인 없이 `GET /api/v1/popups`로 노출 중인 팝업(`id`, `title`, `imageUrl`, `body`, `displayMode`)을 정렬 순서대로 받습니다. 정렬 순서가 같으면 최근 등록한 팝업이 앞이고, 사진이 없으면 `imageUrl`은 null입니다. 관리자는 `GET`·`POST /api/v1/admin/popups`, `PUT`·`DELETE /api/v1/admin/popups/{popupId}`로 숨긴 팝업까지 관리합니다(`visible`, `sortOrder`). 표시 방식 `displayMode`(#313)가 `IMAGE_ONLY`면 사진만 보이고 `imageUrl`이 필수입니다. 제목·내용은 화면에 그리지 않지만 지우지 않고 보관하며, 빈 문자열을 보낸 때만 지웁니다. `IMAGE_WITH_TEXT`면 제목(100자)과 내용(2,000자)을 함께 보이고, 사진이 없으면 둘 다 필수입니다. 표시 방식을 보내지 않으면 등록은 내용에 맞게 정하고(사진만 있으면 `IMAGE_ONLY`) 수정은 지금 값을 유지합니다. 사진은 홈 편성 이미지처럼 업로드 API가 돌려준 주소나 `/assets/...`만 받고, 외부 주소와 `data:` URL은 400(`INVALID_HOME_IMAGE_URL`)입니다. 사진 파일은 업로드 API로 먼저 올리고 받은 주소를 보냅니다. 바꾸면 조회 캐시를 비우고, 팝업 사진은 참조 없는 이미지 정리가 지우지 않습니다.
- **저장 방식:** 둘 다 `site_setting` 표에 화면 단위 JSON 문서로 저장합니다(`home-layout`, `company-info`).

## 이미지 저장소

업로드 파일은 기본적으로 로컬 디스크에 저장합니다(`UPLOAD_STORAGE=local`).

S3를 쓰려면 `UPLOAD_STORAGE=s3`, `AWS_REGION`, `UPLOAD_S3_BUCKET`, `UPLOAD_CDN_BASE_URL`, `UPLOAD_S3_ACCESS_KEY`, `UPLOAD_S3_SECRET_KEY`를 설정합니다. 키는 버킷의 `products/` 경로만 쓸 수 있는 전용 IAM 사용자의 것이며, 키가 없으면 앱이 시작되지 않습니다. 서버 환경변수나 시크릿으로 넘기고 커밋하는 파일에는 넣지 않습니다.

- **저장 방식:** S3에 올린 파일은 `products/YYYY/MM/{UUID}.{extension}` 경로에, 파일 내용으로 판별한 이미지 MIME 타입과 1년 불변 캐시 헤더를 붙여 저장합니다. 클라이언트에는 CDN 주소를 돌려줍니다.
- **상품·배너 이미지:** 주소가 아니라 파일로 받습니다(#285). 상품 등록·수정 JSON에 `imageUrl`·`images`를 넣으면 400(`INVALID_INPUT`)입니다(#305).
- **직접 업로드:** S3에서는 관리자가 직접 올릴 수도 있습니다. `POST /api/v1/uploads/presigned-url`은 Presigned PUT URL과 함께 보낼 헤더를 돌려주고, `POST /api/v1/uploads/complete`는 올린 파일을 다시 검사(이미지 디코딩, 5 MiB)한 뒤 CDN 주소를 돌려줍니다.
- **서버 업로드 계약:** `POST /api/v1/uploads`도 관리자 Bearer 인증이 필요합니다. JPEG·PNG·GIF·WEBP만 받고 파일은 5 MiB(5,242,880바이트)까지입니다. 브라우저 MIME과 파일명·확장자는 저장에 사용하지 않고 실제 이미지 형식과 크기를 확인한 뒤 디코딩합니다. 서버가 UUID 이름과 확장자를 정합니다. `/files/{UUID}.{ext}` 주소는 공개 읽기이므로 개인 사진을 올리지 않습니다.
- **정리 작업:** 매일 한 번(`UPLOAD_CLEANUP_CRON`, 기본 04:30) 올린 지 24시간이 지났고 어떤 상품이나 배너도 쓰지 않는 이미지를 지웁니다.
- **인프라:** 버킷, CloudFront OAC, 업로드 IAM 사용자와 정책, 버전 관리는 `terraform/modules/photo-storage/s3.tf`에 정의되어 있습니다. `scripts/migrate-local-uploads-to-s3.sh`는 기존 로컬 파일을 복사합니다(`docs/deployment-aws.md` 참고).

## 관리자 회원 역할 API

`PATCH /api/v1/admin/users/{userId}/role`은 `{"role":"USER"}` 또는 `{"role":"ADMIN"}`을 받으며 `SUPER_ADMIN`만 호출할 수 있습니다. 자기 자신의 역할, 다른 `SUPER_ADMIN`의 역할, 탈퇴한 계정은 바꿀 수 없습니다. 정지된 계정에는 `ADMIN`을 줄 수 없습니다. 모든 `SUPER_ADMIN` 역할 변경이 금지되어 마지막 최고 관리자도 보호됩니다. 역할을 바꾸면 그 회원의 Refresh 토큰을 모두 지우고 이미 발급된 Access 토큰도 바로 무효로 만들며 변경과 권한 부족(403)은 actor·target·시각·결과를 감사 기록에 남깁니다. 설정에 지정한 부트스트랩 관리자는 `SUPER_ADMIN`으로 만들어지고, 이미 `ADMIN`이면 `SUPER_ADMIN`으로 승격됩니다. 같은 이메일의 기존 일반 회원은 승격되지 않습니다.

## 요청 추적과 지표

모든 응답에 `X-Request-Id`가 들어갑니다. 요청에 안전한 값(영문·숫자·점·밑줄·하이픈으로 된 1~64자)이 있으면 그대로 돌려주고, 그렇지 않으면 서버가 UUID를 만듭니다. 같은 값이 애플리케이션 로그에도 남습니다. 요청이 시작한 백그라운드 작업(메일, 알림톡)도 그 요청의 ID를 남기고, 정기 작업은 실행마다 만든 ID(`<작업 이름>-<UUID>`)를 같은 자리에 남깁니다.

`LOG_FORMAT`에 `ecs`, `logstash`, `gelf` 중 하나를 넣으면 로그 수집 도구가 읽을 한 줄 JSON으로 남깁니다. 비워 두면 텍스트 패턴으로 남습니다. 이메일, 연락처, 토큰은 로그에 남기지 않습니다. DB 제약 위반은 예외 종류와 제약 이름만 남기고, 겹친 값이 그대로 들어 있는 Hibernate의 SQL 오류 로그(`org.hibernate.orm.jdbc.error`)는 끕니다. 재고·금액 같은 CHECK 제약 위반은 코드 실수이므로 ERROR로 남깁니다. 메일 서버 설정이 없을 때도 받는 사람과 메일 본문(인증번호)은 남기지 않습니다.

Actuator는 `health`와 `metrics`를 켜 둡니다. 헬스 프로브만 공개이고 나머지 Actuator 경로는 관리자 토큰이 있어야 합니다.

사람이 확인해야 하는 상황(PG 금액 불일치, 자동 환불 실패, 주문 상태와 맞지 않는 입금, 멈춘 취소 복구, 모든 시도가 실패한 알림)은 `[수동 확인 필요: reason]`으로 로그에 남고 `manual.check.required{reason}`로 집계합니다.

정기 작업은 `ScheduledJobRunner`로 실행합니다. 데이터베이스 임대(lease)를 잡아 인스턴스 하나만 각 작업을 실행하게 하고, `scheduled.job.failures{job}`(작업 예외와 항목별 실패)와 `scheduled.job.lock.lost{job}`(작업이 끝나기 전에 임대가 만료됨)를 집계합니다. PG 호출 결과는 `pg.requests{outcome=success|rejected|unavailable}`로 집계합니다.

### 담당자 알림

`ALERT_EMAILS`(쉼표로 구분)의 주소로 아래 상황을 메일로 알립니다. `MAIL_HOST`로 메일 서버도 설정해야 실제로 보내고, `ALERT_EMAILS`가 비어 있으면 로그와 지표로만 남습니다. 지표 수집 도구 없이 앱이 직접 판단해 보내는 방식입니다.

| 상황 | 기준 | 다시 알리는 간격 |
|---|---|---|
| 수동 확인 필요 | 발생할 때마다 | 같은 내용은 6시간 |
| 정기 작업 실패, 잠금 상실 | 발생할 때마다 | 작업별 1시간 |
| 5xx 응답 | 5분 동안 20건 이상 요청 중 5% 이상 | 1시간 |
| DB 커넥션 대기 | 5분 동안 획득 시간 초과가 있거나 평균 대기 1초 이상 | 1시간 |
| PG 호출 실패 | 5분 동안 5건 이상 호출 중 20% 이상 | 1시간 |

- 1분마다 쌓인 내용을 메일 한 통으로 묶어 보냅니다. 메일 서버 장애로 아무도 받지 못하면 다음 차례에 다시 보내고, `operator.alert.delivery.failures`로 집계합니다.
- 수치와 쌓인 알림은 서버별 메모리에 있으므로 서버가 여러 대면 서버마다 따로 보냅니다. 서버가 멈추면 알림도 멈추므로, 서버 생존은 로드밸런서 헬스 체크 등 바깥에서 확인해야 합니다.

## 회원 탈퇴와 정지

`DELETE /api/v1/me`에는 `{"password":"..."}`가 필요합니다(카카오·구글로만 가입해 비밀번호가 없는 계정은 보내지 않습니다). 결제 대기, 결제 처리 중, 입금 대기, 결제 완료, 상품 준비 중, 배송 중, 취소 요청(환불 미확정) 상태의 주문이 있으면 탈퇴할 수 없습니다(`OrderStatus.IN_PROGRESS`). 탈퇴에 성공하면 계정은 `WITHDRAWN`이 되고, 로그인 정보와 프로필 식별 정보는 익명화되며, Refresh 토큰과 장바구니 상품, 저장한 배송지가 지워집니다. 지난 주문은 남습니다.

탈퇴 화면은 먼저 `GET /api/v1/me/withdrawal-check`로 탈퇴할 수 있는지(`withdrawable`), 막는 주문 수(`activeOrderCount`), 비밀번호를 물어야 하는지(`passwordRequired`)를 확인합니다. 탈퇴 요청에는 사유 `reason`(화면의 선택지 문구, 50자)과 `reasonDetail`(500자)을 함께 보낼 수 있고(선택), 관리자 회원 상세에 `withdrawalReason`·`withdrawalReasonDetail`로 남습니다(#234).

이메일(아이디) 찾기는 `POST /api/v1/auth/find-email`(`name`, `phone`)입니다. 이름과 휴대폰 번호가 맞는 회원이 있으면 가입한 휴대폰 번호로 이메일을 알림톡(`ALIMTALK_FIND_EMAIL_TEMPLATE`, 변수 `#{이름}`·`#{이메일}`)으로 보냅니다. 계정이 있는지 드러내지 않도록 응답은 늘 같고, 같은 번호로는 하루 3통까지, 요청은 IP별로 제한합니다. 관리자 계정은 찾지 않습니다(#234). 같은 이유로 이메일 중복 확인 API는 두지 않습니다. 가입 요청이 `409 EMAIL_ALREADY_EXISTS`면 그때 안내합니다.

관리자는 `PATCH /api/v1/admin/users/{userId}/status`로 다른 계정을 정지하거나 다시 활성화할 수 있습니다. 정지하려면 사유가 필요하고, 정지하면 Refresh 토큰이 폐기됩니다. 회원 목록 `GET /api/v1/admin/users`는 `?status=ACTIVE|SUSPENDED|WITHDRAWN`으로 상태별로 보고(탈퇴 회원 탭은 `WITHDRAWN`), 목록에 탈퇴 시각(`withdrawnAt`)이 있습니다(#231). `?keyword=`는 이메일·이름에 들어간 글자나 정확히 일치하는 회원 ID로 찾습니다(#313).

## 회원 배송지

마이페이지와 주문서에서 쓰는 배송지 주소록입니다. 로그인한 회원 본인의 배송지만 다룹니다.

- **API:** `GET`·`POST /api/v1/me/addresses`, `PUT`·`DELETE /api/v1/me/addresses/{addressId}`. 목록은 기본 배송지가 맨 앞이고, 나머지는 최근에 고친 순서입니다.
- **필드:** `label`(배송지 이름)과 `recipient`, `recipientPhone`, `zipCode`, `address`, `addressDetail`입니다. 주문 요청의 배송지(`delivery`)와 이름이 같아, 고른 배송지를 주문서에 그대로 넣을 수 있습니다.
- **기본 배송지:** 처음 등록한 배송지와 `isDefault: true`로 저장한 배송지가 기본이 되고, 회원마다 하나만 남습니다. 기본 배송지를 지우면 최근에 고친 배송지가 기본이 됩니다.
- **제한:** 회원마다 10개까지 저장합니다(`400 ADDRESS_LIMIT_EXCEEDED`). 남의 배송지는 없는 배송지와 똑같이 `404 ADDRESS_NOT_FOUND`입니다.
- 주문은 배송지를 따로 복사해 두므로, 주소록을 고치거나 지워도 지난 주문은 그대로입니다.

## 찜

- **API(회원):** 목록 `GET /api/v1/me/wishlist`(최근에 찜한 상품부터, `page`·`size`), 찜한 상품 ID 전체 `GET /api/v1/me/wishlist/product-ids`(하트 표시용), 등록 `PUT /api/v1/me/wishlist/{productId}`, 해제 `DELETE /api/v1/me/wishlist/{productId}`.
- **규칙:** 등록·해제는 여러 번 보내도 결과가 같습니다(200). 회원당 1,000개(넘으면 400 `WISHLIST_LIMIT_EXCEEDED`). 숨김·삭제된 상품은 새로 찜할 수 없고(404 `PRODUCT_NOT_FOUND`) 목록에서 빠지며, 품절 상품은 목록에 남습니다(`soldOut`). 탈퇴하면 모두 지웁니다.

## 알림함과 앱 푸시

- **알림함(회원):** 목록 `GET /api/v1/me/notifications`(최근 알림부터), 안 읽은 수 `GET /api/v1/me/notifications/unread-count`, 읽음 `PATCH /api/v1/me/notifications/{notificationId}/read`, 모두 읽음 `PATCH /api/v1/me/notifications/read-all`.
- **남기는 알림:** 주문 발송·배송 완료, 취소·반품·교환 완료·거절, 회원의 1:1 문의 답변. 상태 이력을 남길 때(`StatusHistoryService.record`) 함께 남깁니다. 고객이 쓴 문의 제목·내용은 넣지 않습니다. 90일(`NOTIFICATION_RETENTION_DAYS`)이 지나면 지웁니다.
- **앱 푸시:** 앱이 `PUT /api/v1/me/push-tokens`(`deviceId`, `platform`, FCM `token`)로 기기를 등록하면, 알림을 남긴 트랜잭션이 커밋된 뒤 FCM HTTP v1으로 그 회원의 기기에 보냅니다. 로그아웃 전에 `DELETE /api/v1/me/push-tokens/{deviceId}`로 해제합니다. 실패한 푸시는 다시 보내지 않고(알림함에는 남음), 지워진 앱의 토큰과 270일 동안 다시 등록하지 않은 기기는 지웁니다.
- **수신 설정:** `GET/PUT /api/v1/me/notification-settings`(`orderShipping`, `claim`, `inquiryAnswer`, `marketingPush`). 앱 푸시에만 적용되고 알림함에는 늘 남깁니다. 광고성 푸시는 마케팅 정보 수신 동의가 있어야 켤 수 있습니다(400 `MARKETING_CONSENT_REQUIRED`).
- **설정:** `FCM_SERVICE_ACCOUNT_BASE64`에 Firebase 서비스 계정 키 JSON을 base64로 넣습니다(`base64 -w0 key.json`). 비어 있으면 푸시를 보내지 않습니다. iOS는 Firebase 콘솔에 APNs 키를 등록해야 받습니다.

## 상품 상세 정보

고객은 `GET /api/v1/products/{productId}`로 상품 하나를, `GET /api/v1/products/details?ids=1,2,3`으로 여러 개(최대 50개)를 한 번에 받습니다. 여러 개 조회는 비회원 장바구니 복원용이고, 보이는 상품만 요청 순서대로 한 번씩 주며 없거나 숨긴 상품은 빠집니다(#300).

관리자 상품 등록(`POST /api/v1/admin/products`)·수정(`PATCH /api/v1/admin/products/{productId}`)에 상세 화면 정보를 함께 보냅니다. 수정은 보낸 항목만 바꾸고, 글은 빈 문자열을 보내면 지웁니다.

- **갤러리(`images`):** multipart/form-data로 `request`(상품 정보 JSON)와 `images`(파일 10장까지, 한 장 5 MiB)를 보냅니다(#285). 보낸 파일로 통째로 바꾸고 첫 장이 대표 이미지(`imageUrl`)가 되며, 보내지 않으면 그대로 둡니다. 참조 없는 이미지 정리는 갤러리 이미지를 지우지 않습니다.
- **사양 표(`specifications`):** `[{label, value}]` 20줄까지, 보낸 목록으로 통째로 바꿉니다. 제조사·재질·크기·중량 같은 항목도 사양 행으로 보냅니다.
- **글:** `modelName`(모델명), `summary`(한 줄 요약), `countryOfOrigin`(원산지), `shippingEstimate`(배송 예정 안내)
- **설명 서식(`descriptionFormat`):** `PLAIN`(기본) 또는 `RICH_V1`(굵게·기울임·밑줄·http(s) 링크·목록만 쓰는 제한된 서식). 화면은 어느 쪽이든 HTML로 해석하지 않고 그립니다.
- **SKU 가격·재고:** 상품 상세 `skus[].price`는 기본가에 더하는 금액이 아니라 옵션 한 개의 최종 판매 단가입니다. 주문 금액은 고른 SKU 가격으로 계산합니다. 목록·상세의 `price`, 가격대 필터, 가격순 정렬, 할인 판정은 판매 중 SKU 중 가장 낮은 가격을 쓰고, SKU가 없는 상품만 `basePrice`를 씁니다(#305). SKU별 재고만으로 `skus[].soldOut`을 정하고, 고객 응답에는 판매 중 SKU만 포함됩니다. 상품 `soldOut`은 관리자가 품절로 지정했거나 판매 중 SKU가 모두 품절일 때 true입니다. 주문 시 재고를 예약하고 만료·취소 때 복구합니다.
- **옵션 사진:** `skus[].imageUrl`(#313)은 `POST /api/v1/uploads`가 돌려준 주소만 받습니다(다른 주소는 400 `INVALID_IMAGE_URL`). `PATCH …/skus/{skuId}`에서 빼면 그대로 두고 null을 보내면 지웁니다. 참조 없는 이미지 정리는 판매를 멈춘 옵션의 사진도 지우지 않습니다.
- **금액 공개:** 관리자 상품 등록·수정에서 `priceVisible`을 빼면 공개(true)로 저장합니다(#313). 숨기려면 저장할 때마다 false를 보냅니다.
- **배송 안내:** `shippingEstimate`는 상품별 예정 안내 문구입니다. 배송비와 배송 방식은 `GET /api/v1/shipping-policy`가 기준이며 상품별 구매 안내·배송비·배송 방식 필드는 없습니다.
- **상품 코드(`productCode`):** 관리용 코드로, 영문·숫자로 시작하고 영문·숫자·`-`·`_` 50자 이내입니다. 다른 상품과 겹치면 409(`PRODUCT_CODE_DUPLICATED`)이고, 관리자 응답에만 실립니다.
- 고객 상품 상세(`GET /api/v1/products/{productId}`)는 상품 코드를 뺀 위 정보를 줍니다. 배송 정책 본문은 약관·정책 문서의 `shipping`을 씁니다.

## 발주처

- **관리자:** `GET`·`POST /api/v1/admin/suppliers`, `PUT`·`DELETE /api/v1/admin/suppliers/{supplierId}`. 발주처는 상품을 받아 오는 거래처입니다. 회사명, 담당자 이름·연락처·이메일, 주문 수신 방식(`EMAIL`·`FAX`)과 그 주소·번호, 주소, 메모를 가집니다.
- **주소:** `postalCode`(숫자 5자리)·`address1`·`address2`로 나눠 저장합니다(#313, 선택). 보내지 않은 칸은 그대로 두고 빈 문자열은 지웁니다. 한 줄 `address`는 호환용이며, 따로 저장하지 않았으면 기본 주소와 상세 주소를 이어 줍니다. 나눠 적지 않은 기존 발주처의 `address`는 짐작해 나누지 않고 그대로 둡니다.
- **수신 방식:** `EMAIL`이면 `orderEmail`, `FAX`면 `orderFax`가 필요합니다(없으면 400 `SUPPLIER_ORDER_CONTACT_REQUIRED`). 수신 방식에 맞지 않는 쪽 값은 저장하지 않습니다.
- **상품 연결:** 관리자 상품 등록·수정에 `supplierId`를 보냅니다. 없는 발주처는 404(`SUPPLIER_NOT_FOUND`)이고, 관리자 상품 응답에만 `supplierId`가 있습니다. 상품(삭제 처리된 상품 포함)에 연결된 발주처는 지울 수 없습니다(409 `SUPPLIER_IN_USE`).
- **발주 관리:** `GET /api/v1/admin/purchase-orders`가 결제가 끝난 주문의 품목을 발주처별로 묶어 줍니다. `supplierId`, `purchaseStage`, `orderStatus`, `orderedFrom`·`orderedTo`(한국 날짜, 양 끝 포함), `keyword`(주문번호·상품명·옵션명)로 좁힐 수 있고 조건은 모두 맞아야 합니다(#313). 수집 창은 조건과 상관없이 발주처의 모든 수집 대상으로 계산합니다. 발주를 보낸 라인은 `POST /api/v1/admin/purchase-orders/mark-sent`로 기록합니다.
- **자동 발주(#314):** 모든 발주처가 대상이고 `autoOrderEnabled`는 늘 true입니다(다른 값을 보내도 바뀌지 않습니다). 가장 오래된 미발주 라인의 주문 시각 + `orderDeadlineDays`가 지나면 서버가 5분 안에 그때까지 모인 라인을 발주처별 한 건으로 묶어 `orderChannel`에 따라 이메일이나 팩스로 보냅니다. 발주서에는 상품명·옵션명·수량·주문번호만 있고 주문자와 받는 사람의 정보는 넣지 않습니다.
  - **보낸 라인만 `sentAt`을 기록합니다.** 보내기 직전에 주문을 잠그고 다시 확인해, 취소를 신청했거나 취소된 주문과 발주처가 바뀐 상품은 뺍니다. 발주처를 정하지 않은 라인은 보내지 않고 `supplierId`가 null인 묶음에 따로 보입니다.
  - **결과 확인:** 라인의 `deliveryStatus`(`sending`·`sent`·`failed`·`unknown`), `failureReason`, `attemptCount`, `lastAttemptedAt`, `deliveryNumber`. 실패하면 담당자 알림도 갑니다.
  - **다시 보내기:** 서버가 거절한 전송(`SEND_REJECTED`)은 10분 간격으로 모두 3번까지 스스로 다시 보냅니다. 메일·팩스 설정이나 받을 주소가 없어 못 보낸 라인은 횟수에 세지 않고, 채우면 다음 차례에 보냅니다. 갔는지 알 수 없는 전송(`unknown`, 본문을 보낸 뒤 응답이 끊긴 경우)은 두 번 갈 수 있어 스스로 다시 보내지 않습니다.
  - **재전송:** `POST /api/v1/admin/purchase-orders/resend`(`supplierId`, `lineKeys`). 보내지 못한 라인만 보냅니다. `unknown` 라인은 발주처에 받지 못했다고 확인한 뒤 `confirmedNotReceived: true`로 보냅니다.
  - **설정:** `PURCHASE_ORDER_AUTO_SEND_ENABLED`(기본 true). false면 자동으로 보내지 않고 모아 두며, 다시 켜면 그동안 모인 라인을 보냅니다. 이메일은 `MAIL_HOST` 메일 서버로 보냅니다. **팩스는 업체를 정하지 않아 아직 보내지 못하고** `FAX_NOT_CONFIGURED`로 남습니다.
  - **되돌리기:** 이전 서버는 `purchase_order_delivery`를 쓰지 않으므로 그대로 되돌릴 수 있습니다. 꺼져 있던 발주처의 ID는 `supplier_auto_order_backup`에 있습니다.
- **개인정보:** 담당자 연락처가 보이는 목록 조회는 감사 로그에 남깁니다(`ApiPolicy.AUDITED_READS`).

## 상품 문의

상품 상세의 상품 문의(Q&A)입니다. 누구나 목록을 보고, 회원만 문의를 남깁니다.

- **고객:** `GET /api/v1/products/{productId}/questions`(최근 순, `size`는 50까지), `POST /api/v1/products/{productId}/questions`(`title`, `content`, `isPrivate`). 고객에게 보이는 상품에만 남길 수 있고, 작성은 IP별 요청 제한을 받습니다.
- **가리기:** 작성자 이름은 첫 글자와 마지막 글자만 남깁니다(`홍*동`). 비밀 문의는 작성자 본인이 아니면 제목을 "비밀 문의입니다."로 바꾸고 내용과 답변을 비웁니다. 탈퇴한 회원은 "탈퇴한 회원"으로 보입니다.
- **삭제:** 작성자는 답변이 달리기 전에 `DELETE /api/v1/products/{productId}/questions/{questionId}`로 지웁니다. 답변이 달렸으면 `409 PRODUCT_QUESTION_ANSWERED`, 남의 문의면 404입니다(#234).
- **관리자:** `GET /api/v1/admin/product-questions`(`status`=`WAITING`·`ANSWERED`, `productId`), `GET`·`PATCH /api/v1/admin/product-questions/{questionId}`(`answer`, `adminMemo`). 답변을 남기면 답변 완료, 빈 답변이면 답변 대기로 돌아갑니다. 관리자 메모는 고객에게 보이지 않습니다. 비밀 문의와 작성자 이름이 보이므로 조회도 감사 로그에 남깁니다.

## 상품 리뷰

배송이 끝난 주문의 상품마다(주문 품목 하나에) 회원이 리뷰를 하나씩 씁니다. 누구나 목록과 요약을 봅니다.

- **고객:**
  - `GET /api/v1/products/{productId}/reviews`(`sort`=`latest`(기본)·`rating_high`·`rating_low`, `size`는 50까지), `GET /api/v1/products/{productId}/reviews/summary`(평균 별점, 별점별 수)
  - `GET /api/v1/me/reviewable-items`: 리뷰를 쓸 수 있는 내 주문 상품(배송 완료, 취소·반품 안 됨, 아직 리뷰 없음)
  - `POST /api/v1/products/{productId}/reviews`(`orderItemId`, `rating` 1~5, `content`). 남의 품목·다른 상품의 품목·배송 전 품목은 `400 REVIEW_NOT_ALLOWED`, 이미 썼으면 `409 REVIEW_ALREADY_WRITTEN`입니다.
  - 작성자 이름은 가리고(`홍*동`), 주문할 때 고른 옵션 이름을 함께 보여 줍니다. 사진 리뷰는 아직 받지 않습니다(`photoReviewCount`는 0).
  - `PATCH`·`DELETE /api/v1/products/{productId}/reviews/{reviewId}`: 내 리뷰 수정(`rating`, `content`, 보낸 항목만)·삭제(#234). 상품의 리뷰 수·별점 합계도 함께 바꾸고, 지우면 그 주문 상품의 리뷰를 다시 쓸 수 있습니다. 관리자 답글은 그대로 둡니다. 남의 리뷰면 404입니다.
- **상품 평점:** 상품 목록·상세에 `rating`(소수 첫째 자리, 리뷰가 없으면 null)과 `reviewCount`가 있습니다. 상품에 보이는 리뷰 수와 별점 합계를 저장해 두고, 리뷰를 쓰거나 숨기거나 다시 보일 때 한 쿼리로 바꿉니다.
- **관리자:** `GET /api/v1/admin/reviews`(`productId`, `visible`, `rating`), `PATCH /api/v1/admin/reviews/{reviewId}`(`visible`, `adminReply`, `adminMemo`). 숨기면 목록과 평점에서 빠집니다. 답변은 고객에게 보이고 메모는 보이지 않습니다. 목록은 작성자 이름이 보여 감사 로그에 남깁니다.

## 브랜드

브랜드 목록·상세 페이지의 브랜드 소개입니다. 상품과는 이름으로 이어집니다: 상품의 `brand` 값이 브랜드 `name`과 같으면 그 브랜드의 상품이고, 브랜드 상품 목록은 `GET /api/v1/products?brand={name}`으로 봅니다.

- **고객(로그인 없이):** `GET /api/v1/brands`(보이는 브랜드, 정렬 순서·이름 순, 고객에게 보이는 상품 수 `productCount`), `GET /api/v1/brands/{brandId}`(로고·대표 이미지·주력 분야·원산지·인증·브랜드 스토리), `GET /api/v1/brands/featured`(대표 브랜드, 없으면 `data`가 `null`)
- **관리자:** `GET`·`POST /api/v1/admin/brands`, `PUT`·`DELETE /api/v1/admin/brands/{brandId}`. 이름이 같은 브랜드는 `409 BRAND_NAME_DUPLICATED`입니다. 이름을 바꾸면 이전 이름을 쓰던 상품의 브랜드도 함께 바꿉니다. 브랜드를 지워도 상품의 브랜드 값은 그대로입니다.
- **이미지:** 로고·대표 이미지는 업로드 API가 돌려준 주소만 받고, 참조 없는 이미지 정리가 지우지 않도록 알립니다(`ImageReferences`). 관리자가 입력한 글은 화면에서 텍스트로만 그립니다.
- 대표 브랜드(`featured`)가 여럿이면 정렬 순서가 앞선 하나를 씁니다.
- **대표 색상·이미지 표시 방식:** 관리자 등록·수정에 `accentColor`(`#RRGGBB`), `logoSettings`·`coverSettings`(`fit`: `contain`·`cover`, `width`, `height`)를 보냅니다. 로고는 너비 24~320px·높이 24~160px, 커버는 너비 24~1600px·높이 24~960px이고, 벗어나면 400입니다. 보내지 않으면 기본값(`#2F6F62`, 로고 `contain`·240·96, 커버 `cover`·1200·704)이고 이전에 등록한 브랜드도 기본값입니다. 고객 목록에는 `accentColor`·`logoSettings`, 상세에는 `coverSettings`까지 나갑니다.

## 연관·추천 상품과 추천 검색어

- **연관 상품:** `GET /api/v1/products/{productId}/related?limit=`는 상품 상세의 "함께 구매하면 좋은 제품"입니다. 기준 상품과 같은 최상위 카테고리(하위 카테고리 포함)의 상품을 추천순으로 고르고, 모자라면 전체 상품을 추천순으로 채웁니다. 기준 상품은 빠지며, 고객에게 보이지 않는 기준 상품이면 404입니다.
- **추천 상품:** `GET /api/v1/products/recommended?limit=`는 검색 결과가 없을 때의 추천 상품입니다.
- **추천순:** 고객에게 보이는 상품(판매중·품절)을 관리자가 정한 추천 점수(`recommendScore`)가 높은 순, 같으면 최근 등록순으로 놓습니다. 상품 목록의 추천순과 같습니다.
- **개수:** `limit`은 기본 10, 1~20이고 벗어나면 400입니다. 두 API 모두 상품 조회 캐시를 씁니다.
- **추천 검색어:** 누구나 `GET /api/v1/search/recommended-keywords`로 읽습니다(정하지 않았으면 빈 배열). 관리자는 `GET`·`PUT /api/v1/admin/search/recommended-keywords`에 `{"keywords": [...]}`를 보내 통째로 바꿉니다. 10개까지, 한 개 30자까지이며, 앞뒤 공백을 지우고 겹치면 처음 것만 남깁니다.

## 베스트·오늘의 상품

- **지정:** 관리자 상품 등록·수정(`POST`·`PATCH /api/v1/admin/products`)에 `featured`(베스트)·`todayDeal`(오늘의 상품)을 보냅니다. 등록할 때 없으면 `false`, 수정할 때 생략하면 그대로입니다.
- **목록:** 고객 상품 목록에 `?collection=featured`(베스트) 또는 `?collection=today`(오늘의 상품)를 붙이면 지정한 상품 가운데 고객에게 보이는 상품(판매중·품절)만 나옵니다. 카테고리·검색어·정렬·페이지와 함께 쓸 수 있고, 그 밖의 값은 400입니다.
- **할인 상품:** `?collection=discounted`는 고객에게 보이는 상품 중 금액을 보여 주고 정가(`listPrice`)가 판매가보다 높은 상품만 줍니다. 금액 미표시 상품은 할인 여부로 숨긴 가격을 짐작할 수 없게 뺍니다. 다른 조건과 함께 쓸 수 있습니다.
- **응답:** 고객·관리자 상품 응답(목록·상세)에 `featured`·`todayDeal`이 있습니다.
- **홈과의 관계(#219):** 상품의 베스트 지정(`featured`)과 홈 편성의 베스트 목록(`featuredProductIds`)은 같은 목록입니다. 홈 편성을 저장하면 목록에 있는 상품만 베스트로 지정되고, 상품 등록·수정에서 `featured`를 켜면 홈 베스트 목록 끝에 들어가며 끄면 빠집니다. 상품을 지우면 홈 베스트 목록에서도 빠집니다. 홈 베스트 목록은 100개까지이고, 꽉 찬 상태에서 상품의 베스트를 켜면 409(`HOME_FEATURED_PRODUCTS_FULL`)입니다. 홈의 베스트 영역은 홈 편성의 순서를 쓰고, 베스트 목록 화면(`?collection=featured`)은 요청한 정렬을 씁니다.

## 공지·FAQ

- **공지:** 고객은 `GET /api/v1/notices`(공개 공지), 관리자는 `GET`·`POST /api/v1/admin/notices`, `PATCH`·`DELETE /api/v1/admin/notices/{noticeId}`를 씁니다. 고정 공지(`pinned`)가 먼저, 그다음 정렬 순서(`sortOrder`, 작을수록 앞, 0~9999, 없으면 0), 같으면 최신순입니다(#220).
- **공지 예약 게시:** 등록·수정 때 `publishedAt`(시간대를 포함한 ISO 8601)을 보내면 그 시각부터 고객 목록·상세에 보입니다(그 전에는 목록에서 빠지고 상세는 404). 보내지 않으면 등록하자마자 게시합니다. 고객 응답의 `publishedAt`은 게시일(예약하지 않았으면 등록 시각)이고, 목록은 이 시각 기준 최신순입니다. 관리자 응답에는 게시 상태 `status`(`PUBLISHED`, `SCHEDULED`, `HIDDEN`)가 있고, 관리자 목록은 `?status=`로 나눠 봅니다. 예약을 풀고 바로 게시하려면 지금이나 지난 시각을 보냅니다(#231).
- **FAQ:** 고객 `GET /api/v1/faqs`는 노출하는 FAQ(`visible`)만 정렬 순서대로 줍니다. 관리자는 `GET /api/v1/admin/faqs`로 숨긴 FAQ까지 보고, `POST`·`PATCH`·`DELETE`로 관리합니다. `visible`은 등록할 때 없으면 노출이고, 수정할 때 생략하면 그대로입니다(#220).

## 1:1 문의

- **회원:** 접수 `POST /api/v1/support/inquiries`, 내 목록 `GET /api/v1/support/inquiries`, 하나 `GET /api/v1/support/inquiries/{inquiryId}`, 답변 전 취소 `DELETE /api/v1/support/inquiries/{inquiryId}`(답변 뒤 409 `INQUIRY_ANSWERED`, 남의 문의는 404, #299).
- **비회원:** 연락처(전화·이메일 중 하나)와 `privacyAgreed=true`가 있어야 접수됩니다. 응답에 연락처를 돌려주지 않습니다. 접수할 때 `guestPassword`(선택)를 정하면 문의번호와 그 비밀번호로 `POST /api/v1/support/guest-inquiries/lookup`(조회)·`/cancel`(답변 전 취소)을 쓸 수 있습니다. 틀리면 이유를 구분하지 않고 404, 한 문의번호에 1시간 동안 10번(`GUEST_INQUIRY_MAX_PASSWORD_FAILURES`) 틀리면 429 `INQUIRY_PASSWORD_LOCKED`입니다(#303).
- **비회원 접수 제한:** 같은 전화번호나 이메일로 24시간에 5건(`GUEST_INQUIRY_DAILY_LIMIT`)까지 받고, 넘으면 429 `INQUIRY_DAILY_LIMIT_EXCEEDED`입니다. IP별 분당 제한은 그대로 함께 적용합니다(#303).
- **중복 접수:** `Idempotency-Key`(선택, 7일)로 같은 요청을 다시 보내면 처음 접수 건을 돌려주고 `Idempotency-Replayed: true`를 붙입니다. 키가 없어도 같은 사람이 같은 내용을 1분 안에 다시 보내면 처음 접수 건을 돌려줍니다.
- 계약(파라미터·페이지·필드·오류·예시)과 비회원 문의의 검증·요청 제한·동의 기록·보유·파기 정책은 [docs/inquiry-api.md](docs/inquiry-api.md)에 있습니다.

## 디버그용 비운영 환경

`docker compose -f compose.debug.yaml up -d --build`로 운영과 분리된 서버·DB·Redis를 띄웁니다. 주소는 `http://localhost:18080`(Swagger `/swagger-ui/index.html`)이고 가짜 데이터만 씁니다. 확인 시나리오는 [docs/debug-environment.md](docs/debug-environment.md)에 있습니다(#301).

## 이벤트·기획전

- **고객(로그인 없이):** `GET /api/v1/events`는 보이는 이벤트를 정렬 순서(작을수록 앞), 같으면 최근 시작한 순으로 줍니다. 끝난 이벤트도 상태를 달아 포함합니다. `GET /api/v1/events/{eventId}`는 상세이고, 숨긴 이벤트는 404(`EVENT_NOT_FOUND`)입니다.
- **진행 상태(`status`):** 저장하지 않고 조회 시각으로 정합니다. 시작 전은 `UPCOMING`, 시작부터 종료 시각까지(종료 시각 포함)는 `ONGOING`, 그 뒤는 `ENDED`입니다.
- **관리자:** `GET`·`POST /api/v1/admin/events`, `PUT`·`DELETE /api/v1/admin/events/{eventId}`. 수정은 전체 수정이고 본문 구성(`sections`, 소제목·본문 10개까지)도 통째로 바꿉니다. 상세 큰 제목(`heroTitle`)은 1~3줄 배열입니다. 종료 시각이 시작 시각보다 앞서면 400(`INVALID_EVENT_PERIOD`)입니다.
- **시각:** `startAt`·`endAt`은 시간대를 포함한 ISO 8601로 보냅니다(예: `2026-10-01T00:00:00+09:00`, `…Z`). 서버 시간대(Asia/Seoul)로 바꿔 저장하고, 응답에는 `+09:00`을 붙여 줍니다. 시간대가 없는 값은 400입니다.
- 관리자가 입력한 글은 화면에서 텍스트로만 그립니다.

## 개인정보 보유 기간

보유 기간이 지난 개인정보는 매일 05:30에 지웁니다(`PersonalDataRetentionCleaner`, #134). 값은 개인정보 처리방침의 보유 기간과 맞춥니다.

| 대상 | 기간(기본) | 지우는 것 | 남기는 것 |
|---|---|---|---|
| 배송·취소·만료가 끝난 주문 | 5년(`ORDER_PERSONAL_DATA_RETENTION_DAYS`, 전자상거래법 거래 기록) | 받는 사람, 연락처, 주소, 배송 요청, 관리자 내부 메모 | 금액, 품목, 상태(매출 통계), 상태 변경 이력 |
| 완료·거절·철회한 취소·반품·교환 신청 | 주문과 같음(청약철회 기록) | 회수지(받는 사람, 연락처, 주소), 상세 설명, 관리자 내부 메모 | 유형, 사유, 품목, 환불 금액, 상태 변경 이력 |
| 답변한 1:1 문의 | 3년(`INQUIRY_PERSONAL_DATA_RETENTION_DAYS`, 소비자 분쟁 처리 기록) | 연락처, 이메일, 제목, 내용, 답변, 관리자 내부 메모, 조회 비밀번호 | 유형, 상태, 동의 시각, 상태 변경 이력 |
| 답변하지 않은 비회원 1:1 문의(#303) | 3개월(`UNANSWERED_GUEST_INQUIRY_RETENTION_MONTHS`) | 행 전체 | 상태 변경 이력 |
| 완료한 견적 문의 | 3년(`QUOTE_PERSONAL_DATA_RETENTION_DAYS`) | 회사명, 담당자, 연락처, 이메일, 내용 | 상태, 동의 시각 |
| 보냈거나 최종 실패한 알림 | 90일(`NOTIFICATION_RETENTION_DAYS`) | 행 전체 | - |

- 기간은 마지막으로 바뀐 시각(`updated_at`)부터 셉니다. 진행 중인 주문, 답변 전 회원 문의, 끝나지 않은 견적은 기간이 지나도 두고, 남는 행의 동의 기록은 분쟁 근거이므로 지우지 않습니다(#21). 주문·문의 기간은 법정 기간보다 짧게 설정할 수 없습니다.
- 지운 행에는 `personal_data_purged_at`이 남고, 종류별 처리 건수는 `personal.data.purged{type}` 지표로 남습니다(파기 기록). 실패하면 정기 작업 실패 알림이 갑니다(#32).
- **백업:** 지운 개인정보도 RDS 자동 백업(7일)과 Redis 스냅샷(1일)에는 그동안 남습니다. RDS를 지울 때 남기는 최종 스냅샷(`<name>-mysql-final`)은 기한 없이 남으므로, 개인정보 처리방침에 백업 보관 기간을 적고 최종 스냅샷은 필요가 없어지면 직접 지웁니다.

## API 접근 정책

어떤 API가 공개인지, 관리자 전용인지, IP별 요청 제한을 받는지, 관리자 감사 로그에 남는지는 `global/security/ApiPolicy` 표 하나에 정의합니다. 보안 설정, 요청 제한 필터, 감사 인터셉터가 모두 이 표를 읽습니다.

`ApiPolicyTests`는 컨트롤러와 표가 맞지 않으면 실패합니다.

- 관리자 표에 없거나 감사 대상이 아닌 `Admin*` 컨트롤러
- 관리자 컨트롤러가 아닌 곳에서 처리하는 `/api/v1/admin/**` 경로
- 표에 남아 있지만 실제로는 없는 경로나 요청 제한 규칙
- 요청 제한이 없는 비로그인 쓰기 API
- 요청 본문으로 비밀번호를 받는데 요청 제한이 없는 API(#162). 비밀번호 변경과 회원 탈퇴는 한 묶음으로 셉니다.

로그인한 회원 API라도 요청마다 외부 API(계좌인증, PG)를 부르면 요청 제한을 둡니다(#246). 예: 주문·취소·결제 승인, 환불 계좌 확인. 새로 만드는 API가 외부 API를 부르면 `RATE_LIMITS`에도 넣습니다.

IP별 요청 제한과 로그인 잠금은 같은 Redis 카운터 구현(`SharedCounter`)을 쓰고, Redis 장애 중에는 인스턴스별로 셉니다.

## API 문서(Swagger)

- **열기:** `API_DOCS_ENABLED=true`일 때만 열립니다(기본 꺼짐, `local` 프로파일은 켜짐). 화면은 `/swagger-ui/index.html`입니다. 운영에서는 켜지 않습니다. 켜면 관리자 API 목록까지 누구나 볼 수 있습니다.
- **그룹:** 웹·앱·관리자는 로그인과 토큰을 주고받는 방식이 달라 문서를 나눴습니다. 오른쪽 위 목록에서 고르고, 그룹 첫 화면에 그 클라이언트의 로그인 방법이 있습니다.
  - 웹 API(`/v3/api-docs/web`): 고객 API 가운데 앱 전용(`/api/v1/app/**`)을 뺀 것. 로그인은 쿠키 방식(`/api/v1/auth/login`·`refresh`·`logout`)입니다.
  - 앱 API(`/v3/api-docs/app`): 고객 API 가운데 웹 쿠키 로그인을 뺀 것. 로그인은 본문 토큰 방식(`/api/v1/app/auth/**`, #203)입니다.
  - 관리자 API(`/v3/api-docs/admin`): 관리자 로그인·이미지 업로드를 포함합니다.
- **인증:** 로그인 API로 받은 `accessToken`을 **Authorize**에 넣으면 이후 요청에 `Authorization: Bearer …`가 붙습니다. 토큰은 브라우저에 저장하지 않아 새로 고치면 다시 넣습니다. 자물쇠 표시는 `ApiPolicy`를 따릅니다. 인증 API는 토큰을 읽지 않고(자물쇠 없음), 공개 조회·접수 API는 토큰이 선택이며, 나머지는 토큰이 필요합니다. 재발급·로그아웃·앱 인증 API는 Origin을 확인하므로 Swagger UI에서 부르면 403일 수 있습니다.
- **실패 응답:** API마다 일어날 수 있는 실패 응답을 붙입니다(`ErrorResponse` 스키마와 예시). 입력이 있으면 400, 토큰이 필요하면 401, 관리자 전용이면 403, 경로에 대상 ID가 있으면 404, 요청 제한을 받으면 429(`Retry-After`)입니다. 그룹 첫 화면의 오류 코드 표는 `ErrorCode`에서 만듭니다.
- **설명:** 요약·설명은 컨트롤러 메서드와 DTO(record `@param`)의 Javadoc을 그대로 씁니다(`therapi-runtime-javadoc`이 컴파일할 때 Javadoc을 남깁니다). 태그는 컨트롤러의 `@Tag(name = "…")`이고, 태그 설명은 컨트롤러 클래스 Javadoc입니다. 검색 조건과 페이지(`page`·`size`·`sort`)는 개별 쿼리 파라미터로 보이고, 본문 형식은 `application/json`입니다.
- **새 API를 만들 때:** 컨트롤러에 한국어 `@Tag`와 클래스 Javadoc을 달고 메서드에 Javadoc을 적습니다. 앱 전용 API는 `/api/v1/app/` 아래에 둡니다. `OpenApiDocsTests`는 태그·요약·태그 설명이 없는 API가 있으면 실패합니다.

## 관리자 로그인과 세션

관리자도 웹 로그인(`POST /api/v1/auth/login`)으로 들어옵니다(#252). 응답의 `role`이 `ADMIN`·`SUPER_ADMIN`이면 프론트가 관리자 화면으로 보냅니다. 관리자 전용 로그인 API(`POST /api/v1/admin/auth/login`)는 없앴습니다. 관리자 세션은 회원 세션과 따로 씁니다(#163).

- **로그인 경로:** 웹 로그인은 관리자 계정이면 관리자 세션을 줍니다. 앱 로그인(`/api/v1/app/auth/login`)과 카카오·구글 로그인은 관리자 계정을 받지 않습니다. 앱 로그인에 관리자 계정을 넣으면 비밀번호가 맞아도 `401 LOGIN_FAILED`이고, 감사 로그(`kind=LOGIN`)에 "관리자 계정 앱 로그인 시도(거절)"로 남습니다. 관리자가 쇼핑하려면 회원 계정을 따로 만듭니다.
- **세션 분리:** 관리자 Refresh 토큰은 `admin_refresh_token` 쿠키(Path `/api/v1/admin/auth`)로 주고, 재발급·로그아웃은 `POST /api/v1/admin/auth/refresh`·`POST /api/v1/admin/auth/logout`을 씁니다. 회원 재발급(`/api/v1/auth/refresh`)은 관리자 토큰을, 관리자 재발급은 회원 토큰을 받지 않습니다. 새로 고친 뒤 관리자 정보는 `GET /api/v1/admin/me`로 복원합니다.
- **관리자 화면 주소:** 관리자 재발급·로그아웃은 `CORS_ADMIN_ORIGINS`(Terraform `cors_admin_origins`)에서 온 요청만 받습니다. 그래서 고객 사이트에 스크립트 삽입 같은 문제가 생겨도 같은 브라우저의 관리자 세션으로 관리자 토큰을 받을 수 없습니다. 이 주소는 `CORS_ALLOWED_ORIGINS`에도 넣습니다. 관리자 화면을 웹과 같은 주소에서 띄우면 그 주소를 넣고, 이때는 고객 화면과 주소가 같아 이 분리 효과가 줄어듭니다. 비어 있으면 관리자는 Access 토큰이 끝날 때마다(15분) 다시 로그인해야 합니다.
- **감사 로그:** 관리자 계정의 로그인 성공·실패는 감사 로그(`kind=LOGIN`)에 남습니다.

관리자 OTP(TOTP, #164)는 애플리케이션 기본값이 `ADMIN_MFA_REQUIRED=false`입니다. 운영 태스크의 환경 변수나 Secret Manager가 값을 덮어쓸 수 있으므로, 실제 운영값은 배포 설정에서 확인해야 합니다. `false`이면 등록된 관리자에게도 OTP를 묻지 않습니다. 「개인정보의 안전성 확보조치 기준」 제6조(접근통제)는 외부에서 개인정보처리시스템에 접속할 때 안전한 인증수단을 요구하므로, 운영 전에 `true`로 설정하는 것을 권장합니다. 켜면 모든 관리자가 다음 순서로 로그인합니다.

1. `POST /api/v1/auth/login`이 비밀번호를 확인하면 쿠키 없이 `mfaRequired: true`와 `mfaToken`(5분, 1회용)을 줍니다. `mfaSetupRequired`가 `true`면 아직 OTP를 등록하지 않은 관리자입니다.
2. 등록할 때만: `POST /api/v1/admin/auth/mfa/setup`(`{"mfaToken":"..."}`)이 OTP 앱에 넣을 `secret`과 QR 코드용 `otpauthUri`를 줍니다. Google OTP·Microsoft Authenticator 같은 TOTP 앱(30초, 6자리)을 씁니다.
3. `POST /api/v1/admin/auth/mfa/verify`(`{"mfaToken":"...","code":"123456"}`)가 코드를 확인하고 Access 토큰과 관리자 쿠키를 줍니다. 처음 맞는 코드를 넣으면 등록이 끝납니다.

- **틀린 코드:** 한 번 받은 코드는 다시 받지 않습니다. `mfaToken` 하나로 5번까지 틀릴 수 있습니다. 한 관리자가 15분 안에 10번 틀리면 그동안 `429 ADMIN_MFA_LOCKED`로 막고 담당자에게 알립니다(`manual.check.required{reason=admin_mfa_locked}`). 비밀번호가 샌 것이므로 비밀번호를 바꿉니다.
- **기기 분실·교체:** `DELETE /api/v1/admin/users/{userId}/mfa`는 다른 `ADMIN` 계정에 대해서만 `SUPER_ADMIN`이 호출할 수 있습니다. 자기 자신, `USER`, `SUPER_ADMIN` 대상은 거절합니다. OTP와 대기 로그인 challenge, 모든 Refresh 토큰을 지우고 Access 토큰 버전을 올려 기존 Access 세션도 즉시 무효화합니다. `ADMIN_MFA_REQUIRED=true`면 다음 로그인에서 OTP 재등록을 요구하고, `false`면 전역 설정대로 OTP 로그인을 요구하지 않습니다. 성공 및 403 거절은 actor·target·시각·결과를 감사 로그에 남깁니다.
- **비밀 키 보관:** OTP 비밀 키는 `JWT_SECRET`에서 뽑은 키로 암호화해(AES-256-GCM) 둡니다. `JWT_SECRET`을 바꾸면 비밀 키를 풀 수 없으므로 관리자는 다음 로그인에서 다시 등록합니다.
- **설정:** `ADMIN_MFA_REQUIRED`(기본 `false`, 보류). `true`면 모든 관리자에게 OTP를 요구합니다.
- **접속 자동 차단:** 관리자 세션은 `ADMIN_SESSION_IDLE_TIMEOUT`(기본 30분) 동안 재발급하지 않으면 끝나고, 계속 써도 로그인한 지 `ADMIN_SESSION_MAX_LIFETIME`(기본 8시간)이 지나면 끝납니다. 마지막에 받은 Access 토큰은 그 뒤 최대 15분 더 쓸 수 있습니다. 관리자 화면은 재발급을 타이머로 미리 부르지 말고, 요청이 401로 끝났을 때처럼 사용자가 화면을 쓸 때만 부릅니다. 그래야 자리를 비운 동안 세션이 끝납니다. 회원 세션은 그대로 14일입니다.

## 웹·앱 로그인

Access 토큰은 웹·앱 모두 응답 본문으로 받아 `Authorization: Bearer …`로 보냅니다(15분). Refresh 토큰을 주고받는 방식만 다릅니다.

| | 웹 (`/api/v1/auth`) | 앱 (`/api/v1/app/auth`) |
|---|---|---|
| 로그인 | `POST /login` → Refresh 토큰은 HttpOnly 쿠키(`refresh_token`, Path=/api/v1/auth) | `POST /login` → `accessToken`과 `refreshToken`을 모두 본문으로 받음(쿠키 없음) |
| 재발급 | `POST /refresh` (쿠키가 자동으로 실림) | `POST /refresh`에 `{"refreshToken": "…"}` |
| 로그아웃 | `POST /logout` (쿠키 + Authorization 헤더) | `POST /logout`에 `{"refreshToken": "…"}` + Authorization 헤더 |
| 브라우저 요청 | `CORS_ALLOWED_ORIGINS`의 Origin만 재발급·로그아웃 가능 | Origin 헤더가 있는 요청은 모두 403 |

- **앱 토큰 보관:** 앱은 Refresh 토큰을 기기 보안 저장소(iOS Keychain, Android Keystore)에 두고 로그에 남기지 않습니다. 재발급할 때마다 새 Refresh 토큰으로 바꿔 저장합니다. 한 번 쓴 토큰을 다시 보내면 401이고, 잠시 뒤 다시 쓰면 탈취된 것으로 보고 그 회원의 Refresh 토큰을 모두 폐기합니다(웹과 같음).
- **앱 API를 브라우저에서 막는 이유:** 앱 API는 Refresh 토큰을 본문으로 주므로, 웹 페이지의 스크립트가 부를 수 있으면 HttpOnly 쿠키 보호가 소용없어집니다. 네이티브 앱의 HTTP 요청에는 Origin 헤더가 없습니다.
- **같은 규칙:** 로그인 실패 제한·로봇 확인, 관리자 계정 거절, IP별 요청 제한(로그인끼리·재발급끼리 한 묶음)은 웹과 같습니다. 회원가입·이메일 인증·비밀번호 재설정은 앱도 `/api/v1/auth`의 같은 API를 씁니다.
- **로그인 세션 폐기(#298):** 로그인 한 번에서 재발급으로 이어진 토큰을 한 세션(`refresh_token.family_id`, Access 토큰의 `sid`)으로 묶습니다. 로그아웃은 Refresh·Access 토큰 중 하나만 보내도 그 세션 전체(재발급 응답을 못 받은 새 토큰 포함)를 끝내고 다른 기기는 그대로 둡니다. 여러 번 보내도 200입니다. 탈퇴는 모든 기기의 세션을 끝냅니다. 보장과 한계는 [docs/auth-session.md](docs/auth-session.md)에 있습니다.

## 카카오·구글 로그인

회원(웹·앱)이 카카오·구글 계정으로 가입하고 로그인합니다(#225). 로그인한 회원은 이메일이 다른 카카오·구글 계정도 연결할 수 있습니다(#260). 관리자 계정은 쓸 수 없습니다(관리자는 이메일 로그인만).

| | 웹 (`/api/v1/auth/social`) | 앱 (`/api/v1/app/auth/social`) |
|---|---|---|
| 로그인 | `POST /{provider}/login`에 `{"code", "redirectUri", "codeVerifier"}` | `POST /{provider}/login`에 `{"token"}`(카카오 SDK 액세스 토큰, 구글 ID 토큰) |
| 처음 온 사람 | `signupRequired: true`와 `signupToken`(10분, 1회), `email`, `name` | 같음 |
| 가입 | `POST /signup`에 `{"signupToken", "name", "phone", "termsAgreed", "privacyAgreed", "marketingAgreed"}` | 같음 |
| 토큰 | 이메일 로그인과 같음(Access는 본문, Refresh는 쿠키) | 앱 로그인과 같음(모두 본문) |
| 연결(로그인한 회원) | `POST /api/v1/me/social-accounts/{provider}`에 `{"code", "redirectUri", "codeVerifier"}`(셋 다 필요) | 같은 주소에 `{"token"}` |

- **흐름:** 웹은 프론트가 카카오·구글 로그인 화면으로 보내고(인가 요청의 `state`·PKCE는 프론트가 관리), 돌아올 주소로 받은 `code`를 서버로 보냅니다. 서버가 코드를 교환해 사용자를 확인합니다. `redirectUri`는 `SOCIAL_REDIRECT_URIS`에 등록한 주소만 받습니다(400 `SOCIAL_REDIRECT_URI_NOT_ALLOWED`). 앱은 SDK가 받은 토큰을 보내고, 서버가 구글 ID 토큰의 서명·발급자·대상(`GOOGLE_CLIENT_ID`·`GOOGLE_APP_CLIENT_IDS`)과 카카오 토큰의 앱(`KAKAO_APP_ID`)을 확인합니다.
- **같은 이메일의 회원:** 연결이 없고 같은 이메일로 가입한 회원이 있으면, 카카오·구글이 인증한 이메일일 때만 그 회원에 자동으로 연결하고 로그인합니다. 인증되지 않은 이메일이면 409(`SOCIAL_EMAIL_NOT_VERIFIED`)로 이메일 로그인을 안내합니다. 이메일 제공에 동의하지 않은 카카오 계정은 가입할 수 없습니다(400 `SOCIAL_EMAIL_REQUIRED`, 카카오 콘솔에서 이메일을 필수 동의로 둡니다).
- **비밀번호 없는 회원:** 카카오·구글로 가입한 회원은 비밀번호가 없어(`GET /api/v1/me`의 `hasPassword: false`) 이메일 로그인을 할 수 없고, 비밀번호 찾기로 비밀번호를 정하면 쓸 수 있습니다. 비밀번호 변경은 400(`PASSWORD_NOT_SET`), 탈퇴는 비밀번호 없이 합니다.
- **연결 관리:** `GET /api/v1/me/social-accounts`(연결 목록), `POST /api/v1/me/social-accounts/{provider}`(연결하기), `DELETE /api/v1/me/social-accounts/{provider}`(연결 끊기). 비밀번호가 없는 계정의 마지막 연결은 끊을 수 없습니다(409 `SOCIAL_UNLINK_NOT_ALLOWED`). 탈퇴하면 연결을 지우고, `KAKAO_ADMIN_KEY`가 있으면 카카오 연결 끊기도 부릅니다(카카오 정책).
- **연결하기(#260):** 로그인한 회원이 내 정보에서 연결합니다. 이메일이 달라도(인증 여부와 상관없이) 연결하고, 그다음부터 그 계정으로 로그인합니다. 응답은 연결한 뒤의 연결 목록입니다.
  - 웹은 PKCE가 꼭 필요합니다(`codeVerifier`가 없거나 웹·앱 값을 섞으면 400 `SOCIAL_LINK_REQUEST_INVALID`). 남이 받은 인가 코드를 회원 화면에 끼워 넣어 그 사람의 카카오·구글을 내 계정에 연결시키는(그 사람이 내 계정으로 로그인하게 되는) 공격을 막습니다. 프론트는 인가 요청의 `state`도 돌아온 값과 비교합니다.
  - 다른 회원에 연결된 계정은 409 `SOCIAL_ACCOUNT_IN_USE`, 같은 제공자의 다른 계정을 이미 연결했으면 409 `SOCIAL_ALREADY_LINKED`(먼저 끊기)이고, 같은 계정을 다시 연결하면 그대로 성공합니다.
  - 카카오·구글이 확인해 주지 않으면 400 `SOCIAL_LINK_FAILED`입니다(로그인한 상태라 401을 쓰지 않음). 관리자 계정은 카카오·구글에 묻기 전에 403으로 거절하고 감사 로그에 남깁니다.
  - 연결용 콜백 주소를 따로 두면 그 주소도 `SOCIAL_REDIRECT_URIS`와 카카오·구글 콘솔에 등록합니다.
- **설정:** `SOCIAL_REDIRECT_URIS`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_APP_CLIENT_IDS`, `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET`, `KAKAO_APP_ID`, `KAKAO_ADMIN_KEY`. 비밀 값은 서버 환경변수·시크릿으로만 넣습니다. 키가 없는 제공자는 503(`SOCIAL_LOGIN_NOT_CONFIGURED`)입니다.
- **같은 규칙:** IP별 요청 제한(로그인은 이메일 로그인과, 가입은 이메일 가입과 한 묶음, 연결하기는 따로), 앱 API의 브라우저 요청 거절(403)은 이메일 로그인과 같습니다. 가입 대기에는 토큰 해시만 저장하고, 지난 가입 대기는 매시간 지웁니다.

## 로그인 시도 제한

IP별 요청 제한(`RATE_LIMIT_PER_MINUTE`)과 별도로 로그인 이메일마다 실패 횟수를 셉니다. 회원·관리자 로그인에 똑같이 적용합니다.

- **로봇 확인을 켜면(`CAPTCHA_ENABLED=true`):** 첫 실패부터 10분 안에 `LOGIN_CAPTCHA_AFTER_FAILURES`(기본 5)번 실패한 이메일은, 다음 로그인부터 로봇 확인 토큰(`captchaToken`, 위젯 action `login`)을 함께 보내야 합니다.
  - 토큰이 없으면 `400 CAPTCHA_REQUIRED`, 확인에 실패하면 `400 CAPTCHA_INVALID`입니다. 이때는 비밀번호를 비교하지 않습니다.
  - 막지는 않습니다. 그래서 남이 일부러 틀려도 주인은 로봇 확인을 하고 로그인할 수 있습니다(#141).
- **로봇 확인을 끄면:** `LOGIN_LOCK_MAX_FAILURES`(기본 10)번 실패하면, 그 10분이 지날 때까지 비밀번호가 맞아도 `429 LOGIN_LOCKED`를 돌려줍니다. 이메일만 알면 남이 막아 둘 수 있으므로, 로봇 확인 키를 받는 대로 켭니다.
- 없는 이메일도 똑같이 세므로 응답으로 계정이 있는지 알 수 없습니다. 로그인에 성공하거나 비밀번호를 재설정하면 횟수가 지워집니다. 횟수는 Redis로 공유하고, Redis 장애 중에는 인스턴스별로 셉니다.

로그인·가입·인증번호·비밀번호 재설정의 이메일은 영문·숫자·기호(ASCII)로만 받고 소문자로 맞춰 저장합니다. DB도 이메일을 글자 그대로 비교합니다(`utf8mb4_0900_bin`). 그래서 `ádmin@…`처럼 악센트만 바꾼 이메일로 다른 계정에 로그인하거나 횟수 제한을 피할 수 없습니다(#137). 테이블 기본 정렬 규칙(`utf8mb4_0900_ai_ci`)은 대소문자·악센트를 구분하지 않으므로, 값으로 행을 찾는 새 컬럼에는 `COLLATE utf8mb4_0900_bin`을 지정합니다.

## 관리자 감사 로그

관리자의 `POST`, `PUT`, `PATCH`, `DELETE` 요청(이미지 업로드 포함)은 성공했거나 권한 부족(403)으로 거절됐을 때 기록합니다. 검증 오류 같은 다른 실패는 기록하지 않습니다.

개인정보가 보이는 관리자 조회도 같은 방식으로 기록합니다(#138). 개인정보의 안전성 확보조치 기준 제8조의 접속기록입니다.

- **대상:** 회원 목록·상세(`/admin/users`), 주문 목록·상세(`/admin/orders`), 문의 목록·상세(`/admin/inquiries`), 견적 목록(`/admin/quotes`), 감사 로그 조회(`/admin/audit-logs`). 목록은 대상 ID 없이, 상세는 대상 ID와 함께 남깁니다. 상품·대시보드처럼 개인정보가 없는 조회는 남기지 않습니다(`ApiPolicy.AUDITED_READS`).
- **기록 내용:** 요청한 회원, IP, 시각, 대상, 검색 조건·쪽 번호(쿼리 문자열)를 남깁니다. 응답 본문(개인정보)은 남기지 않습니다.
- **대량 조회 알림:** 관리자 한 명이 10분 안에 개인정보 조회 API를 `ADMIN_BULK_READ_ALERT_THRESHOLD`(기본 100)번 부르면 담당자에게 알립니다(`manual.check.required{reason=admin_bulk_personal_data_read}`, #32).
- **정기 점검:** `SUPER_ADMIN`이 매월 `GET /api/v1/admin/audit-logs?kind=READ`로 지난달 조회 기록을 보고, 업무와 관계없는 회원 조회나 근무 시간 밖의 대량 조회가 없는지 확인합니다.

- **기록 내용:** 요청한 회원, 서버가 확인한 클라이언트 IP, HTTP 메서드, 대상 종류와 식별자, 경로 요약, 응답 상태, JSON 요청 본문이 남습니다. 본문에서 이름에 아래 단어가 들어간 필드는 가리고, 2,000자로 자릅니다. 감사 로그는 원래 데이터를 지운 뒤에도 2년 동안 남기 때문입니다.
  - 비밀 값: `password`, `secret`, `token`, `card`
  - 연락처: `email`, `phone`, `mobile`, `address`, `zipcode`, `recipient`
  - 고객 정보가 섞일 수 있는 글: `reason`(정지·취소·재고 조정 사유), `answer`(문의·FAQ 답변), `memo`, `note`, `comment`
- **저장 실패:** 기록을 저장하지 못하면 앱 로그에는 요청한 회원·IP·경로·대상만 ERROR로 남기고 본문은 남기지 않습니다.
- **대상:** 매칭된 경로에서 가장 안쪽의 `name/{id}`입니다. `/api/v1/admin/products/{productId}/skus/{skuId}/stock-adjustments`는 `skus`와 SKU ID를, 이미지 업로드는 `uploads`를 기록합니다.
- **조회:** `GET /api/v1/admin/audit-logs`는 요청한 회원, 대상 종류, 시간, 종류(`kind`: 개인정보 조회 `READ`·변경 `CHANGE`·관리자 로그인 `LOGIN`)로 거를 수 있고 `SUPER_ADMIN`만 쓸 수 있습니다. `fromDate`·`toDate`는 `2026-10-01`이나 `2026-10-01T09:00:00`을 받고, 날짜만 넣은 `toDate`는 그날 전체를 포함합니다.

감사 로그 API에는 수정과 삭제가 없습니다. MySQL에서는 DB 트리거(V25)가 감사 로그 수정과 364일보다 최근 기록의 삭제도 막습니다. 앱 계정이 뚫려도 최근 기록을 고치거나 지울 수 없습니다(#131). 로그는 2년(`AUDIT_LOG_RETENTION_DAYS`, 기본 730일) 보관한 뒤 매일 05:15에 1,000건씩 나눠 지웁니다. 개인정보 처리시스템 접속기록 보관 기준에 맞춰 365일보다 짧게는 설정할 수 없습니다. 조회 기록이 더해져 변경 기록보다 훨씬 많아지지만, `created_at` 인덱스(V18)로 나눠 지우므로 정리 시간은 늘어난 건수에 비례합니다. 관리자 로그인은 비밀번호 확인, OTP 확인 실패, OTP 등록·로그인 성공을 나눠 남깁니다(`kind=LOGIN`, #164).

## 해시 저장 원칙

DB·Redis에는 원래 값 대신 해시를 저장합니다(#136).

- **서버가 비교하거나 다시 찾는 값:** 서버 비밀 키를 섞은 HMAC-SHA256으로 해시합니다. 키가 DB·Redis에 없으므로 DB나 Redis가 새도 원래 값을 넣어 보며 맞힐 수 없습니다. 같은 값이면 늘 같은 해시가 나와야 다시 찾을 수 있으므로 값마다 다른 솔트는 넣지 않습니다.
  - 이메일 인증번호, 가입 확인 토큰, Refresh 토큰, 가상계좌 웹훅 비밀값
  - Redis 키에 넣는 이메일(로그인 잠금·인증번호 실패 횟수)과 클라이언트 IP(요청 제한)
- **비밀번호:** 사용자가 정해 다른 사이트에도 쓸 수 있는 값이므로, 값마다 솔트를 넣는 느린 해시(BCrypt, 강도 10)로 저장합니다.
- **키:** `JWT_SECRET`에서 용도별로 따로 뽑습니다(`SecretHashes`). 한 용도의 해시를 다른 용도에 그대로 쓸 수 없습니다.
- **`JWT_SECRET`을 바꾸면 해시도 모두 바뀝니다.**
  - 로그인 잠금·인증번호 실패·요청 제한 횟수는 처음부터 다시 셉니다.
  - 보낸 인증번호와 가입 확인 토큰은 다시 받아야 하고, 모든 회원이 다시 로그인해야 합니다.
  - 입금을 기다리는 가상계좌는 웹훅 비밀값을 확인하지 못해 입금이 자동으로 반영되지 않습니다. 입금 대기 주문이 없을 때 바꾸거나, 남은 주문은 직접 확인합니다.
  - 환불 결과를 확인 중인 가상계좌 취소는 저장한 환불 계좌를 풀 수 없어 자동으로 다시 요청하지 않고 담당자 알림(`cancel_refund_account_missing`)을 보냅니다.
- **새 방식으로 바꿀 때(이 변경을 배포할 때):** 로그인 잠금·인증번호 실패·요청 제한 횟수는 처음부터 다시 세고, 30분짜리 가입 확인 토큰은 다시 받아야 합니다. 배포 전에 받은 Refresh 토큰과 입금 대기 가상계좌는 이전 방식(키 없는 SHA-256)도 함께 확인하므로 다시 로그인하거나 다시 결제할 필요가 없습니다. 이 확인은 Refresh 토큰 유효 기간(14일)과 가상계좌 입금 기한이 지나면 지워도 됩니다.

## 이메일 인증 제한

이메일 인증번호(회원가입, 비밀번호 재설정)는 영문 대소문자와 숫자로 된 6자리이고 대소문자를 구분합니다. 헷갈리기 쉬운 `0`·`O`·`o`, `1`·`I`·`l`은 쓰지 않습니다. DB에는 서버 비밀 키를 섞은 해시(HMAC-SHA256)만 저장하므로 DB 값만으로는 인증번호를 알아낼 수 없습니다. 키는 `JWT_SECRET`에서 따로 뽑아 쓰므로, `JWT_SECRET`을 바꾸면 그 전에 보낸 인증번호는 다시 받아야 합니다.

- **보내기:** 이메일·용도별로 1분에 한 번 보낼 수 있습니다. 24시간 동안 보내는 수는 로봇 확인에 따라 다릅니다(#166).
  - **로봇 확인을 켜면:** 3통까지는 그냥 보내고, 그 뒤로는 로봇 확인 토큰(`captchaToken`, 위젯 action `send-code`)을 함께 보내야 20통까지 보냅니다. 토큰이 없으면 `400 CAPTCHA_REQUIRED`, 확인에 실패하면 `400 CAPTCHA_INVALID`입니다. 남이 한도를 채워도 주인은 로봇 확인을 하고 인증번호를 받을 수 있습니다.
  - **로봇 확인을 끄면:** 5통까지만 보냅니다(`429 VERIFICATION_DAILY_LIMIT_EXCEEDED`). 메일 폭탄은 막지만, 이메일만 알면 남이 5통을 먼저 요청해 그 회원이 하루 동안 비밀번호 재설정 인증번호를 받지 못하게 할 수 있습니다. 로봇 확인 키를 받는 대로 켭니다.
- **가입 여부 숨기기(#140):** 응답으로는 이메일의 가입 여부를 알 수 없고, 메일함의 주인만 알 수 있습니다.
  - 회원가입 인증번호 요청은 가입된 이메일에도 같은 응답을 줍니다. 대신 인증번호가 아니라 "이미 가입된 이메일입니다" 안내 메일을 보냅니다. 발송 간격과 하루 한도도 똑같이 적용합니다.
  - 회원가입은 인증 토큰을 확인한 뒤에만 `409 EMAIL_ALREADY_EXISTS`를 줍니다. 가입 이메일 인증을 끈 동안(`SIGNUP_EMAIL_VERIFICATION_REQUIRED=false`)은 토큰 없는 가입 요청의 409로 가입 여부를 알 수 있습니다.
- **틀렸을 때:**
  - 인증번호 하나는 5번까지 틀릴 수 있고, 그 뒤에는 새로 받아야 합니다(`VERIFICATION_ATTEMPTS_EXCEEDED`).
  - **로봇 확인을 켜면:** 첫 실패부터 1시간 안에 3번 틀리면, 다음 확인부터 로봇 확인 토큰(`captchaToken`)을 함께 보내야 합니다. 토큰이 없으면 `400 CAPTCHA_REQUIRED`, 확인에 실패하면 `400 CAPTCHA_INVALID`이고, 이때는 틀린 횟수가 늘지 않습니다. 막지는 않으므로 남이 일부러 틀려도 주인은 새 인증번호를 받아 인증할 수 있습니다(#141).
  - **로봇 확인을 끄면:** 5번 틀리면 그때부터 1시간 동안 그 이메일로 인증번호를 받거나 확인할 수 없습니다(`429 VERIFICATION_LOCKED`). 24시간 동안 틀린 횟수가 모두 합쳐 10번이면 하루 동안 받지 않습니다.
  - 인증번호가 없거나 만료된 경우도 틀린 것으로 셉니다.
  - 횟수는 Redis로 공유하고, Redis 장애 중에는 인스턴스별로 셉니다. 회원가입과 비밀번호 재설정은 따로 셉니다.
- **비밀번호 재설정:** 가입 여부가 드러나지 않도록, 한도를 넘거나 막힌 요청도 응답은 똑같이 성공이고 메일만 보내지 않습니다. 로봇 확인 요구(`CAPTCHA_REQUIRED`)는 가입되지 않은 이메일에도 똑같이 줍니다. 가입되지 않은 이메일에도 보내지 않는 인증번호를 만들어 두므로, 재설정 확인의 오류(`VERIFICATION_ATTEMPTS_EXCEEDED` 등)도 가입 여부와 상관없이 같습니다.
- **로봇 확인(Cloudflare Turnstile):** 기본은 꺼져 있고, 꺼져 있으면 틀린 횟수에 따른 차단만 동작합니다. 로그인(action `login`), 인증번호 받기(action `send-code`), 인증번호 확인(action `verify-code`)에 씁니다.
  - Cloudflare 대시보드에서 Turnstile 위젯을 만들고 허용 도메인에 프론트 도메인을 넣습니다. 사이트 키는 프론트에, 비밀 키는 서버의 `CAPTCHA_SECRET_KEY`에 넣고 `CAPTCHA_ENABLED=true`로 켭니다. 켰는데 비밀 키가 없으면 서버가 뜨지 않습니다.
  - 서버는 Turnstile 응답의 `success`와 함께, 위젯을 푼 사이트(`hostname`)가 `CAPTCHA_ALLOWED_HOSTNAMES`(쉼표로 구분, 켜면 필수)에 있는지와 위젯의 `action`이 그 API에 맞는지도 확인합니다. 다르면 `400 CAPTCHA_INVALID`입니다. 프론트는 인증번호 받기 위젯에 `action: "send-code"`, 인증번호 확인 화면의 위젯에 `action: "verify-code"`를 넣어야 합니다.
  - 토큰은 한 번만 쓸 수 있으므로 확인 요청마다 위젯에서 새로 받아야 합니다. Turnstile이 응답하지 않으면 `503 CAPTCHA_UNAVAILABLE`입니다.
  - 실제 키가 없어도 Cloudflare가 제공하는 테스트용 사이트 키·비밀 키로 프론트 연동을 먼저 확인할 수 있습니다.

## 배송비 정책

상품 합계에 더해지는 금액은 배송비이고, 할인은 쿠폰·적립금(아래 "쿠폰과 적립금")뿐입니다. 관리자는 `GET`/`PUT /api/v1/admin/shipping-policy`(`{"shippingFee":3000,"freeShippingThreshold":50000}`)로 정합니다.

- **제주·도서산간 추가 배송비(#254):**
  - `remoteAreaFeeEnabled`를 켜면 배송지 우편번호에 따라 배송비에 추가 배송비를 더합니다. 제주(63000~63644)는 `jejuExtraFee`, `islandZipRanges`에 든 우편번호는 `islandExtraFee`입니다.
  - 도서산간 범위는 택배사가 주는 우편번호 목록을 `40200-40240, 23100`처럼 넣습니다. 형식이 틀리면 400입니다.
  - 무료배송이어도 추가 배송비는 받습니다. 주문에는 그때의 추가 배송비가 `remoteAreaFee`로 따로 남습니다.
  - 주문서는 `GET /api/v1/shipping-policy/remote-area?zipCode=`(로그인 없이)로 배송지의 추가 배송비를 미리 보여 줍니다.
- **반품·교환 배송비:** `returnShippingFee`·`exchangeShippingFee`, 여러 상품 반품의 배송비를 한 번만 받는 `combineReturnShipping`(기본 켬). 반품·교환 신청에서 씁니다.
- **보내지 않은 값:** 위 값들은 `PUT`에서 빼거나 null이면 그대로 둡니다. 기본 배송비·무료배송 기준만 보내는 예전 화면도 추가 배송비를 지우지 않습니다.

- 상품 합계가 `freeShippingThreshold` 이상이면 무료배송입니다.
- `freeShippingThreshold`를 빼면 항상 배송비를 받습니다.
- `shippingFee`가 0이면 무료배송입니다.
- 관리자가 정책을 저장하기 전에는 100,000원 미만일 때 배송비가 5,000원입니다.

장바구니 예상 금액과 새 주문은 현재 정책을 씁니다. 주문마다 만들 때의 배송비를 저장하므로 정책을 바꿔도 기존 주문은 달라지지 않습니다. `GET /api/v1/shipping-policy`는 쇼핑몰 안내용으로 로그인 없이 정책을 돌려줍니다. 주문서 화면은 `GET /api/v1/checkout/options`(로그인 없이)로 배송비·무료배송 기준과 함께 무료배송 적용 범위(`all`: 쿠폰·적립금을 빼기 전 한 주문의 상품 합계, #256 전에는 같은 뜻으로 `cart`), 배송비 부담(`customer`), 배송 요청 문구, 배송 방법, 결제 수단(신용카드·계좌이체·가상계좌·휴대폰 결제)을 받습니다. 고른 배송 요청 문구는 주문의 `delivery.deliveryRequest`로 보냅니다. 장바구니 응답에는 `discountAmount`가 없고, 주문의 `discountAmount`는 쿠폰 할인입니다.

## 쿠폰과 적립금

쿠폰(#256)은 관리자가 만들고(`/api/v1/admin/coupons`) 회원이 받아(`coupon` → `member_coupon`) 주문에 한 장 씁니다.

- **대상:** 모든 상품·모든 회원입니다. 상품·카테고리·회원 유형 지정과 쿠폰 함께 쓰기는 없습니다.
- **받는 방법:** `AUTOMATIC`은 회원이 `GET /api/v1/me/coupons`·`/offers`를 열 때 아직 받지 않았으면 발급합니다. `DOWNLOAD`는 `POST /api/v1/me/coupons/{couponId}/download`, `CODE`는 `POST /api/v1/me/coupons/redeem`(대소문자 무시, 요청 제한)입니다.
- **발급 수:** 한 회원은 같은 쿠폰을 한 장만 받습니다(회원 행 잠금 + `uk_member_coupon_member_coupon`). `issueLimit`은 조건부 UPDATE(`issued_count < issue_limit`)로 지킵니다.
- **상태:** 관리자 쿠폰의 `status`는 저장하지 않고 `paused`와 기간으로 계산합니다. 중지하면 받은 쿠폰도 쓸 수 없고(`PAUSED`), 발급한 쿠폰은 지울 수 없습니다.
- **할인:** 상품 금액에 적용합니다. 정률은 `상품 금액 × % ÷ 100`(원 단위 버림), `maxDiscountAmount`와 상품 금액을 넘지 않습니다. 상품 금액이 `minimumOrderAmount`보다 적으면 쓸 수 없습니다.

적립금은 회원 잔액(`member.point_balance`)과 증감 내역(`point_history`)으로 남깁니다. 잔액은 조건부 UPDATE로만 바꿔 동시에 써도 음수가 되지 않습니다(`ck_member_point_balance`도 막음). 관리자 지급·차감 `POST /api/v1/admin/points`는 `Idempotency-Key`(ASCII 영문·숫자·`._:-`, 1~128자)가 필수입니다. 키 범위는 관리자 ID와 이 작업이고, 원장 변경과 키 기록을 한 DB 트랜잭션으로 처리합니다. 성공한 응답은 201과 `Idempotency-Replayed: false`, 같은 키·같은 본문을 7일 안에 재전송하면 같은 원장 결과와 `Idempotency-Replayed: true`를 줍니다. 같은 키에 다른 본문은 409 `IDEMPOTENCY_KEY_CONFLICT`입니다. 타임아웃이면 7일 안에 같은 키·본문으로 재시도하고, 새 작업마다 UUID 키를 새로 만듭니다. 7일 뒤에는 키가 새 작업으로 처리될 수 있으므로 이전 키를 재사용하지 않습니다. 만료 기록은 매일 04:35(Asia/Seoul)에 지웁니다. 구매 적립과 자동 소멸은 아직 없습니다.

새 키 기록은 마이그레이션 V48의 `admin_point_idempotency` 테이블에 저장됩니다. 운영 배포에서는 기존 `migrate` 작업으로 V48을 먼저 적용합니다. 정리 작업은 `app.scheduling.enabled`(기본 켜짐)를 끄지 않았을 때 매일 실행됩니다.

주문(`POST /api/v1/orders`)은 `memberCouponId`·`pointsToUse`를 받습니다.

- 결제 금액 = 상품 금액 - 쿠폰 할인 - 적립금 + 배송비. 배송비(무료배송 기준 포함)는 할인 전 상품 금액으로 정합니다.
- 적립금은 쿠폰 할인 후 상품 금액까지 씁니다. 쿠폰·적립금을 쓴 결제 금액은 토스페이먼츠 최소 금액인 100원 이상이어야 합니다(0원 결제 흐름은 없음).
- 쿠폰·적립금은 주문을 저장한 뒤 조건부 UPDATE로 씁니다. 다른 주문이 먼저 썼으면 주문 전체(재고 차감 포함)를 되돌립니다.
- 주문이 결제 전에 만료·취소되거나 결제 후 전액 취소되면 재고와 함께 쿠폰·적립금을 돌려줍니다(`OrderTxService`에서 재고를 되돌리는 모든 경로).
- 주문서는 `POST /api/v1/orders/preview`로 같은 계산을 미리 봅니다(주문·재고·쿠폰·적립금을 잡지 않음).

## 취소·반품·교환 신청

고객이 신청하고(`POST /api/v1/orders/{orderNo}/claims`, 내 신청 `GET /api/v1/me/claims`) 관리자가 처리합니다(`/api/v1/admin/claims`, #258). 주문마다 처리 중인(`REQUESTED`·`PROCESSING`) 신청은 하나이고(회원 행 잠금), 상태와 환불 진행은 조건부 UPDATE로만 바꿔 같은 신청을 두 번 완료·환불하지 않습니다. 완료·거절·철회한 신청은 바꿀 수 없습니다. 고객은 접수 상태의 신청을 철회할 수 있습니다(`POST /api/v1/me/claims/{claimId}/withdraw`, `WITHDRAWN`).

- **취소(`CANCEL`):** 배송 전 주문 전체만 됩니다(일부 취소 없음). 완료는 관리자 주문 취소와 같고, 고객이 바로 취소하거나 주문이 만료·취소되면 처리 중인 취소 신청도 완료됩니다(`OrderTxService.releaseHolds`). 취소 신청이 처리 중인 주문은 배송중으로 바꿀 수 없습니다(409 `ORDER_CANCEL_CLAIM_PENDING`).
- **반품(`RETURN`):** 배송중·배송완료 주문의 품목을 남은 수량(`quantity - returned_quantity`)까지 신청합니다. 완료하면 결제 일부를 취소(토스 `cancelAmount`, 남은 결제 금액 전부면 금액 없이 전액 취소)하고, 확인되면 품목의 반품 수량·결제 잔액·재고(`restock`)·판매 수량·적립금을 반영합니다. 모두 반품한 품목은 `RETURNED`이고 주문 상태는 그대로입니다. 관리자는 완료 전에 같은 계산으로 환불 예정 금액을 봅니다(`GET /api/v1/admin/claims/{claimId}/refund-preview`).
- **환불 계산(`ReturnRefundCalculator`):** 쿠폰 할인과 적립금을 상품 금액 비율로 반품 상품에 나눠 붙입니다. 몫은 누적 반품 금액으로 정해(원 미만 버림, 모두 반품하면 나머지 전부) 여러 번 나눠 반품해도 합계가 맞습니다. 결제 수단 환불 = 반품 상품 금액 - 혜택 몫, 적립금 몫은 적립금으로 돌려주고 쿠폰 할인 몫은 돌려주지 않습니다(모두 반품하면 쿠폰을 되돌림). 고객 사유면 반품 배송비를 결제 수단 환불에서, 모자라면 적립금 환불에서 빼고, 판매자 사유로 남은 상품을 모두 반품하면 처음 배송비도 돌려줍니다. 부분 반품으로 무료배송 기준 아래가 되어도 처음 배송비를 다시 받지 않습니다.
- **PG 결과 확인:** 환불은 PG 결제 잔액으로 확인합니다(같은 결제이고 잔액 = 요청 전 잔액 - 환불 금액). 응답을 받지 못하면 신청은 `refund_status = REQUESTED`로 남고 202를 돌려주며, `ClaimRefundScheduler`(5분마다)가 PG를 조회해 마무리하거나 같은 멱등 키로 다시 보냅니다(14일까지). PG가 확실히 거절하면 환불 전으로 되돌려 관리자가 다시 완료합니다.
- **교환(`EXCHANGE`):** 품목마다 받을 옵션을 고를 수 있습니다(`exchange_sku_id`, 같은 상품의 가격이 같은 판매 중 옵션. 차액은 주고받지 않음). 완료하면 보낼 옵션의 재고를 빼고 `restock`이면 돌려받은 상품을 재고로 되돌립니다(옵션 ID 순서로 바꾸고, 보낼 재고가 모자라면 409이고 아무것도 바꾸지 않음). 결제는 그대로이고 고객 사유면 교환 배송비를 `shipping_fee`에 남깁니다.
- **송장:** 회수 송장은 직접 발송이면 고객이(`PUT /api/v1/me/claims/{claimId}/return-invoice`), 방문 회수면 관리자가(`PATCH`) 넣고, 교환 상품 발송 송장은 관리자가 넣습니다. 고객 신청 내역에 보입니다. 회수 택배 자동 접수는 없습니다.
- **가상계좌:** 입금까지 끝난 가상계좌 주문의 반품과 결제 뒤 취소는 신청할 때 환불 계좌를 받아 암호화해 둡니다(`order_refund_account`, 완료·거절·철회하면 지움). 관리자는 완료 요청의 `refundAccount`로 다른 계좌를 쓸 수 있습니다.
- **첨부 파일:** 로그인한 회원은 JPEG·PNG·GIF·WEBP(각 5MB 이하)를 `POST /api/v1/me/uploads`로 올리고 받은 `fileKey`를 클레임의 `attachments[].fileKey`로 보냅니다. 본인이 올린 미사용 키만 23시간 안에 한 번 붙일 수 있고, 접수 결과의 `attachments[].url`로 사진을 조회합니다. `fileKey`가 없는 이전 요청은 파일 이름·형식·크기 메타데이터(최대 5개, 하나 6MB까지)만 저장하며 URL은 `null`입니다. 관리자 업로드를 재사용하지 않으며 클레임 요청에 CAPTCHA도 요구하지 않습니다.

## 상품 조회 캐시

공개 상품 조회(홈, 카테고리, 목록·검색, 필터 개수, 자동 완성)는 Redis에 `PRODUCT_READ_CACHE_TTL_SECONDS`(기본 60)초 동안 캐시합니다. 관리자가 상품 정보를 바꿀 때만 캐시 전체를 지웁니다. 주문으로 바뀐 재고와 판매량은 TTL 안에 반영되고, 상품 상세, 장바구니, 주문 확인은 항상 데이터베이스를 읽습니다. `product.read.cache{result=hit|miss|unavailable}`로 조회 결과를 집계합니다.

## 약관 동의

- **회원가입:** `POST /api/v1/auth/signup`에 `termsAgreed`(이용약관), `privacyAgreed`(개인정보 수집·이용)를 `true`로 보내야 합니다. 빠지거나 `false`면 400입니다. `marketingAgreed`(마케팅 수신)는 선택이고, 보내지 않으면 동의하지 않은 것으로 기록합니다.
- **마케팅 수신 동의 변경:** 가입 뒤에도 `PUT /api/v1/me/marketing-consent`에 `{"agreed": true}`(동의)나 `{"agreed": false}`(철회)를 보내 바꿉니다(#229). 기존 기록은 고치지 않고 새 기록을 남기며, 지금 상태와 같으면 기록하지 않습니다. 응답의 `changedAt`(처리한 시각)으로 처리 결과를 안내하고, 지금 상태는 `GET /api/v1/me`의 `marketingAgreed`로 봅니다.
- **비회원 문의·견적:** `POST /api/v1/support/inquiries`, `POST /api/v1/quotes`에 `privacyAgreed: true`가 없으면 `400 PRIVACY_CONSENT_REQUIRED`입니다. 회원은 가입할 때 동의했으므로 보내지 않아도 됩니다.
- **기록:** 회원 동의는 `member_consent`에 항목별로 동의 여부와 시각을 남깁니다. 비회원 동의는 문의·견적 행의 `privacy_agreed_at`에 남깁니다. 둘 다 그때 시행 중인 약관·개인정보 처리방침 버전(약관 문서의 버전 이름, 예: `2.0`)을 함께 남깁니다. 약관 문서를 아직 공개하지 않았으면 예전처럼 고정 콘텐츠 `terms`, `privacy-policy`의 수정 시각을 남기고, 그것도 없으면 버전은 비워 둡니다. 동의 기록은 탈퇴해도 지우지 않습니다.

