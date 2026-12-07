package com.example.shopping.domain.claim.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 신청에 붙인 파일(#258). 고객 이미지 업로드(1-3)로 올린 파일은 fileKey와 공개 주소(url)를 함께 남긴다.
 * fileKey 없이 보낸 첨부는 예전처럼 파일 정보(이름·형식·크기)만 있고 url은 null이다.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClaimAttachment {

	@Column(name = "file_name", nullable = false, length = 255)
	private String fileName;

	@Column(name = "mime_type", nullable = false, length = 100)
	private String mimeType;

	@Column(name = "size_bytes", nullable = false)
	private long sizeBytes;

	// 고객 이미지 업로드의 키. 업로드 없이 정보만 보냈으면 null
	@Column(name = "file_key", length = 36)
	private String fileKey;

	// 올린 이미지의 공개 주소. 업로드 없이 정보만 보냈으면 null
	@Column(name = "url", length = 500)
	private String url;

	public static ClaimAttachment of(String fileName, String mimeType, long sizeBytes) {
		return of(fileName, mimeType, sizeBytes, null, null);
	}

	public static ClaimAttachment of(String fileName, String mimeType, long sizeBytes, String fileKey, String url) {
		ClaimAttachment attachment = new ClaimAttachment();
		attachment.fileName = fileName;
		attachment.mimeType = mimeType;
		attachment.sizeBytes = sizeBytes;
		attachment.fileKey = fileKey;
		attachment.url = url;
		return attachment;
	}
}
