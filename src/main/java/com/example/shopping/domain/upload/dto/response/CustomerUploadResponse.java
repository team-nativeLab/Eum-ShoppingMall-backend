package com.example.shopping.domain.upload.dto.response;

/**
 * 고객 이미지 업로드 결과(1-3)
 *
 * @param fileKey 리뷰 작성(imageKeys)이나 취소·반품·교환 신청(attachments[].fileKey)에 보낼 키. 올린 회원만, 한 번만 쓸 수 있다.
 *                올린 지 23시간(정리 주기 24시간 - 1시간)이 지나면 붙일 수 없으니 다시 올린다.
 * @param url     올린 이미지의 공개 주소(S3면 https://…, 로컬 저장이면 /files/…). 미리 보기에 쓴다. 주소를 아는 누구나 읽을 수 있으므로
 *                개인정보가 보이는 사진은 올리지 않는다.
 */
public record CustomerUploadResponse(String fileKey, String url) {
}
