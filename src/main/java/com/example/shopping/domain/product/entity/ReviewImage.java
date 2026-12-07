package com.example.shopping.domain.product.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 사진 리뷰의 사진 한 장(1-4). 고객 이미지 업로드로 올린 파일의 공개 주소다. */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewImage {

	@Column(nullable = false, length = 500)
	private String url;

	public ReviewImage(String url) {
		this.url = url;
	}
}
