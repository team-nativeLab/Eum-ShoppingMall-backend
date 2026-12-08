package com.example.shopping.support;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

/** 업로드 테스트에서 브라우저가 만든 정상 이미지 바이트를 사용한다. */
public final class TestImages {

	private TestImages() {
	}

	public static byte[] png() {
		return encode("png", BufferedImage.TYPE_INT_ARGB);
	}

	public static byte[] jpeg() {
		return encode("jpeg", BufferedImage.TYPE_INT_RGB);
	}

	public static byte[] gif() {
		return encode("gif", BufferedImage.TYPE_INT_ARGB);
	}

	public static byte[] webp() {
		return encode("webp", BufferedImage.TYPE_INT_ARGB);
	}

	private static byte[] encode(String format, int imageType) {
		BufferedImage image = new BufferedImage(1, 1, imageType);
		image.setRGB(0, 0, 0xff336699);
		try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			if (!ImageIO.write(image, format, output)) {
				throw new IllegalStateException("No test image writer for " + format);
			}
			return output.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException("Could not generate test image for " + format, e);
		}
	}
}
