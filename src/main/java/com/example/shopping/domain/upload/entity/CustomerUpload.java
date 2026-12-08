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
 * 고객이 올린 이미지(1-3). 올린 회원만 fileKey로 리뷰·신청에 붙일 수 있고, 한 번 붙이면 다시 쓰지 못한다.
 * 파일은 관리자 업로드와 같은 저장소에 있고 공개 주소(url)로 누구나 읽을 수 있다. 붙이지 않은 파일은 참조 없는 이미지 정리가 지운다.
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

	@Column(nullable = false, length = 500)
	private String url;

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

	public static CustomerUpload create(Long memberId, String url, String contentType, long sizeBytes) {
		CustomerUpload upload = new CustomerUpload();
		upload.fileKey = UUID.randomUUID().toString();
		upload.memberId = memberId;
		upload.url = url;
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
