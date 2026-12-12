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
 * 홈 배너(#285). 1~3번 칸으로 고정이고 관리자는 칸별 이미지만 바꾼다. 등록·삭제·순서·노출 변경은 없다.
 * 이미지를 올린 칸에만 행이 있다.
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

	// 클릭 시 이동할 대상. 관리자 화면에서는 바꾸지 않고 저장된 값을 그대로 둔다.
	@Column(length = 500)
	private String linkUrl;

	public static Banner create(int slot, String imageUrl) {
		Banner banner = new Banner();
		banner.slot = slot;
		banner.imageUrl = imageUrl;
		return banner;
	}

	public static boolean isValidSlot(int slot) {
		return slot >= 1 && slot <= SLOT_COUNT;
	}

	public void changeImage(String imageUrl) {
		this.imageUrl = imageUrl;
	}
}
