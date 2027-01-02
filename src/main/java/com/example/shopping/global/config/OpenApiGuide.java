package com.example.shopping.global.config;

import java.util.Arrays;
import java.util.stream.Collectors;

import com.example.shopping.global.exception.ErrorCode;

/**
 * API 문서 첫 화면의 안내문. 웹·앱·관리자는 로그인과 토큰을 주고받는 방식이 달라 그룹마다 따로 안내하고,
 * 응답 형식·요청 제한·오류 코드는 함께 붙인다. 오류 코드 표는 ErrorCode에서 만들어 코드와 문서가 어긋나지 않는다.
 */
final class OpenApiGuide {

	private OpenApiGuide() {
	}

	/** 웹·앱 공통: 화면별 고객 API 목록. 그룹의 모든 API가 이 목록이나 그룹 로그인 안내에 있어야 한다(OpenApiDocsTests). */
	static final String CUSTOMER_API_INDEX = """

			### 화면별 API 목록 (고객)
			고객 화면이 쓰는 API는 모두 여기 있습니다(웹·앱 로그인은 위 로그인 안내). 화면에 맞는 API가 안 보이면 없다고 판단하기 전에 \
			같은 일을 하는 다른 흐름(예: 이메일 찾기)과 맨 아래 "서버에 없는 기능"을 확인합니다.

			- **공통(헤더·푸터·팝업):** 전체 메뉴 카테고리 `GET /api/v1/categories`, \
			푸터 사업자·고객센터 정보 `GET /api/v1/company`(등록 전에는 200과 빈 값), \
			노출 중인 팝업 `GET /api/v1/popups`
			- **메인(홈):** 홈 편성·배너·신상품 `GET /api/v1/home`, 대표 브랜드 `GET /api/v1/brands/featured`, \
			베스트·오늘의 상품·할인 상품은 `GET /api/v1/products`의 `collection`(`featured`·`today`·`discounted`)
			- **검색·상품 목록:** 목록·검색 `GET /api/v1/products`, 카테고리 탭·필터별 상품 수 `GET /api/v1/products/facets`, \
			자동 완성 `GET /api/v1/products/suggestions`, 추천 검색어 `GET /api/v1/search/recommended-keywords`, \
			검색 결과가 없을 때 추천 상품 `GET /api/v1/products/recommended`
			- **브랜드:** 목록 `GET /api/v1/brands`, 상세 `GET /api/v1/brands/{brandId}`, 브랜드 상품은 `GET /api/v1/products`의 `brand`
			- **이벤트·기획전:** 목록 `GET /api/v1/events`, 상세 `GET /api/v1/events/{eventId}`
			- **상품 상세:** 상품·옵션 `GET /api/v1/products/{productId}`, \
			함께 구매하면 좋은 제품 `GET /api/v1/products/{productId}/related`, 배송비 `GET /api/v1/shipping-policy`, \
			구매 안내(배송·교환·반품) `GET /api/v1/legal-documents/{type}`의 `shipping`, \
			리뷰 요약 `GET /api/v1/products/{productId}/reviews/summary`, \
			리뷰 목록(사진 리뷰만 보려면 `photoOnly=true`) `GET /api/v1/products/{productId}/reviews`, \
			리뷰 신고(로그인 필요) `POST /api/v1/products/{productId}/reviews/{reviewId}/reports`, \
			상품 문의 목록 `GET /api/v1/products/{productId}/questions`, 작성 `POST /api/v1/products/{productId}/questions`, \
			삭제(답변 전 내 문의만) `DELETE /api/v1/products/{productId}/questions/{questionId}`, \
			장바구니 담기 `POST /api/v1/cart/items`. 금액 미표시 상품(`priceVisible` false)은 견적 문의 `POST /api/v1/quotes`로 보냅니다.
			- **장바구니:** 조회 `GET /api/v1/cart`, 담기 `POST /api/v1/cart/items`, 수량·선택 `PATCH /api/v1/cart/items/{skuId}`, \
			빼기 `DELETE /api/v1/cart/items/{skuId}`, \
			비회원 장바구니(브라우저 저장) 복원 때 상품 여러 개 상세 `GET /api/v1/products/details`(`ids=1,2,3`, 최대 50개)
			- **주문서·결제:** 배송비·배송 요청 문구·결제 수단 `GET /api/v1/checkout/options`, 저장한 배송지 `GET /api/v1/me/addresses`, \
			배송지의 제주·도서산간 추가 배송비 `GET /api/v1/shipping-policy/remote-area`, \
			쓸 수 있는 쿠폰 `GET /api/v1/me/coupons?status=AVAILABLE`, 보유 적립금 `GET /api/v1/me`(`pointBalance`), \
			쿠폰·적립금·배송지를 바꿀 때 금액·할인 내역·고를 수 있는 쿠폰(`availableCoupons`) 다시 계산 `POST /api/v1/orders/preview`, \
			주문 `POST /api/v1/orders`, 결제 승인 `POST /api/v1/payments/confirm`. \
			`POST /api/v1/payments/webhook`은 토스페이먼츠가 부르는 API이고 화면에서 부르지 않습니다.
			- **주문 내역·상세·취소:** 목록 `GET /api/v1/orders`, 주문 완료·상세(가상계좌 입금 정보 포함) `GET /api/v1/orders/{orderNo}`, \
			취소 `POST /api/v1/orders/{orderNo}/cancel`, 환불 계좌 은행 `GET /api/v1/refund-banks`, \
			환불 계좌 확인 `POST /api/v1/orders/{orderNo}/refund-account/verify`
			- **취소·반품·교환 신청:** 사진 올리기(선택) `POST /api/v1/me/uploads?purpose=CLAIM` → 신청 `POST /api/v1/orders/{orderNo}/claims`, \
			내 신청 내역(주문별은 `orderNo`) `GET /api/v1/me/claims`, 철회 `POST /api/v1/me/claims/{claimId}/withdraw`, \
			직접 발송 송장 `PUT /api/v1/me/claims/{claimId}/return-invoice`
			- **회원가입:** 이메일 인증번호 보내기 `POST /api/v1/auth/email-verifications` → \
			확인 `POST /api/v1/auth/email-verifications/confirm` → 가입 `POST /api/v1/auth/signup`. \
			약관 본문은 `GET /api/v1/legal-documents/{type}`(`terms`·`privacy`)입니다.
			- **이메일(아이디) 찾기:** 이름·휴대폰 `POST /api/v1/auth/find-email`: 가입한 휴대폰으로 알림톡을 보내고, \
			응답은 계정이 있든 없든 같습니다(화면에는 "보냈습니다"만). 문자 인증번호나 휴대폰 본인인증으로 찾는 방식은 없으므로 \
			인증번호 칸·본인인증 버튼은 두지 않습니다.
			- **비밀번호 찾기:** 이메일 인증번호 `POST /api/v1/auth/password-reset` → `POST /api/v1/auth/password-reset/confirm`
			- **마이페이지·내 정보:** 조회 `GET /api/v1/me`, 이름 수정 `PATCH /api/v1/me`(연락처는 바꿀 수 없음), \
			비밀번호 변경 `PATCH /api/v1/me/password`, \
			마케팅 수신 동의 `PUT /api/v1/me/marketing-consent`, 연결한 카카오·구글 `GET /api/v1/me/social-accounts`, \
			연결하기 `POST /api/v1/me/social-accounts/{provider}`, 연결 끊기 `DELETE /api/v1/me/social-accounts/{provider}`
			- **사업자 회원:** 신청 상태는 `GET /api/v1/me`의 `business`, 신청·수정 `PUT /api/v1/me/business`, \
			신청 취소·해지 `DELETE /api/v1/me/business`. 관리자가 승인하면 사업자 회원 할인을 받습니다.
			- **쿠폰·적립금:** 내 쿠폰 `GET /api/v1/me/coupons`, 받을 수 있는 쿠폰 `GET /api/v1/me/coupons/offers`, \
			받기 `POST /api/v1/me/coupons/{couponId}/download`, 코드 등록 `POST /api/v1/me/coupons/redeem`, \
			내 적립금(잔액·내역) `GET /api/v1/me/points`
			- **할인 안내:** 사업자 회원 할인·첫 구매 할인·쿠폰 사용 규칙 `GET /api/v1/discount-policy`(로그인 없이). \
			실제 할인 금액은 주문서 미리 계산 `POST /api/v1/orders/preview`가 정합니다.
			- **배송지 관리:** 목록 `GET /api/v1/me/addresses`, 등록 `POST /api/v1/me/addresses`, \
			수정 `PUT /api/v1/me/addresses/{addressId}`, 삭제 `DELETE /api/v1/me/addresses/{addressId}`
			- **찜:** 목록 `GET /api/v1/me/wishlist`, 하트 표시용 찜한 상품 ID `GET /api/v1/me/wishlist/product-ids`, \
			등록 `PUT /api/v1/me/wishlist/{productId}`, 해제 `DELETE /api/v1/me/wishlist/{productId}`(여러 번 보내도 200)
			- **알림함:** 목록 `GET /api/v1/me/notifications`, 안 읽은 수 `GET /api/v1/me/notifications/unread-count`, \
			읽음 `PATCH /api/v1/me/notifications/{notificationId}/read`, 모두 읽음 `PATCH /api/v1/me/notifications/read-all`
			- **앱 푸시(앱):** 기기 등록·갱신 `PUT /api/v1/me/push-tokens`(로그인 뒤·앱을 켤 때·토큰이 바뀔 때), \
			해제 `DELETE /api/v1/me/push-tokens/{deviceId}`(로그아웃 전), \
			수신 설정 `GET /api/v1/me/notification-settings`, `PUT /api/v1/me/notification-settings`(광고성 푸시는 마케팅 동의가 있어야 켬)
			- **회원 탈퇴:** 탈퇴할 수 있는지 확인 `GET /api/v1/me/withdrawal-check` → 탈퇴 `DELETE /api/v1/me`
			- **리뷰 쓰기·관리:** 쓸 수 있는 주문 상품 `GET /api/v1/me/reviewable-items` → 사진 올리기(선택) `POST /api/v1/me/uploads` → \
			작성 `POST /api/v1/products/{productId}/reviews`, \
			수정 `PATCH /api/v1/products/{productId}/reviews/{reviewId}`, 삭제 `DELETE /api/v1/products/{productId}/reviews/{reviewId}`
			- **고객센터:** 공지 `GET /api/v1/notices`, `GET /api/v1/notices/{noticeId}`, FAQ `GET /api/v1/faqs`, \
			1:1 문의 접수 `POST /api/v1/support/inquiries`(재전송은 `Idempotency-Key`), 내 문의 목록 `GET /api/v1/support/inquiries`, \
			내 문의 하나 `GET /api/v1/support/inquiries/{inquiryId}`, 답변 전 문의 취소 `DELETE /api/v1/support/inquiries/{inquiryId}`, \
			비회원 문의 조회·취소(문의번호와 접수 때 정한 비밀번호) `POST /api/v1/support/guest-inquiries/lookup`, \
			`POST /api/v1/support/guest-inquiries/cancel`
			- **견적 문의:** 접수(로그인 없이도) `POST /api/v1/quotes`, 내 견적 내역 `GET /api/v1/quotes`
			- **회사소개·약관·정책:** 회사소개 `GET /api/v1/contents/{code}`(`company`, 등록 전에는 200과 빈 `title`·`body`), \
			약관·정책 문서 `GET /api/v1/legal-documents/{type}`(`terms` 이용약관, `privacy` 개인정보 처리방침, `guide` 이용안내, \
			`shipping` 배송 안내), 이전 버전 목록 `GET /api/v1/legal-documents/{type}/versions`
			""";

	/** 웹·앱 공통: 고객 화면을 만들 때 자주 헷갈리는 규칙과 서버에 없는 기능(#233) */
	static final String CUSTOMER_GUIDE = """

			### 화면 연동 안내 (고객)
			화면을 만들 때 자주 헷갈리는 규칙입니다. 아래 규칙은 서버가 판단하므로 화면에서 따로 계산하지 않습니다.

			#### 값 형식
			- ID는 숫자, 금액은 원 단위 정수입니다.
			- 응답의 시각은 서버 시간(한국 시간)이고 시간대 표시가 없습니다(예: `2026-11-28T09:00:00`). \
			이벤트 기간처럼 `+09:00`이 붙는 값은 필드 설명에 적어 두었습니다.
			- 목록은 `page`(0부터)·`size`(최대 100, 더 크면 100으로 처리)로 나누고, 응답은 `content`·`page`·`size`·`totalElements`·`totalPages`입니다.
			- null이 올 수 있는 필드는 설명에 "없으면 null"처럼 적혀 있고, 스키마 타입에도 null이 들어 있습니다(OpenAPI 3.1). \
			그 밖의 필드는 null이 오지 않습니다.

			#### 상품 목록·검색 (`GET /api/v1/products`)
			- 조건: 검색어 `query`, 카테고리 `categoryId`(하위 카테고리 포함), `brand`(여러 개), `minPrice`·`maxPrice`, \
			`certification`(여러 개), `certified`, `excludeSoldOut`
			- 모아 보기 `collection`: `featured`(베스트), `today`(오늘의 상품), `discounted`(할인 상품). \
			홈(`GET /api/v1/home`)에는 할인 영역이 따로 없으므로 `collection=discounted`로 채웁니다.
			- 정렬 `sort`: `recommended`(기본), `newest`, `price_asc`, `price_desc`, `popular`. 평점순은 없습니다.

			#### 가격·옵션·구매 가능 여부
			- 상품의 `price`는 판매 중인 옵션 중 가장 낮은 가격이고, 옵션이 없으면 대표 판매가입니다. 가격대 필터·가격순 정렬·할인 상품도 \
			같은 값을 씁니다(#305). 실제 주문 단가는 고른 옵션의 `skus[].price`이고, 기본가에 더하는 금액이 아니라 \
			최종 가격입니다. `listPrice`가 `price`보다 높으면 할인 전 가격으로 보여 줍니다.
			- `priceVisible`이 false인 상품은 가격이 null이고 주문할 수 없습니다. 견적 문의로 안내합니다.
			- 옵션(SKU)은 이름(`optionName`) 하나뿐이고 옵션 그룹(사이즈·색상을 따로 고르기)은 없습니다. 상세에서는 한 목록으로 \
			보여 주고 `soldOut`인 옵션은 고를 수 없게 합니다. 옵션이 하나면 고르는 칸 없이 그 옵션을 씁니다.
			- 목록에서 바로 담을 때 `optionRequired`가 false면 `defaultSkuId`로 담고, true면 상세로 보냅니다.
			- 구매할 수 있는지는 서버 값으로 판단합니다: 상품 `soldOut`, 장바구니 품목의 `status`(`ORDERABLE`만 주문 가능)와 \
			`orderableCount`. 주문을 만들 때 서버가 재고와 판매 상태를 다시 확인합니다.

			#### 배송
			- 기본 배송비는 쇼핑몰 공통 정책입니다: `GET /api/v1/shipping-policy`(`shippingFee`, `freeShippingThreshold`). \
			상품 상세의 `shippingFeeType`이 `DEFAULT`가 아니면 그 상품은 따로 받습니다(`FREE` 무료, `FIXED` 상품의 `shippingFee`, \
			`CONDITIONAL_FREE` 그 상품 금액이 `freeShippingThreshold` 이상이면 무료, #283). 장바구니·주문서 배송비는 서버가 계산한 \
			`shippingFee`를 그대로 보여 줍니다. 주문서 선택지(배송 요청 문구, 결제 수단)는 `GET /api/v1/checkout/options`입니다.
			- 제주·도서산간 배송지는 추가 배송비가 붙고 무료배송이어도 받습니다(`remoteAreaFeeEnabled`일 때). 주문서에서 배송지를 고르면 \
			`GET /api/v1/shipping-policy/remote-area?zipCode=`로 금액을 받아 배송비에 더해 보여 주고, 주문 상세에는 `shippingFee`에 \
			들어간 금액이 `remoteAreaFee`로 따로 나옵니다. 반품·교환 배송비는 배송비 정책의 `returnShippingFee`·`exchangeShippingFee`입니다.
			- 상품마다 있는 배송 정보는 배송비 방식(위), 배송 예정 안내 `shippingEstimate`, 원산지 `countryOfOrigin`입니다. \
			null이면 그 칸을 숨깁니다.
			- 상품 상세의 구매 안내(배송·교환·반품 안내) 칸은 쇼핑몰 공통 문서 `GET /api/v1/legal-documents/shipping`의 `body`로 \
			채웁니다. 상품별 안내는 없고, 등록하기 전에는 404(`LEGAL_DOCUMENT_NOT_FOUND`)이므로 숨깁니다.

			#### 장바구니 → 주문 → 결제 → 취소
			1. 장바구니는 서버에 저장합니다(로그인 필요): `GET /api/v1/cart`, `POST /api/v1/cart/items`(같은 옵션을 다시 담으면 \
			수량을 더함), `PATCH`·`DELETE /api/v1/cart/items/{skuId}`. 응답은 바뀐 장바구니 전체입니다. \
			담기는 `Idempotency-Key` 헤더(선택)를 받습니다. 담기 버튼을 누를 때마다 새 UUID를 넣으면 응답을 못 받아 다시 보내도 \
			24시간 안에는 수량을 한 번만 더하고 지금 장바구니를 돌려줍니다(`Idempotency-Replayed: true`).
			2. 주문: `POST /api/v1/orders`에 품목(`skuId`, `quantity`, 상품 쿠폰 `memberCouponId`)과 배송지, 주문 쿠폰(`memberCouponId`)·\
			적립금(`pointsToUse`)을 보냅니다. 주문 버튼을 누를 때마다 새 UUID를 `Idempotency-Key` 헤더에 넣습니다. 금액은 서버가 계산합니다.
			3. 결제: 응답의 `orderNo`·`orderName`·`amount`를 토스페이먼츠 결제창의 `orderId`·`orderName`·`amount`에 그대로 넣습니다. \
			결제 수단은 결제창에서 고르고 서버로 보내지 않습니다. 금액은 상품 금액(옵션 판매가 × 수량 합계) - 할인(사업자 회원·쿠폰·첫 구매) \
			- 적립금 + 배송비입니다. \
			성공 주소로 돌아오면 `POST /api/v1/payments/confirm`에 `paymentKey`·`orderId`·`amount`를 보냅니다.
			4. 결과는 `GET /api/v1/orders/{orderNo}`의 `status`로 봅니다(가상계좌는 입금 전까지 `WAITING_DEPOSIT`). \
			결제가 끝나거나 가상계좌가 발급되면 주문한 옵션은 장바구니에서 빠집니다. 결제하지 않은 주문은 `expiresAt`이 지나면 만료됩니다.
			5. 취소 버튼은 `cancellable`이 true일 때만 보여 주고, `POST /api/v1/orders/{orderNo}/cancel`로 전액 취소합니다. \
			부분 취소는 없습니다. 쓴 적립금은 취소하거나 결제하지 않고 만료된 주문에서 돌려받습니다. 쿠폰은 결제 전에 끝난 주문이면 늘, \
			결제한 주문을 취소하면 쿠폰 설정(`GET /api/v1/discount-policy`의 `coupon.restoreOnCancel`)대로 돌려받습니다.
			6. `refundAccountRequired`가 true(가상계좌로 입금까지 끝난 주문)면 환불받을 계좌를 입력받아 취소 본문에 \
			`{"refundAccount":{"bankCode":"88","accountNumber":"110123456789","holderName":"홍길동"}}`로 보냅니다. \
			은행 선택지는 `GET /api/v1/refund-banks`(로그인 없이)이고 고른 은행의 `code`를 `bankCode`로 보냅니다. \
			다른 결제 수단은 본문 없이 보냅니다. 예금주를 미리 확인하려면 `POST /api/v1/orders/{orderNo}/refund-account/verify` \
			→ `valid`를 씁니다(503이면 확인 없이 취소를 보냄: `BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED`는 확인 버튼을 숨기고, \
			`BANK_ACCOUNT_VERIFICATION_UNAVAILABLE`은 은행 점검 시간). \
			계좌가 틀리면 400 `REFUND_ACCOUNT_HOLDER_MISMATCH`·`REFUND_ACCOUNT_INVALID`이고 주문은 그대로이니 다시 입력받습니다.

			#### 취소·반품·교환 신청 (#258)
			- `POST /api/v1/orders/{orderNo}/claims`에 `type`(`CANCEL` 취소, `RETURN` 반품, `EXCHANGE` 교환)·`reason`·`description`과 \
			품목(`items[].orderItemId`는 주문 상세 `items[].id`, 수량은 `quantity - returnedQuantity`까지)을 보냅니다. \
			주문마다 처리 중인 신청은 하나입니다(409 `CLAIM_IN_PROGRESS`).
			- 취소 신청은 배송 전 주문 전체이고 `items`를 빼도 됩니다. 결제 뒤(`cancellable`이 true)에는 신청 없이 바로 취소할 수도 있습니다.
			- 반품·교환은 배송중·배송완료 주문에서 `returnMethod`(`PICKUP` 방문 회수, `DIRECT` 직접 발송)와 `returnAddress`를 함께 보냅니다.
			- 교환은 품목마다 `exchangeSkuId`로 받을 옵션을 고를 수 있습니다(상품 상세 `skus` 중 가격이 같은 판매 중 옵션, 없으면 같은 옵션). \
			맞지 않으면 400(`CLAIM_EXCHANGE_OPTION_INVALID`), 그 옵션의 재고가 모자라면 409(`CLAIM_EXCHANGE_OUT_OF_STOCK`)입니다.
			- `refundAccountRequired`가 true인 주문의 반품과 결제 뒤 취소는 `refundAccount`를 함께 보냅니다(형식은 위 취소와 같음).
			- 사진은 먼저 고객 업로드 `POST /api/v1/me/uploads?purpose=CLAIM`(로그인 필요, JPEG·PNG·GIF·WEBP, 5MB 이하)으로 한 장씩 올리고, \
			받은 `fileKey`를 `attachments[].fileKey`에 `fileName`·`mimeType`·`sizeBytes`와 함께 넣습니다(첨부는 최대 5개). \
			내가 `purpose=CLAIM`으로 올렸고 아직 쓰지 않은 `fileKey`만 올린 뒤 23시간(기본값) 안에 붙일 수 있고, 아니면 400 \
			`UPLOAD_FILE_KEY_INVALID`이니 다시 올립니다(리뷰용으로 올린 사진은 붙일 수 없습니다). \
			증빙 사진은 비공개로 저장되어(#286) 업로드 응답과 신청 내역의 `url`이 `urlExpiresAt`까지(기본 10분)만 쓸 수 있는 임시 주소입니다. \
			주소를 저장하지 말고, 만료되면 신청 내역을 다시 조회해 새 주소를 받습니다. \
			`fileKey` 없이 보낸 첨부는 예전처럼 파일 정보만 저장하고 `url`은 null입니다. \
			관리자 전용 `POST /api/v1/uploads`는 쓰지 않습니다. 클레임 요청에는 CAPTCHA가 필요하지 않고 CAPTCHA challenge API도 없습니다.
			- 직접 발송이면 보낸 뒤 `PUT /api/v1/me/claims/{claimId}/return-invoice`로 택배사·송장번호를 넣습니다. \
			방문 회수 송장(`returnCourier`·`returnTrackingNumber`)과 교환 상품 송장(`exchangeCourier`·`exchangeTrackingNumber`)은 \
			관리자가 넣고 신청 내역에 보입니다.
			- 접수(`REQUESTED`) 상태면 `POST /api/v1/me/claims/{claimId}/withdraw`로 철회합니다(`WITHDRAWN`, 다시 신청할 수 있음). \
			처리 중이면 409(`CLAIM_WITHDRAW_NOT_ALLOWED`)이니 고객센터 안내를 보여 줍니다.
			- 진행은 `GET /api/v1/me/claims?orderNo=`의 `status`(`REQUESTED` 접수, `PROCESSING` 처리 중, `COMPLETED` 완료, \
			`REJECTED` 거절, `WITHDRAWN` 철회)로 봅니다. 반품 환불은 관리자가 완료할 때 정해집니다: 반품 상품 금액에서 할인·적립금 몫을 \
			뺀 금액을 결제 수단으로(`refundAmount`), 적립금 몫은 적립금으로(`refundPoints`) 돌려주고, 고객 사유면 반품 배송비(`shippingFee`)를 \
			뺍니다. 이 금액들은 완료 전에는 0입니다. 반품한 수량은 주문 상세 `items[].returnedQuantity`에 나옵니다.

			#### 할인·쿠폰·적립금 (#256, #283)
			- 쿠폰은 상품 쿠폰(`couponType` `PRODUCT`, 주문 상품 하나에 한 장, `items[].memberCouponId`)과 주문 쿠폰(`ORDER`, 주문에 \
			한 장, `memberCouponId`)입니다. `targetType`이 `PRODUCTS`·`CATEGORIES`면 `productIds`·`categoryIds`(하위 카테고리 포함) \
			상품에만 씁니다. 정률은 쿠폰을 쓸 금액 × %(원 단위 버림, `maxDiscountAmount`까지)이고, `minOrderAmount`는 할인 전 금액(상품 \
			쿠폰은 그 옵션, 주문 쿠폰은 대상 상품 합계)으로 봅니다.
			- 할인 순서는 사업자 회원 할인 → 상품 쿠폰 → 주문 쿠폰 → 첫 구매 할인 → 적립금이고, 뒤 할인은 앞에서 깎인 뒤 남은 금액에 \
			적용합니다. 사업자 회원 할인(승인한 사업자 회원)과 첫 구매 할인(결제한 주문이 없는 회원)은 서버가 넣고 결제 금액을 100원 \
			아래로 깎지 않습니다. 규칙은 `GET /api/v1/discount-policy`이고, 쿠폰 설정에서 막은 조합은 409(`COUPON_NOT_COMBINABLE`·\
			`COUPON_WITH_POINTS_NOT_ALLOWED`)입니다. 주문서를 연 뒤 다른 주문이 먼저 첫 구매 할인을 받았으면 주문이 409\
			(`FIRST_PURCHASE_DISCOUNT_UNAVAILABLE`)이니 미리 계산을 다시 불러 금액을 보여 줍니다.
			- 무료배송과 배송비는 할인·적립금을 빼기 전 상품 금액으로 정합니다(`GET /api/v1/checkout/options`의 `freeShippingScope`가 `all`).
			- 적립금은 할인 후 상품 금액까지 쓰고(배송비에는 못 씀), 쿠폰·적립금을 쓴 결제 금액은 100원 이상이어야 합니다 \
			(`ORDER_PAYMENT_AMOUNT_TOO_SMALL`). "모두 사용"은 `POST /api/v1/orders/preview`의 `maxUsablePoints`를 씁니다.
			- 주문서 쿠폰 고르기는 `POST /api/v1/orders/preview`의 `availableCoupons`(쓸 수 있는지 `applicable`, 까닭 \
			`unavailableReason`, 쓸 수 있는 옵션 `applicableSkuIds`, 한 장만 쓸 때 할인 `expectedDiscountAmount`)로 그리고, 할인 내역은 \
			`couponDiscountAmount`·`businessDiscountAmount`·`firstPurchaseDiscountAmount`와 옵션별 `items[]`입니다. \
			받은 쿠폰의 `id`(`availableCoupons[].memberCouponId`)를 보냅니다. \
			자동 발급 쿠폰은 내 쿠폰·받을 수 있는 쿠폰을 열 때 발급되고, 받기 쿠폰은 `GET /api/v1/me/coupons/offers`에서 \
			`issueMethod`가 `DOWNLOAD`인 것을 `POST /api/v1/me/coupons/{couponId}/download`로 받습니다. 코드 쿠폰(`CODE`)은 \
			코드를 입력받아 `POST /api/v1/me/coupons/redeem`으로 등록합니다.
			- 적립금 잔액은 `GET /api/v1/me`의 `pointBalance`, 내역은 `GET /api/v1/me/points`입니다. 구매 적립과 자동 소멸은 아직 없습니다.

			#### 회원
			- 내 정보 `GET /api/v1/me`: `joinedAt`(가입 시각), `hasPassword`(false면 카카오·구글로만 가입), `marketingAgreed`, \
			`pointBalance`(적립금). \
			마케팅 수신 동의·철회는 `PUT /api/v1/me/marketing-consent`입니다.
			- 카카오·구글 연결 `POST /api/v1/me/social-accounts/{provider}`: 다른 회원에 연결된 계정이면 409 `SOCIAL_ACCOUNT_IN_USE`, \
			같은 제공자의 다른 계정을 이미 연결했으면 409 `SOCIAL_ALREADY_LINKED`(먼저 연결 끊기)입니다. 카카오·구글이 확인해 주지 않으면 \
			400 `SOCIAL_LINK_FAILED`이니 로그인 화면으로 보내지 말고 연결하기를 처음부터 다시 하게 합니다.
			- 이메일(아이디) 찾기 `POST /api/v1/auth/find-email`은 가입한 휴대폰으로 알림톡을 보내고, 응답은 계정 유무와 상관없이 같습니다. \
			비밀번호 찾기는 이메일 인증번호(`POST /api/v1/auth/password-reset` → `/api/v1/auth/password-reset/confirm`)입니다.
			- 이메일 중복 확인 API는 없습니다(계정이 있는지 드러내지 않습니다). 가입 요청이 `409 EMAIL_ALREADY_EXISTS`면 그때 안내합니다.
			- 탈퇴: `GET /api/v1/me/withdrawal-check`로 탈퇴할 수 있는지 확인한 뒤 `DELETE /api/v1/me`(비밀번호, 사유)를 보냅니다.
			- 리뷰는 `GET /api/v1/me/reviewable-items`의 `orderItemId`로 쓰고, 내 리뷰는 고치거나 지울 수 있습니다. \
			사진 리뷰는 `POST /api/v1/me/uploads`로 올린 `fileKey`를 작성 요청의 `imageKeys`(최대 5장)로 보내고, 응답·목록의 `images[]`로 \
			보여 줍니다(수정 요청으로는 사진을 바꾸지 않음). 사진 리뷰 수는 리뷰 요약의 `photoReviewCount`입니다. \
			다른 사람의 리뷰는 `POST /api/v1/products/{productId}/reviews/{reviewId}/reports`(`reason`, `detail`)로 신고합니다. \
			같은 리뷰를 다시 신고하면 409 `REVIEW_REPORT_DUPLICATED`, 내 리뷰는 400 `REVIEW_REPORT_OWN_REVIEW`입니다. \
			상품 문의와 1:1 문의는 답변 전에만 지울 수 있습니다(답변 뒤에는 409). 1:1 문의는 목록과 하나씩 보기(`GET /api/v1/support/inquiries/{inquiryId}`)가 있습니다.

			#### 서버에 없는 기능 (real 모드에서는 숨깁니다)
			일부 상품만 취소(받은 뒤 반품으로 신청), \
			구매 적립·적립금 자동 소멸, 전액을 쿠폰·적립금으로 내는 0원 결제, \
			옵션 그룹(다중 옵션), 상품별 배송 방식·구매 안내(공통 안내는 위 배송 문서), 평점순 정렬, 리뷰 사진 바꾸기, 내가 쓴 리뷰·상품 문의만 모아 보기, \
			연락처 변경·본인인증, 문자 인증번호·휴대폰 본인인증으로 계정 찾기, 택배사 실시간 배송 추적(주문 상세의 택배사·송장번호로 \
			택배사 조회 화면을 엽니다). 최근 본 상품은 서버에 저장하지 않으므로 화면 저장소에 둡니다. 없는 값을 만들어 보여 주지 않습니다.
			""";

	/** 관리자: 메뉴별 관리자 API 목록. 그룹의 모든 API가 이 목록에 있어야 한다(OpenApiDocsTests). */
	static final String ADMIN_API_INDEX = """

			### 화면별 API 목록 (관리자)
			관리자 API는 모두 여기 있습니다. 메뉴에 맞는 API가 안 보이면 없다고 판단하기 전에 맨 아래 "서버에 없는 기능"을 확인합니다.

			- **로그인·세션:** 로그인은 웹 로그인 `POST /api/v1/auth/login`(웹 API 문서, #252). OTP(보류 중) 등록 \
			`POST /api/v1/admin/auth/mfa/setup`, \
			OTP 확인 `POST /api/v1/admin/auth/mfa/verify`, 재발급 `POST /api/v1/admin/auth/refresh`, \
			로그아웃 `POST /api/v1/admin/auth/logout`, 새로 고침 뒤 관리자 정보 복원 `GET /api/v1/admin/me`
			- **대시보드:** `GET /api/v1/admin/dashboard`
			- **상품:** 목록 `GET /api/v1/admin/products`, 상세 `GET /api/v1/admin/products/{productId}`, \
			등록 `POST /api/v1/admin/products`, 수정 `PATCH /api/v1/admin/products/{productId}`, \
			삭제 `DELETE /api/v1/admin/products/{productId}`. 이미지는 등록·수정 요청에 파일로 같이 보냅니다(#285): \
			multipart로 `request`(상품 정보 JSON, 파트 Content-Type `application/json`)와 `images`(파일 최대 10장, 보낸 순서가 갤러리 순서이고 \
			첫 장이 대표 이미지)를 보내면 응답 `imageUrl`·`images[].url`로 주소가 옵니다. 수정에 `images`를 보내면 갤러리를 통째로 바꾸고, \
			보내지 않으면 이미지는 그대로입니다. 이미지 없이 보낼 때는 JSON 본문도 됩니다. \
			이미지 주소(`imageUrl`·`images`)를 JSON에 넣으면 400입니다(#305).
			- **옵션·재고:** 추가 `POST /api/v1/admin/products/{productId}/skus`, \
			이름·가격 수정 `PATCH /api/v1/admin/products/{productId}/skus/{skuId}`, \
			판매 중지 `DELETE /api/v1/admin/products/{productId}/skus/{skuId}`, \
			재고 조정 `POST /api/v1/admin/products/{productId}/skus/{skuId}/stock-adjustments`
			- **이미지 업로드:** 관리자 Bearer 인증 후 서버로 올리기 `POST /api/v1/uploads`, 또는 S3 직접 올리기 `POST /api/v1/uploads/presigned-url` → \
			올린 뒤 `POST /api/v1/uploads/complete`. JPEG·PNG·GIF·WEBP만, 5 MiB 이하이며 서버가 실제 이미지 형식·디코딩·크기를 확인합니다. \
			서버가 UUID 파일명·확장자를 정하고 공개 URL을 반환합니다. 이 API는 관리자 토큰만 받습니다. \
			상품 이미지는 상품 등록·수정에, 배너 이미지는 배너 칸 API에 파일로 바로 보내고(#285), 이 API는 주소를 받는 곳(브랜드 로고·팝업·홈 화면 등)에 씁니다. \
			구매자 사진(리뷰·취소·반품·교환 신청)은 고객 API `POST /api/v1/me/uploads`(회원 토큰)로 따로 올립니다. \
			신청 증빙 사진은 비공개라(#286) 관리자 신청 목록·상세의 `attachments[].url`이 `urlExpiresAt`까지(기본 10분)만 쓸 수 있는 임시 주소입니다. \
			만료되면 신청을 다시 조회합니다.
			- **카테고리:** 목록 `GET /api/v1/admin/categories`, 등록 `POST /api/v1/admin/categories`, \
			수정 `PATCH /api/v1/admin/categories/{categoryId}`, 삭제 `DELETE /api/v1/admin/categories/{categoryId}`. \
			상품 수는 목록·수정 응답의 `productCount`(바로 속한 상품)·`totalProductCount`(하위 카테고리 포함)이며 삭제한 상품은 세지 않습니다.
			- **브랜드:** 목록 `GET /api/v1/admin/brands`, 등록 `POST /api/v1/admin/brands`, 수정 `PUT /api/v1/admin/brands/{brandId}`, \
			삭제 `DELETE /api/v1/admin/brands/{brandId}`
			- **발주처:** 목록 `GET /api/v1/admin/suppliers`, 등록 `POST /api/v1/admin/suppliers`, \
			수정 `PUT /api/v1/admin/suppliers/{supplierId}`, 삭제 `DELETE /api/v1/admin/suppliers/{supplierId}`. \
			수집 마감 기한은 발주처의 `orderDeadlineDays`(1~14일, 기본 2)입니다. 모든 발주처가 자동 발주라 `autoOrderEnabled`는 \
			늘 true이고, 요청에 보낸 값은 무시합니다(#314). \
			주소는 `postalCode`·`address1`·`address2`로 나눠 보내고(#313), 나눠 적지 않은 기존 발주처는 셋 다 null이고 한 줄 `address`만 있습니다.
			- **발주 관리:** 발주처별 수집 묶음 `GET /api/v1/admin/purchase-orders`(발주처·단계·주문 상태·주문일·검색어로 조회), \
			발주 재전송 `POST /api/v1/admin/purchase-orders/resend`, \
			발주 전송 표시 `POST /api/v1/admin/purchase-orders/mark-sent`
			- **주문:** 목록 `GET /api/v1/admin/orders`, 상세 `GET /api/v1/admin/orders/{orderId}`, \
			상태 변경·송장 등록 `PATCH /api/v1/admin/orders/{orderId}`, 취소 `POST /api/v1/admin/orders/{orderId}/cancel` \
			(환불 계좌 은행 목록은 고객 API `GET /api/v1/refund-banks`)
			- **취소·반품·교환:** 목록 `GET /api/v1/admin/claims`, 상세 `GET /api/v1/admin/claims/{claimId}`, \
			처리 중·거절·메모·송장 `PATCH /api/v1/admin/claims/{claimId}`, \
			반품 환불 예정 금액 `GET /api/v1/admin/claims/{claimId}/refund-preview`, \
			완료(취소·반품 환불·교환) `POST /api/v1/admin/claims/{claimId}/complete`
			- **회원:** 목록 `GET /api/v1/admin/users`(`keyword`는 이메일·이름의 일부 또는 정확한 회원 ID), 상세 `GET /api/v1/admin/users/{userId}`, \
			정지·해제 `PATCH /api/v1/admin/users/{userId}/status`, 역할 변경 `PATCH /api/v1/admin/users/{userId}/role`, \
			사업자 회원 승인·반려 `PATCH /api/v1/admin/users/{userId}/business`(확인할 신청은 목록의 `businessStatus=PENDING`), \
			관리자 OTP 초기화 `DELETE /api/v1/admin/users/{userId}/mfa`(SUPER_ADMIN만 다른 ADMIN을 초기화, 자기 자신·USER·SUPER_ADMIN 대상 금지; Refresh·Access 세션 무효화; ADMIN_MFA_REQUIRED=true이면 다음 로그인에서 재등록)
			- **1:1 문의:** 목록 `GET /api/v1/admin/inquiries`, 상세 `GET /api/v1/admin/inquiries/{inquiryId}`, \
			답변·메모 `PATCH /api/v1/admin/inquiries/{inquiryId}`
			- **상품 문의:** 목록 `GET /api/v1/admin/product-questions`, 상세 `GET /api/v1/admin/product-questions/{questionId}`, \
			답변·메모 `PATCH /api/v1/admin/product-questions/{questionId}`
			- **리뷰:** 목록 `GET /api/v1/admin/reviews`, 숨기기·답변·메모 `PATCH /api/v1/admin/reviews/{reviewId}`, \
			신고 목록(`status`: `RECEIVED` 접수, `RESOLVED` 처리 완료, `REJECTED` 반려) `GET /api/v1/admin/review-reports`, \
			신고 처리 상태·메모 `PATCH /api/v1/admin/review-reports/{reportId}`. 신고만으로 리뷰가 숨겨지지 않으니 \
			숨길 리뷰는 리뷰 `PATCH`로 숨깁니다.
			- **견적 문의:** 목록 `GET /api/v1/admin/quotes`, 처리 상태 변경 `PATCH /api/v1/admin/quotes/{quoteId}`
			- **공지:** 목록 `GET /api/v1/admin/notices`, 등록 `POST /api/v1/admin/notices`, 수정 `PATCH /api/v1/admin/notices/{noticeId}`, \
			삭제 `DELETE /api/v1/admin/notices/{noticeId}`
			- **FAQ:** 목록 `GET /api/v1/admin/faqs`, 등록 `POST /api/v1/admin/faqs`, 수정 `PATCH /api/v1/admin/faqs/{faqId}`, \
			삭제 `DELETE /api/v1/admin/faqs/{faqId}`
			- **홈 편성:** `GET /api/v1/admin/home`, `PUT /api/v1/admin/home`
			- **히어로 슬라이드(홈 맨 위, 최대 5장):** 목록 `GET /api/v1/admin/home/hero-slides`, \
			등록 `POST /api/v1/admin/home/hero-slides`(multipart `request` + `image` 파일), \
			수정 `PUT /api/v1/admin/home/hero-slides/{slideId}`(multipart, `image`는 바꿀 때만), \
			삭제 `DELETE /api/v1/admin/home/hero-slides/{slideId}`. `request`는 상단 문구 `eyebrow`, 대표 문구 `title`(줄 배열), \
			상세 문구 `description`, 버튼 문구 `ctaLabel`, 버튼 이동 경로 `destination`이고 고객 홈 `heroSlides`로 나갑니다.
			- **배너(1~3번 칸 고정, #285):** 칸 목록 `GET /api/v1/admin/banners`(늘 3개, 이미지 없는 칸은 `imageUrl` null), \
			칸 바꾸기 `PUT /api/v1/admin/banners/{slot}`(multipart `request` {대표 문구 `title`, 상세 문구 `description`} + `image` 파일, \
			이미지를 바꾸지 않으면 `image` 없이). 배너 등록·삭제와 순서·노출·이동 주소는 없고, \
			고객 홈 `banners`에는 이미지를 올린 칸만 칸 번호(`slot`) 순서로 `imageUrl`·`title`·`description`과 함께 나옵니다.
			- **팝업:** 목록 `GET /api/v1/admin/popups`, 등록 `POST /api/v1/admin/popups`, 수정 `PUT /api/v1/admin/popups/{popupId}`, \
			삭제 `DELETE /api/v1/admin/popups/{popupId}`. 표시 방식 `displayMode`(#313)가 `IMAGE_ONLY`면 사진만 보이고 `imageUrl`이 필수이며, \
			`title`·`body`를 빼면 저장된 글을 그대로 보관합니다. `IMAGE_WITH_TEXT`면 글을 함께 보이고, 사진이 없으면 `title`·`body`가 둘 다 필수입니다.
			- **이벤트:** 목록 `GET /api/v1/admin/events`, 등록 `POST /api/v1/admin/events`, 수정 `PUT /api/v1/admin/events/{eventId}`, \
			삭제 `DELETE /api/v1/admin/events/{eventId}`
			- **추천 검색어:** `GET /api/v1/admin/search/recommended-keywords`, `PUT /api/v1/admin/search/recommended-keywords`
			- **배송비 정책:** `GET /api/v1/admin/shipping-policy`, `PUT /api/v1/admin/shipping-policy`
			- **할인 설정(사업자 회원·첫 구매):** `GET /api/v1/admin/discount-policy`, `PUT /api/v1/admin/discount-policy`
			- **쿠폰 설정(함께 쓰기·취소·반품 때 돌려주기):** `GET /api/v1/admin/coupon-policy`, `PUT /api/v1/admin/coupon-policy`
			- **쿠폰:** 목록 `GET /api/v1/admin/coupons`, 등록 `POST /api/v1/admin/coupons`, \
			수정(중지·재개 포함) `PUT /api/v1/admin/coupons/{couponId}`, 삭제 `DELETE /api/v1/admin/coupons/{couponId}`, 고른 회원에게 발급 `POST /api/v1/admin/coupons/{couponId}/issues`
			- **적립금:** 내역(회원별 `memberId`) `GET /api/v1/admin/points`, 지급·차감 `POST /api/v1/admin/points`. \
			POST는 `Idempotency-Key` 헤더(ASCII 영문·숫자·`._:-`, 1~128자)가 필수이며 원장 변경과 함께 저장하고 7일간 관리자 ID·이 API별로 보관합니다. \
			최초 성공은 201과 `Idempotency-Replayed: false`, 같은 키·같은 요청을 7일 안에 재전송하면 원래 원장 결과를 201과 `Idempotency-Replayed: true`로 돌려줍니다. \
			같은 키·다른 본문은 409 `IDEMPOTENCY_KEY_CONFLICT`입니다. 응답을 받지 못했으면 7일 안에 같은 키·본문으로 재시도하고, 새 작업에는 새 UUID 키를 씁니다. \
			7일이 지나면 재전송 보호가 끝나 같은 키가 새 작업으로 처리될 수 있습니다. 보존 기록은 매일 04:35(Asia/Seoul)에 정리합니다. \
			결과를 모를 때 다시 보내기 전에 키로 처리 여부를 확인하려면 `GET /api/v1/admin/points/idempotency-keys/{idempotencyKey}` \
			(내가 보낸 키만, 없거나 7일이 지났으면 404 `IDEMPOTENCY_KEY_NOT_FOUND`)입니다.
			회원의 지금 잔액은 회원 상세의 `pointBalance`
			- **사업자 정보(푸터):** `GET /api/v1/admin/company`, `PUT /api/v1/admin/company`
			- **약관·정책 문서(이용약관·개인정보 처리방침·이용안내·배송 안내):** 종류별 최신 `GET /api/v1/admin/legal-documents`, \
			버전 목록 `GET /api/v1/admin/legal-documents/{type}/versions`, 등록·수정 `PUT /api/v1/admin/legal-documents/{type}`
			- **고정 콘텐츠(회사소개):** 목록 `GET /api/v1/admin/contents`, 하나 `GET /api/v1/admin/contents/{code}`, \
			저장 `PUT /api/v1/admin/contents/{code}`
			- **감사 로그:** `GET /api/v1/admin/audit-logs`
			""";

	/** 관리자 화면을 만들 때 자주 헷갈리는 규칙과 서버에 없는 기능(#233) */
	static final String ADMIN_GUIDE = """

			### 화면 연동 안내 (관리자)
			#### 로그인
			- 관리자도 웹 로그인(`POST /api/v1/auth/login`)을 씁니다. 앱 로그인과 카카오·구글 로그인은 관리자 계정을 받지 않습니다.
			- 화면을 새로 고치면 `POST /api/v1/admin/auth/refresh`로 토큰을 받고 `GET /api/v1/admin/me`로 관리자 정보\
			(`id`, `email`, `name`, `role`: `ADMIN`·`SUPER_ADMIN`, `status`)를 복원합니다.

			#### 상품 상태
			- 판매와 노출을 `status` 하나로 관리합니다: `ON_SALE`(보이고 주문 가능), `SOLD_OUT`(보이지만 품절 표시, 주문 불가), \
			`HIDDEN`(고객에게 안 보임, 상세는 404).
			- 삭제는 `DELETE /api/v1/admin/products/{productId}`이고 상태가 `DELETED`가 되어 목록 기본값에서 빠집니다. \
			등록·수정 요청에 `DELETED`를 보내면 400입니다.
			- "숨김이면서 품절" 같은 조합은 없습니다. 숨겼던 상품을 다시 보이게 할 때 `ON_SALE`이나 `SOLD_OUT`을 고릅니다.
			- 금액은 늘 보이는 것이 기본입니다(#313). 등록·수정에서 `priceVisible`을 빼면 true로 저장하고, false를 보낸 상품만 \
			고객에게 금액을 숨기고 주문 대신 견적 문의를 받습니다.

			#### 가격·옵션·재고
			- `basePrice`는 대표 판매가로 옵션이 없는 상품의 가격입니다. 판매 중인 옵션이 있으면 고객 화면의 `price`·가격대 필터·가격순 정렬·할인 판정은 \
			가장 낮은 옵션 가격을 씁니다(#305). `listPrice`는 정가(판매가보다 높으면 할인 표시)입니다. \
			주문 단가는 옵션(SKU)의 `price`(기본가 대비 추가금이 아니라 최종 단가)입니다. `priceVisible`이 false면 고객 응답에서 가격은 null입니다.
			- 옵션 사진은 `skus[].imageUrl`(#313)입니다. `POST /api/v1/uploads`가 돌려준 주소만 받고(다른 주소는 400 `INVALID_IMAGE_URL`), \
			옵션 수정에서 빼면 그대로 두고 null을 보내면 지웁니다. 사진이 없는 옵션은 null입니다.
			- 옵션은 이름(`optionName`) 하나뿐이고 옵션 그룹은 없습니다. 사이즈·색상 조합은 "블랙 / L"처럼 이름에 씁니다.
			- 고객 상세 `skus`에는 판매 중(`active`) 옵션만 나오며 `skus[].soldOut`은 해당 SKU 재고가 0 이하인지입니다. 상품 `soldOut`은 관리자가 품절로 지정했거나 판매 중 SKU가 전부 품절일 때 true입니다. \
			주문 가능 여부는 서버가 다시 확인하고 주문 생성 시 재고를 예약 차감합니다. 결제 대기 만료·취소가 완료되면 재고를 복구합니다. 관리자는 비활성 옵션까지 볼 수 있고 `stock`은 현재 수량입니다.
			- 상품별 배송 예정 문구는 `shippingEstimate`, 상품별 배송비는 `shippingFeeType`·`shippingFee`·`freeShippingThreshold`입니다\
			(아래 배송). 상품별 구매 안내와 배송 방식 필드는 없습니다.
			- 옵션 추가는 `POST /api/v1/admin/products/{productId}/skus`, 이름·가격 수정은 `PATCH …/skus/{skuId}`, \
			삭제는 `DELETE …/skus/{skuId}`입니다. 삭제는 주문 기록 때문에 지우지 않고 판매를 멈춥니다(`active: false`).
			- 재고는 조정 API로만 바꿉니다: `POST /api/v1/admin/products/{productId}/skus/{skuId}/stock-adjustments`에 \
			`delta`(입고는 양수, 파손·분실은 음수)와 `reason`. 목록에는 `skuCount`·`totalStock`, 옵션별 재고는 상세의 `skus[].stock`입니다.

			#### 주문
			- 상태 변경(`PATCH /api/v1/admin/orders/{orderId}`)은 ADMIN·SUPER_ADMIN 전용입니다. 허용 전이와 영향은 아래와 같습니다.
			| 현재 상태 | 허용 목표 상태 | 송장 | 환불·재고·혜택 영향 |
			|---|---|---|---|
			| PAID | PREPARING | 불필요 | 없음 |
			| PREPARING | SHIPPED | 택배사·송장번호 필수 | 없음 |
			| SHIPPED | DELIVERED | 불필요 | 없음 |
			| 나머지 상태 | 없음 | 등록 불가 | 없음 |
			PENDING·PAYMENT_PROCESSING·WAITING_DEPOSIT·CANCEL_REQUESTED·DELIVERED·CANCELED·EXPIRED는 이 API로 상태를 바꿀 수 없습니다. \
			전이를 건너뛰거나 되돌리면 409(`INVALID_ORDER_STATUS`)입니다. 취소 처리 중(`CANCEL_REQUESTED`)인 주문을 `SHIPPED`로 바꾸거나 \
			고객 취소 신청 처리 중 배송을 시작하면 409(`ORDER_CANCEL_CLAIM_PENDING`)이니 취소·신청을 먼저 끝냅니다. \
			현재 상태와 같은 `status`는 아무것도 바꾸지 않고 200입니다. \
			`SHIPPED` 전이에 필요한 송장이 없으면 400 `INVOICE_REQUIRED`입니다. 송장·메모 변경은 결제·재고에 영향을 주지 않습니다.
			- 관리자 취소 `POST /api/v1/admin/orders/{orderId}/cancel`은 ADMIN·SUPER_ADMIN 전용이고 `reason`이 필요합니다. 허용 상태는 `WAITING_DEPOSIT`, `PAID`, `PREPARING`뿐이며 `PENDING`은 409 `CANCEL_NOT_ALLOWED`입니다. \
			`WAITING_DEPOSIT`는 PG 취소 확인 뒤 `EXPIRED`, `PAID`·`PREPARING`은 PG 전액 환불 뒤 `CANCELED`가 됩니다. \
			모두 주문 생성 때 예약한 재고와 사용 적립금을 복구하고, 쿠폰은 결제 전 주문이면 늘, 결제한 주문이면 쿠폰 설정의 \
			`restoreOnCancel`대로 돌려주며, 결제 완료 주문은 판매 수량도 줄입니다. 일부 취소는 지원하지 않습니다. \
			PG 응답이 불명확하면 `CANCEL_REQUESTED`로 유지하고 202 `CANCEL_PENDING_CONFIRMATION`으로 응답해 보정 작업이 조회·재시도합니다. \
			PG가 확실히 거절하면 취소 전 상태를 복구하고 502 `CANCEL_FAILED`입니다. 배송이 시작된 `SHIPPED`·`DELIVERED`는 \
			409 `CANCEL_NOT_ALLOWED_AFTER_SHIPPING`이니 반품·교환 신청으로 처리합니다. 그 밖의 상태(`CANCEL_REQUESTED`·`CANCELED`·`EXPIRED` 등)는 \
			409 `CANCEL_NOT_ALLOWED`, 없는 주문은 404입니다. 환불·쿠폰·적립금 복구 규칙은 고객 취소와 같습니다. \
			주문 상세의 `discountAmount`는 할인 합계(`couponDiscountAmount` + `businessDiscountAmount` + `firstPurchaseDiscountAmount`), \
			`pointsUsed`는 쓴 적립금, `memberCouponId`는 쓴 주문 쿠폰입니다. 상품 쿠폰과 상품마다 나눈 할인·적립금은 \
			`items[].memberCouponId`·`discountAmount`·`pointsAmount`입니다.
			- 가상계좌로 입금까지 끝난 주문(`refundAccountRequired`가 true)은 고객에게 받은 환불 계좌를 `refundAccount`로 함께 \
			보냅니다(은행 선택지는 `GET /api/v1/refund-banks`). 없으면 400 `REFUND_ACCOUNT_REQUIRED`입니다.
			- 관리자 경로의 `orderId`는 주문 ID(숫자)이고 고객 화면의 `orderNo`(주문번호)와 다릅니다.
			- 품목의 `returnedQuantity`는 반품을 끝낸 수량이고, 모두 반품한 품목은 `status`가 `RETURNED`입니다. 주문 상태는 그대로입니다.

			#### 취소·반품·교환 신청 (#258)
			- 고객 신청은 `REQUESTED`(접수)로 들어옵니다. 회수·검수 중이면 `PATCH`로 `PROCESSING`, 받아 주지 않으면 `REJECTED`로 바꾸고 \
			`adminMemo`(고객에게 안 보임)를 남깁니다. 완료는 `POST /api/v1/admin/claims/{claimId}/complete`로만 합니다. \
			고객이 접수 상태에서 철회하면 `WITHDRAWN`입니다. 한 주문의 신청은 `GET /api/v1/admin/claims?orderNo=`로 봅니다.
			- 취소 신청 완료는 관리자 주문 취소와 같습니다(주문 전체 환불, 적립금 반환, 쿠폰은 쿠폰 설정대로). 고객이 바로 취소하거나 주문이 만료돼도 \
			신청이 완료됩니다. 배송이 시작된 주문이면 409(`CANCEL_NOT_ALLOWED_AFTER_SHIPPING`)이니 거절하고 반품·교환으로 안내합니다. 취소 신청이 처리 중인 주문은 \
			배송중(`SHIPPED`)으로 바꿀 수 없습니다(409 `ORDER_CANCEL_CLAIM_PENDING`).
			- 반품 완료는 결제 수단으로 부분 환불합니다. 할인·적립금은 주문할 때 상품마다 나눈 몫을 반품 수량만큼 붙이고(상품 쿠폰은 그 \
			상품을 반품할 때만, 여러 번 반품하면 마지막 반품이 나머지), 적립금 몫은 적립금으로, 할인 몫(`couponDiscountShare`, 쿠폰·사업자 \
			회원·첫 구매 할인)은 돌려주지 않습니다. 모두 반품하면 쿠폰 설정의 `restoreOnFullReturn`대로 쓴 쿠폰을 되돌립니다. \
			완료 전에 `GET /api/v1/admin/claims/{claimId}/refund-preview?buyerPaysShipping=`로 금액을 미리 봅니다(저장하지 않음).
			- 완료 요청의 `buyerPaysShipping`(기본 true, 단순 변심)이면 반품 배송비를 결제 수단 환불에서, 모자라면 적립금 환불에서 뺍니다. \
			false(상품 불량·오배송)면 빼지 않고, 남은 상품을 모두 반품할 때 처음 배송비도 돌려줍니다. `restock`(기본 true)이면 재고를 되돌립니다.
			- 결과는 상세의 `refundStatus`(`REQUESTED` PG 확인 중, `DONE` 끝남)와 `refundAmount`·`refundPoints`·`shippingFee`·\
			`couponDiscountShare`·`shippingFeeRefund`입니다. 202(`CLAIM_REFUND_PENDING_CONFIRMATION`)면 서버가 5분마다 PG를 확인해 \
			마무리하고, PG가 거절하면 502(`CLAIM_REFUND_FAILED`)이니 다시 완료합니다.
			- 가상계좌 결제는 고객이 신청할 때 보낸 환불 계좌로 돌려줍니다. 다른 계좌로 보내려면 완료 요청에 `refundAccount`를 넣습니다.
			- 교환 완료는 교환으로 보낼 옵션(고객이 고른 `items[].exchangeSkuId`, 없으면 같은 옵션)의 재고를 빼고, `restock`(기본 true, \
			불량이면 false)이면 돌려받은 상품을 재고로 되돌립니다. 보낼 재고가 모자라면 409(`CLAIM_EXCHANGE_OUT_OF_STOCK`)입니다. \
			결제는 그대로이고 고객 사유면 `shippingFee`(교환 배송비)를 받습니다.
			- 송장은 `PATCH`의 `returnCourier`·`returnTrackingNumber`(회수, 반품·교환)와 `exchangeCourier`·`exchangeTrackingNumber` \
			(교환 상품 발송, 교환만)로 넣습니다. 직접 발송 신청은 고객이 회수 송장을 넣습니다. 고객 신청 내역에도 보입니다.

			#### 발주 관리
			- `GET /api/v1/admin/purchase-orders`는 결제가 끝난 주문(`paid`·`preparing`·`shipping`·`delivered`)의 품목을 지금 상품에 연결된 \
			발주처별로 묶어 줍니다. 발주처가 없는 상품의 품목은 `supplierId`가 null인 "발주처 미지정" 묶음에 들어갑니다. \
			결제 전·취소 처리 중·취소·만료 주문과 취소한 품목은 들어오지 않습니다.
			- 조회 조건(#313)은 `supplierId`, `purchaseStage`, `orderStatus`, `orderedFrom`·`orderedTo`(YYYY-MM-DD, 한국 시간, 양 끝 포함), \
			`keyword`(주문번호·상품명·옵션명)이고 모두 만족하는 라인만 줍니다. 조건이 없으면 전체를 줍니다. \
			라인 조건에 맞는 것이 없는 묶음은 빠지고, 수집 창은 조건과 상관없이 발주처의 모든 수집 대상으로 계산합니다.
			- 페이지 매김은 지원하지 않으며, 묶음의 `lines[]`가 주문 품목 상세입니다. 별도 단건 상세 경로는 없습니다. \
			발주 관리 API는 모두 ADMIN·SUPER_ADMIN 전용입니다.
			- 라인 키는 `orderId`·`lineIndex`(주문 안의 품목 순서, 0부터)입니다. `purchaseStage`는 `waiting`(결제완료·상품준비중이고 \
			아직 보내지 않음), `sent`(보냄), `shipping`(배송중), `delivered`(배송완료)이고, `sentAt`은 보내기 전이면 null입니다.
			- 수집 창은 수집 대상(`waiting`) 라인 중 가장 이른 주문 시각(`windowStartedAt`)부터 발주처의 `orderDeadlineDays`일 뒤 \
			(`windowClosesAt`)까지입니다. `windowState`는 마감 전 `waiting`, 마감 뒤 `auto_target`, 수집 대상이 없으면 `empty`입니다. \
			모든 발주처가 자동 발주라 `closed`는 더 나오지 않습니다(#314).
			- 자동 발주(#314): 마감이 지나면 서버가 5분 안에 발주처별로 묶어 `orderChannel`에 따라 이메일이나 팩스로 보냅니다. \
			보내기 직전에 취소된 주문은 빼고, 보낸 라인만 `sentAt`을 기록합니다. 발주처 미지정 라인은 보내지 않으므로 상품에 발주처를 지정해야 합니다.
			- 전송 결과는 라인의 `deliveryStatus`(`sending`·`sent`·`failed`·`unknown`, 보내려 한 적이 없으면 null), `failureReason`, \
			`attemptCount`, `lastAttemptedAt`, `deliveryNumber`(발주서에 적은 번호)에 있습니다. `SEND_REJECTED`는 10분 간격으로 모두 3번까지 \
			서버가 다시 보내고 그 뒤에는 멈춥니다. `EMAIL_NOT_CONFIGURED`·`FAX_NOT_CONFIGURED`·`ORDER_CONTACT_MISSING`은 설정이나 연락처를 채우면 \
			서버가 보냅니다. 멈춘 라인은 새 라인의 마감을 앞당기지 않습니다.
			- `unknown`(`RESULT_UNKNOWN`)은 보내는 중에 응답이 끊겨 갔는지 알 수 없는 라인이라 서버가 다시 보내지 않습니다. 발주번호로 발주처에 확인해 \
			받았으면 발주 전송 표시를, 받지 못했으면 `confirmedNotReceived: true`로 재전송을 부릅니다.
			- 재전송 `POST /api/v1/admin/purchase-orders/resend`는 `supplierId`와 라인 키(500개까지)를 받아 발주서 한 장으로 바로 보냅니다. \
			보내지 못해도 200이고 결과는 `deliveryStatus`·`failureReason`입니다. 건너뛴 이유는 `ALREADY_SENT`·`IN_PROGRESS`·\
			`CONFIRMATION_REQUIRED`·`NOT_FAILED`(아직 보내 보지 않아 마감 때 자동으로 보냄)·`NOT_WAITING`·`SUPPLIER_UNASSIGNED`·\
			`SUPPLIER_MISMATCH`·`NOT_FOUND`입니다.
			- 관리자가 직접 발주했으면 `POST /api/v1/admin/purchase-orders/mark-sent`에 라인 키(500개까지)와 `supplierId`를 보내 발주 전송 표시를 합니다. \
			`waiting` 라인만 `sentAt`을 기록하고(`updated`), 이미 보낸 라인은 다시 기록하지 않고 `skippedLines`에 `ALREADY_SENT`로 돌려주므로 \
			응답을 받지 못했으면 같은 요청을 다시 보내도 됩니다. 그 밖에 건너뛴 이유는 `NOT_WAITING`(서버가 보내는 중인 라인 포함)·`SUPPLIER_UNASSIGNED`·\
			`SUPPLIER_MISMATCH`·`NOT_FOUND`입니다.

			#### 이벤트
			- 진행 상태(`ONGOING`·`UPCOMING`·`ENDED`)는 직접 입력하지 않습니다. 서버가 기간(`startAt`·`endAt`)으로 계산하고, \
			고객 화면에서 내리려면 `visible`을 false로 합니다.

			#### 회원·공지
			- 회원 목록은 `status`(`ACTIVE`, `SUSPENDED`, `WITHDRAWN`)로 나눠 봅니다. 탈퇴 회원은 이메일·이름이 익명화되어 있고, \
			상세에서 탈퇴 사유를 봅니다. 정지·해제는 `PATCH /api/v1/admin/users/{userId}/status`(정지 사유 필수), \
			역할 변경은 최고 관리자만 합니다.
			- 사업자 회원(#283): 회원이 사업자등록번호·상호·대표자 이름으로 신청하면 `businessStatus`가 `PENDING`입니다. \
			사업자등록증을 확인해 `PATCH /api/v1/admin/users/{userId}/business`로 `APPROVED`(승인) 또는 `REJECTED`(반려, 사유 필수)를 \
			보냅니다. 승인한 회원에게만 할인 설정의 사업자 회원 할인을 적용합니다. 사업자등록번호는 회원 상세의 `business`에만 있습니다.
			- 공지는 `publishedAt`으로 예약 게시하고, 목록은 `status`(`PUBLISHED`, `SCHEDULED`, `HIDDEN`)로 나눠 봅니다.

			#### 배송
			- 기본 배송비는 쇼핑몰 공통 정책입니다: `GET`·`PUT /api/v1/admin/shipping-policy`\
			(`shippingFee` 기본 배송비, `freeShippingThreshold` 무료배송 기준 금액, 비우면 무료배송 없음). \
			무료배송 기준은 주문 한 건의 상품 금액 합계(할인·적립금을 빼기 전)이고 배송비는 고객이 냅니다.
			- 상품별 배송비(#283)는 상품 등록·수정의 `shippingFeeType`입니다: `DEFAULT`(기본 정책, 이런 상품끼리 금액을 합쳐 무료배송을 봄), \
			`FREE`(무료), `FIXED`(`shippingFee`), `CONDITIONAL_FREE`(그 상품 금액이 `freeShippingThreshold` 이상이면 무료, 아니면 \
			`shippingFee`). `FIXED`·`CONDITIONAL_FREE`는 같은 상품의 옵션을 묶어 상품마다 한 번 받습니다.
			- 상품마다 입력하는 배송 정보는 배송비(위), 배송 예정 안내(`shippingEstimate`), 원산지(`countryOfOrigin`)입니다. \
			상품별 배송 방식은 없습니다. 배송 방법은 `GET /api/v1/checkout/options`의 `shippingMethods`(지금은 일반 배송 하나)입니다.
			- 배송·교환·반품 안내 본문은 상품마다가 아니라 쇼핑몰 공통 문서 하나입니다: \
			`PUT /api/v1/admin/legal-documents/shipping`(고객은 `GET /api/v1/legal-documents/shipping`).
			- 제주·도서산간 추가 배송비(#254): `remoteAreaFeeEnabled`를 켜면 제주(우편번호 63000~63644)는 `jejuExtraFee`, \
			`islandZipRanges`(택배사의 도서산간 우편번호 범위, 예: `40200-40240, 23100`)에 드는 배송지는 `islandExtraFee`를 \
			배송비에 더합니다. 무료배송이어도 받습니다. 반품·교환 배송비는 `returnShippingFee`·`exchangeShippingFee`, 여러 상품 반품의 \
			배송비를 한 번만 받으려면 `combineReturnShipping`입니다. 이 값들은 `PUT`에서 빼거나 null이면 그대로 둡니다.

			#### 할인·쿠폰·적립금 (#256, #283)
			- 쿠폰 종류 `couponType`: `ORDER`(주문 쿠폰, 주문에 한 장), `PRODUCT`(상품 쿠폰, 주문 상품 하나에 한 장). 적용 대상 \
			`targetType`: `ALL`, `PRODUCTS`(`productIds`), `CATEGORIES`(`categoryIds`, 하위 카테고리 포함). 회원 유형 `memberTarget`: \
			`ALL`, `BUSINESS`(승인한 사업자 회원), `PERSONAL`(그 밖의 회원). 보내지 않으면 주문 쿠폰·모든 상품·모든 회원입니다. \
			코드(`code`)는 모든 쿠폰에 필요하고 겹칠 수 없습니다(대문자로 저장).
			- 받는 방법 `issueMethod`: `AUTOMATIC`(회원이 내 쿠폰을 열면 자동 발급), `DOWNLOAD`(받기 버튼), `CODE`(코드 입력), \
			`ADMIN`(관리자가 고른 회원에게만 `POST /api/v1/admin/coupons/{couponId}/issues`로 발급, 응답의 `skipped`에 건너뛴 회원과 까닭). \
			유효기간 `validityMode`: `PERIOD`(종료일까지), `ISSUE_DAYS`(받은 날부터 `validityDays`일).
			- 상태 `status`(`ACTIVE`·`SCHEDULED`·`PAUSED`·`ENDED`)는 서버가 기간과 `paused`로 계산합니다. 중지·재개는 수정 요청의 \
			`paused`입니다. 중지하면 이미 받은 쿠폰도 쓸 수 없습니다. 한 장이라도 발급한 쿠폰은 지울 수 없어(`COUPON_IN_USE`) 중지합니다.
			- 할인 설정 `PUT /api/v1/admin/discount-policy`: 사업자 회원 할인(`business`: 할인율 %, 모든 상품 또는 고른 카테고리, 쿠폰과 \
			함께 할인할지)과 첫 구매 할인(`firstPurchase`: 정률·정액, 최대 할인, 최소 상품 금액, 쿠폰과 함께 할인할지). 첫 구매는 결제한 \
			주문(결제 대기·만료·취소 제외)이 없는 회원입니다. 자동 할인은 결제 금액을 100원 아래로 깎지 않습니다.
			- 쿠폰 설정 `PUT /api/v1/admin/coupon-policy`: 상품 쿠폰과 주문 쿠폰 함께 쓰기, 쿠폰과 적립금 함께 쓰기, 결제한 주문을 취소할 때 \
			쿠폰 돌려주기, 모두 반품할 때 쿠폰 돌려주기. 결제 전에 만료·취소된 주문의 쿠폰은 늘 돌려줍니다.
			- 적립금 지급은 양수, 차감은 음수 `amount`와 `reason`(관리자에게만 보임)을 보냅니다. 회원에게 보일 문구는 `description`이고 \
			비우면 "관리자 지급"·"관리자 차감"입니다. 잔액보다 많이 빼면 409(`POINTS_INSUFFICIENT`)입니다.

			#### 서버에 없는 기능 (real 모드에서는 메뉴를 숨깁니다)
			팩스 발주(팩스 업체를 정하기 전이라 팩스 발주처는 `FAX_NOT_CONFIGURED`로 남음), \
			일부 상품 취소, 회수 택배 자동 접수(송장은 직접 입력), \
			부분 반품으로 무료배송 기준 아래가 된 주문의 처음 배송비 다시 받기, 구매 적립·적립금 자동 소멸, \
			옵션 그룹, 상품별 구매 안내, \
			상품별 배송 방식·배송 안내. \
			저장되지 않는 화면을 남기지 않습니다.
			""";

	static final String WEB = """
			고객 웹(Next.js)이 쓰는 API입니다. 오른쪽 위 목록에서 웹·앱·관리자 API를 고릅니다. 화면별로 쓰는 API는 아래 "화면별 API 목록"에 모두 있습니다.

			### 로그인 (웹)
			1. `POST /api/v1/auth/login`으로 로그인하면 `data.accessToken`(15분)을 본문으로, Refresh 토큰을 \
			HttpOnly 쿠키 `refresh_token`(Path=/api/v1/auth)으로 받습니다. 스크립트는 Refresh 토큰을 읽을 수 없습니다.
			2. `data.accessToken`을 **Authorize**에 넣으면 이후 요청에 `Authorization: Bearer …`가 붙습니다.
			3. Access 토큰이 만료되면 `POST /api/v1/auth/refresh`로 다시 받습니다. 쿠키는 브라우저가 실어 보내고 Refresh 토큰도 \
			새것으로 바뀝니다. 재발급·로그아웃은 `CORS_ALLOWED_ORIGINS`에 있는 화면 주소에서 온 요청만 받습니다.
			4. 로그아웃은 `POST /api/v1/auth/logout`(쿠키와 Authorization 헤더)입니다.
			관리자 계정도 이 로그인을 씁니다(#252). 응답 `role`이 `ADMIN`·`SUPER_ADMIN`이면 관리자 화면으로 보냅니다. 관리자는 Refresh 토큰을 \
			관리자 쿠키 `admin_refresh_token`으로 받고, 재발급·로그아웃은 `/api/v1/admin/auth/refresh`·`/api/v1/admin/auth/logout`입니다.
			5. 카카오·구글 로그인: 카카오·구글 로그인 화면에서 돌아온 콜백(예: `/auth/callback/kakao`)에서 받은 `code`를 \
			`redirectUri`와 함께 `POST /api/v1/auth/social/{provider}/login`에 보냅니다(`redirectUri`는 서버에 등록한 주소만). \
			처음 온 사람은 `signupRequired: true`와 `signupToken`을 받고 `POST /api/v1/auth/social/signup`으로 가입을 끝냅니다.
			6. 로그인한 회원의 카카오·구글 연결(내 정보): 인가 요청에 PKCE(`code_challenge`, S256)와 `state`를 붙이고, 돌아온 `state`가 \
			보낸 값과 같은지 확인한 뒤 `code`·`redirectUri`·`codeVerifier`를 `POST /api/v1/me/social-accounts/{provider}`에 보냅니다 \
			(Access 토큰 필요, `codeVerifier`가 없으면 400). 카카오·구글 이메일이 가입 이메일과 달라도 연결되고, 그다음부터 그 계정으로 로그인합니다.
			""" + CUSTOMER_API_INDEX + CUSTOMER_GUIDE;

	static final String APP = """
			모바일 앱이 쓰는 API입니다. 오른쪽 위 목록에서 웹·앱·관리자 API를 고릅니다. 화면별로 쓰는 API는 아래 "화면별 API 목록"에 모두 있습니다.

			### 앱 시작
			앱을 켤 때 `GET /api/v1/app/config`로 최소 지원 버전(`minVersion`보다 낮으면 업데이트 강제), 최신 버전(`latestVersion`), \
			점검 여부(`maintenance`, `maintenanceMessage`)를 확인합니다.

			### 로그인 (앱)
			1. `POST /api/v1/app/auth/login`으로 로그인하면 `accessToken`(15분)과 `refreshToken`을 모두 응답 본문으로 받습니다(쿠키 없음).
			2. Refresh 토큰은 기기 보안 저장소(iOS Keychain, Android Keystore)에 두고 로그·화면·일반 저장소에 남기지 않습니다.
			3. Access 토큰이 만료되면 `POST /api/v1/app/auth/refresh`에 `{"refreshToken": "…"}`를 보내 새 토큰 쌍을 받고, \
			저장한 Refresh 토큰을 바꿉니다. 한 번 쓴 Refresh 토큰은 다시 쓸 수 없습니다(다시 보내면 401).
			4. 로그아웃은 `POST /api/v1/app/auth/logout`에 `{"refreshToken": "…"}`와 Authorization 헤더를 보냅니다.
			5. 앱 인증 API는 브라우저 요청(Origin 헤더가 있는 요청)을 403으로 거절합니다. 이 화면(Swagger UI)도 브라우저라서 \
			앱 인증 API는 앱이나 curl로 호출합니다. 다른 API는 웹 로그인으로 받은 Access 토큰을 **Authorize**에 넣어 확인할 수 있습니다.
			6. 회원가입·이메일 인증·비밀번호 재설정은 웹과 같은 `/api/v1/auth` API를 씁니다.
			7. 카카오·구글 로그인은 SDK가 받은 토큰(카카오 액세스 토큰, 구글 ID 토큰)을 \
			`POST /api/v1/app/auth/social/{provider}/login`의 `token`으로 보냅니다. \
			처음 온 사람은 `POST /api/v1/app/auth/social/signup`으로 가입을 끝냅니다. \
			로그인한 회원의 연결(내 정보)은 같은 토큰을 `POST /api/v1/me/social-accounts/{provider}`의 `token`으로 보냅니다.
			""" + CUSTOMER_API_INDEX + CUSTOMER_GUIDE;

	static final String ADMIN = """
			관리자 화면(Vite)이 쓰는 API입니다. 오른쪽 위 목록에서 웹·앱·관리자 API를 고릅니다. 화면별로 쓰는 API는 아래 "화면별 API 목록"에 모두 있습니다.

			### 로그인 (관리자)
			1. 관리자도 웹 로그인 `POST /api/v1/auth/login`(웹 API 문서)으로 들어옵니다(#252). 응답 `role`이 `ADMIN`·`SUPER_ADMIN`이면 \
			관리자 화면으로 보냅니다. 관리자 OTP는 보류 중이라 비밀번호만으로 토큰을 받습니다. OTP를 켜면(`ADMIN_MFA_REQUIRED=true`) \
			응답이 `mfaRequired: true`와 `mfaToken`이고 `POST /api/v1/admin/auth/mfa/verify`(처음이면 `/mfa/setup`부터)로 토큰을 받습니다.
			2. `data.accessToken`을 **Authorize**에 넣습니다. Refresh 토큰은 HttpOnly 쿠키 `admin_refresh_token`\
			(Path=/api/v1/admin/auth)이고, 재발급·로그아웃은 `CORS_ADMIN_ORIGINS`의 관리자 화면 주소에서 온 요청만 받습니다.
			3. 관리자 세션은 30분 동안 쓰지 않거나 로그인한 지 8시간이 지나면 끝납니다.
			4. 관리자 API의 변경 요청과 개인정보가 보이는 조회는 감사 로그에 남습니다.
			""" + ADMIN_API_INDEX + ADMIN_GUIDE;

	/** 묶지 않은 전체 문서(/v3/api-docs)의 안내 */
	static final String ALL = """
			이음 쇼핑몰 백엔드 API 전체입니다. 웹·앱·관리자별 로그인 방법은 그룹 문서(웹 API, 앱 API, 관리자 API)에 있습니다.
			""";

	private static final String COMMON = """

			### 토큰 표시
			- 자물쇠가 없는 API는 토큰을 읽지 않습니다(로그인·재발급 등).
			- 설명에 "로그인 없이 부를 수 있다"고 적힌 API는 토큰이 선택입니다. 붙이면 로그인한 회원으로 처리하고, 만료된 토큰을 붙이면 401입니다.
			- 나머지는 토큰이 필요합니다.
			- 재발급·로그아웃·앱 인증 API는 요청 출처(Origin)를 확인하므로 이 화면에서 부르면 403일 수 있습니다.

			### 응답 형식
			- 성공: `{"success": true, "code": "SUCCESS", "message": "OK", "data": …}`. `data` 키는 늘 있고, 값이 없으면 `null`입니다. \
			예: 돌려줄 값이 없는 API(`ApiResponseVoid`, 삭제 등). 값이 없을 수 있는 API는 설명에 "data가 null"이라고 적었습니다. \
			대표 브랜드 `GET /api/v1/brands/featured`는 배열이고, 대표 브랜드가 없으면 null 대신 빈 배열(`[]`)입니다.
			- 실패: `{"success": false, "code": "오류 코드", "message": "안내 문구", "errors": [{"field": "…", "reason": "…"}]}`. \
			화면은 `code`로 분기합니다. `errors`는 입력값 검증 실패(400 INVALID_INPUT)일 때만 채웁니다.
			- API마다 성공 응답 아래에 일어날 수 있는 실패 응답(400·401·403·404·429)을 적어 두었습니다.

			### 요청 제한
			로그인·인증번호·문의 접수·주문·결제 등은 IP별 분당 요청 수를 제한합니다. 넘으면 429와 `Retry-After`(초)를 돌려줍니다.
			""";

	static String describe(String clientGuide) {
		return clientGuide + COMMON + errorCodes();
	}

	/** ErrorCode 전체를 표로 만든다. */
	static String errorCodes() {
		return Arrays.stream(ErrorCode.values())
				.map(code -> "| `" + code.name() + "` | " + code.getStatus().value() + " | "
						+ code.getMessage().replace("|", "\\|") + " |")
				.collect(Collectors.joining("\n", "\n### 오류 코드\n| code | HTTP | 안내 문구 |\n|---|---|---|\n", "\n"));
	}
}
