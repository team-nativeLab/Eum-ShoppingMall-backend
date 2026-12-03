package com.example.shopping.domain.member.dto.response;

/**
 * 탈퇴하기 전 확인(#234). 탈퇴 화면은 이 값으로 탈퇴 버튼과 안내를 정한다.
 *
 * @param withdrawable     지금 탈퇴할 수 있는지. 결제·배송·취소가 끝나지 않은 주문이 있으면 false
 * @param activeOrderCount 탈퇴를 막는 주문 수(결제 대기·결제 처리 중·입금 대기·결제 완료·상품 준비중·배송중·취소 처리 중)
 * @param passwordRequired 탈퇴 요청에 현재 비밀번호를 보내야 하는지. 카카오·구글로만 가입해 비밀번호가 없으면 false
 */
public record WithdrawalCheckResponse(boolean withdrawable, long activeOrderCount, boolean passwordRequired) {
}
