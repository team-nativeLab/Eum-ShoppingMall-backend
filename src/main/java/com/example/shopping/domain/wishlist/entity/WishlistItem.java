package com.example.shopping.domain.wishlist.entity;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원이 찜한 상품 하나. 회원·상품마다 한 줄이다. 탈퇴하면 모두 지운다(MemberService.withdraw). */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "wishlist_item",
		uniqueConstraints = @UniqueConstraint(name = "uk_wishlist_member_product", columnNames = { "member_id",
				"product_id" }),
		indexes = @Index(name = "ix_wishlist_product", columnList = "product_id"))
public class WishlistItem extends BaseTimeEntity {

	/** 회원 한 명이 찜할 수 있는 상품 수 */
	public static final int MAX_PER_MEMBER = 1000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	@Column(name = "product_id", nullable = false)
	private Long productId;

	public static WishlistItem of(Long memberId, Long productId) {
		WishlistItem item = new WishlistItem();
		item.memberId = memberId;
		item.productId = productId;
		return item;
	}
}
