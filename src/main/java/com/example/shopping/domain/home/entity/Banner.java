package com.example.shopping.domain.home.entity;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 홈 배너(#285). 1~3번 칸으로 고정이고 관리자는 칸별 이미지·대표 문구·상세 문구만 바꾼다.
 * 등록·삭제·순서·노출 변경과 눌렀을 때 이동하는 주소는 없다. 이미지를 올린 칸에만 행이 있다.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_banner_slot", columnNames = "slot"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Banner extends BaseTimeEntity {

	/** 배너 칸 수 */
	public static final int SLOT_COUNT = 3;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// 칸 번호(1~3). 고객 홈에 나오는 순서다.
	@Column(nullable = false)
	private int slot;

	// 서버에 올린 이미지 주소
	@Column(nullable = false, length = 500)
	private String imageUrl;

	// 대표 문구. 줄바꿈(\n)으로 줄을 나눈다.
	@Column(nullable = false, length = 100)
	private String title;

	// 상세 문구. 줄바꿈(\n)으로 줄을 나눈다. 없으면 빈 문자열
	@Column(nullable = false, length = 300)
	private String description;

	public static Banner create(int slot, String imageUrl, String title, String description) {
		Banner banner = new Banner();
		banner.slot = slot;
		banner.imageUrl = imageUrl;
		banner.changeText(title, description);
		return banner;
	}

	public static boolean isValidSlot(int slot) {
		return slot >= 1 && slot <= SLOT_COUNT;
	}

	public void changeImage(String imageUrl) {
		this.imageUrl = imageUrl;
	}

	public void changeText(String title, String description) {
		this.title = title;
		this.description = description == null ? "" : description;
	}
}
