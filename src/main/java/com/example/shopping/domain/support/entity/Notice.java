package com.example.shopping.domain.support.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.ColumnDefault;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notice extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 200)
	private String title;

	@Column(nullable = false, columnDefinition = "TEXT")
	private String content;

	// 중요 공지 상단 고정
	@Column(nullable = false)
	private boolean pinned;

	// false면 비공개 공지
	@Column(nullable = false)
	private boolean visible = true;

	// 고정 공지 안팎에서 작을수록 앞이다(#220). 같으면 최신순
	@ColumnDefault("0")
	@Column(nullable = false)
	private int sortOrder;

	// 예약 게시 시각(#231, 서버 시간). 이 시각부터 고객 화면에 보인다. 비어 있으면 등록하자마자 게시한다.
	private LocalDateTime publishedAt;

	public static Notice create(String title, String content, boolean pinned, boolean visible, int sortOrder,
			LocalDateTime publishedAt) {
		Notice notice = new Notice();
		notice.title = title;
		notice.content = content;
		notice.pinned = pinned;
		notice.visible = visible;
		notice.sortOrder = sortOrder;
		notice.publishedAt = publishedAt;
		return notice;
	}

	/** null인 항목은 바꾸지 않는다. */
	public void update(String title, String content, Boolean pinned, Boolean visible, Integer sortOrder,
			LocalDateTime publishedAt) {
		if (title != null) {
			this.title = title;
		}
		if (content != null) {
			this.content = content;
		}
		if (pinned != null) {
			this.pinned = pinned;
		}
		if (visible != null) {
			this.visible = visible;
		}
		if (sortOrder != null) {
			this.sortOrder = sortOrder;
		}
		if (publishedAt != null) {
			this.publishedAt = publishedAt;
		}
	}

	/** 고객 화면의 게시 시각. 예약하지 않았으면 등록 시각이다. */
	public LocalDateTime displayedAt() {
		return publishedAt == null ? getCreatedAt() : publishedAt;
	}

	public NoticeStatus statusAt(LocalDateTime now) {
		if (!visible) {
			return NoticeStatus.HIDDEN;
		}
		return publishedAt != null && publishedAt.isAfter(now) ? NoticeStatus.SCHEDULED : NoticeStatus.PUBLISHED;
	}
}
