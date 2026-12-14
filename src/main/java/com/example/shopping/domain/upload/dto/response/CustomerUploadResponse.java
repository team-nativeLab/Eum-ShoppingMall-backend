package com.example.shopping.domain.upload.dto.response;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.example.shopping.domain.upload.entity.CustomerUploadUsage;

/**
 * 고객 이미지 업로드 결과(1-3)
 *
 * @param fileKey      리뷰 작성(imageKeys)이나 취소·반품·교환 신청(attachments[].fileKey)에 보낼 키. 올린 회원만, 올릴 때 정한 용도에만,
 *                     한 번만 쓸 수 있다. 올린 지 23시간(정리 주기 24시간 - 1시간)이 지나면 붙일 수 없으니 다시 올린다.
 * @param purpose      올릴 때 정한 용도. REVIEW(사진 리뷰) 또는 CLAIM(취소·반품·교환 신청 증빙, #286)
 * @param url          미리 보기 주소. REVIEW면 누구나 읽을 수 있는 공개 주소(S3면 https://…, 로컬 저장이면 /files/…)이고,
 *                     CLAIM이면 urlExpiresAt까지만 쓸 수 있는 임시 주소다. 임시 주소는 저장하지 말고 화면에만 쓴다.
 * @param urlExpiresAt CLAIM의 임시 주소가 만료되는 시각(5~10분 뒤, 기본 10분). REVIEW면 null
 */
public record CustomerUploadResponse(String fileKey, CustomerUploadUsage purpose, String url,
		OffsetDateTime urlExpiresAt) {

	public static OffsetDateTime toOffset(Instant instant) {
		return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneId.systemDefault());
	}
}
