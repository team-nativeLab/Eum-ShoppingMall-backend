package com.example.shopping.domain.claim.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 신청에 붙인 파일의 정보(#258). 파일 자체는 서버에 올리지 않는다(올리는 기능이 없다). */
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

	public static ClaimAttachment of(String fileName, String mimeType, long sizeBytes) {
		ClaimAttachment attachment = new ClaimAttachment();
		attachment.fileName = fileName;
		attachment.mimeType = mimeType;
		attachment.sizeBytes = sizeBytes;
		return attachment;
	}
}
