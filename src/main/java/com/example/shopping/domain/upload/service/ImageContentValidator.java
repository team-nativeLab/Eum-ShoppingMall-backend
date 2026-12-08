package com.example.shopping.domain.upload.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** 파일 이름·브라우저 MIME이 아니라 이미지 디코더로 업로드 내용을 확인한다. */
final class ImageContentValidator {

	private static final long MAX_PIXELS = 40_000_000L;

	private ImageContentValidator() {
	}

	static boolean isValid(String extension, byte[] content) {
		if (content == null || content.length == 0) {
			return false;
		}
		String expectedFormat = switch (extension) {
			case "jpg" -> "jpeg";
			case "png" -> "png";
			case "gif" -> "gif";
			case "webp" -> "webp";
			default -> null;
		};
		return expectedFormat != null && decodesAs(expectedFormat, content);
	}

	private static boolean decodesAs(String expectedFormat, byte[] content) {
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
			if (input == null) {
				return false;
			}
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			while (readers.hasNext()) {
				ImageReader reader = readers.next();
				try {
					reader.setInput(input, true, true);
					if (!expectedFormat.equalsIgnoreCase(reader.getFormatName())) {
						continue;
					}
					int width = reader.getWidth(0);
					int height = reader.getHeight(0);
					if (!safeDimensions(width, height)) {
						return false;
					}
					return reader.read(0) != null;
				} catch (IOException | RuntimeException | LinkageError invalidImage) {
					return false;
				} finally {
					reader.dispose();
				}
			}
		} catch (IOException | RuntimeException | LinkageError invalidImage) {
			return false;
		}
		return false;
	}

	private static boolean safeDimensions(int width, int height) {
		return width > 0 && height > 0 && (long) width * height <= MAX_PIXELS;
	}
}
