package com.example.shopping.domain.upload.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.example.shopping.support.TestImages;

class ImageContentValidatorTests {

	@Test
	void 지원하는_래스터_형식은_전체_디코딩되고_잘린_시그니처는_거부한다() {
		assertThat(ImageContentValidator.isValid("png", TestImages.png())).isTrue();
		assertThat(ImageContentValidator.isValid("jpg", TestImages.jpeg())).isTrue();
		assertThat(ImageContentValidator.isValid("gif", TestImages.gif())).isTrue();
		assertThat(ImageContentValidator.isValid("webp", TestImages.webp())).isTrue();

		byte[] truncatedPng = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R' };
		assertThat(ImageContentValidator.isValid("png", truncatedPng)).isFalse();
		assertThat(ImageContentValidator.isValid("jpg", TestImages.png())).isFalse();
		assertThat(ImageContentValidator.isValid("exe", TestImages.png())).isFalse();
	}

	@Test
	void webp는_전체_RIFF_크기와_비트스트림이_없는_시그니처만으로는_허용하지_않는다() {
		byte[] headerOnly = { 'R', 'I', 'F', 'F', 4, 0, 0, 0, 'W', 'E', 'B', 'P' };
		assertThat(ImageContentValidator.isValid("webp", headerOnly)).isFalse();
	}

	@Test
	void webp는_프레임_헤더만_정상이고_압축_데이터가_깨진_경우_거부한다() {
		byte[] frameHeaderOnly = {
				'R', 'I', 'F', 'F', 22, 0, 0, 0, 'W', 'E', 'B', 'P',
				'V', 'P', '8', ' ', 10, 0, 0, 0,
				0, 0, 0, (byte) 0x9d, 1, 0x2a, 1, 0, 1, 0
		};

		assertThat(ImageContentValidator.isValid("webp", frameHeaderOnly)).isFalse();
	}
}
