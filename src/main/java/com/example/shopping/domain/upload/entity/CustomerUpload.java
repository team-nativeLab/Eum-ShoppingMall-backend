package com.example.shopping.domain.upload.entity;

import java.time.LocalDateTime;
import java.util.UUID;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 고객이 올린 이미지(1-3). 올린 회원만 fileKey로 올릴 때 정한 용도(purpose)에 붙일 수 있고, 한 번 붙이면 다시 쓰지 못한다.
 * 리뷰 사진은 관리자 업로드와 같은 저장소에 있고 공개 주소(url)로 누구나 읽을 수 있다. 신청 증빙 사진(#286)은 비공개로 저장해
 * 저장 위치(storageKey)만 남기고 url은 없다. 볼 때마다 몇 분만 유효한 임시 주소를 만든다. 붙이지 않은 파일은 참조 없는 이미지 정리가 지운다.
 */
@Entity
@Table(name = "customer_upload")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CustomerUpload extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// 리뷰·신청에 붙일 때 쓰는 키. 주소와 상관없는 임의 값이라 남이 올린 파일의 키를 짐작할 수 없다.
	@Column(name = "file_key", nullable = false, unique = true, length = 36)
	private String fileKey;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	// 공개 주소(리뷰 사진). 비공개로 저장했으면 null
	@Column(length = 500)
	private String url;

	// 비공개로 저장한 파일의 저장 위치(신청 증빙 사진, #286). 공개 주소로 저장했으면 null
	@Column(name = "storage_key", length = 200)
	private String storageKey;

	// 올릴 때 정한 용도. 이 용도에만 붙일 수 있다(#286).
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private CustomerUploadUsage purpose;

	// 실제 내용으로 판별한 형식(image/jpeg 등)
	@Column(name = "content_type", nullable = false, length = 20)
	private String contentType;

	@Column(name = "size_bytes", nullable = false)
	private long sizeBytes;

	// 붙인 곳. 붙이기 전이면 null
	@Enumerated(EnumType.STRING)
	@Column(name = "used_for", length = 10)
	private CustomerUploadUsage usedFor;

	@Column(name = "used_at")
	private LocalDateTime usedAt;

	/** 공개 주소로 저장한 리뷰 사진 */
	public static CustomerUpload createPublic(Long memberId, CustomerUploadUsage purpose, String url,
			String contentType, long sizeBytes) {
		return create(memberId, purpose, url, null, contentType, sizeBytes);
	}

	/** 비공개로 저장한 신청 증빙 사진(#286) */
	public static CustomerUpload createPrivate(Long memberId, CustomerUploadUsage purpose, String storageKey,
			String contentType, long sizeBytes) {
		return create(memberId, purpose, null, storageKey, contentType, sizeBytes);
	}

	private static CustomerUpload create(Long memberId, CustomerUploadUsage purpose, String url, String storageKey,
			String contentType, long sizeBytes) {
		CustomerUpload upload = new CustomerUpload();
		upload.fileKey = UUID.randomUUID().toString();
		upload.memberId = memberId;
		upload.purpose = purpose;
		upload.url = url;
		upload.storageKey = storageKey;
		upload.contentType = contentType;
		upload.sizeBytes = sizeBytes;
		return upload;
	}

	public boolean isUsed() {
		return usedFor != null;
	}

	/** 리뷰·신청에 붙였다고 기록한다. 이미 붙인 파일이면 프로그래밍 오류다(서비스가 먼저 확인한다). */
	public void markUsed(CustomerUploadUsage usage, LocalDateTime now) {
		if (isUsed()) {
			throw new IllegalStateException("이미 사용한 업로드입니다: " + fileKey);
		}
		this.usedFor = usage;
		this.usedAt = now;
	}
}
