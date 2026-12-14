package com.example.shopping.domain.claim.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 신청에 붙인 파일(#258). 고객 이미지 업로드(1-3)로 올린 파일은 fileKey와 저장 위치를 함께 남긴다.
 * 증빙 사진은 비공개로 저장해 storageKey만 남기고(#286) 볼 때마다 임시 주소를 만든다. #286 전에 붙인 사진은 공개 주소(url)가 있다.
 * fileKey 없이 보낸 첨부는 예전처럼 파일 정보(이름·형식·크기)만 있고 url·storageKey는 null이다.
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

	// 올린 이미지의 공개 주소(#286 전에 붙인 사진). 비공개로 저장했거나 업로드 없이 정보만 보냈으면 null
	@Column(name = "url", length = 500)
	private String url;

	// 비공개로 저장한 사진의 저장 위치(#286). 공개 주소로 저장했거나 업로드 없이 정보만 보냈으면 null
	@Column(name = "storage_key", length = 200)
	private String storageKey;

	public static ClaimAttachment of(String fileName, String mimeType, long sizeBytes) {
		return of(fileName, mimeType, sizeBytes, null, null, null);
	}

	public static ClaimAttachment of(String fileName, String mimeType, long sizeBytes, String fileKey, String url,
			String storageKey) {
		ClaimAttachment attachment = new ClaimAttachment();
		attachment.fileName = fileName;
		attachment.mimeType = mimeType;
		attachment.sizeBytes = sizeBytes;
		attachment.fileKey = fileKey;
		attachment.url = url;
		attachment.storageKey = storageKey;
		return attachment;
	}
}
