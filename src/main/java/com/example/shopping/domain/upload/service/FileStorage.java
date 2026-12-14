package com.example.shopping.domain.upload.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

import org.springframework.util.Assert;

/**
 * 업로드한 파일을 보관하는 곳. 저장소를 바꿀 때(예: S3)는 이 인터페이스의 구현만 교체한다.
 * 공개 파일(상품·배너·리뷰 사진)은 고정된 공개 주소로 내려주고, 비공개 파일(반품·교환 증빙 사진, #286)은 공개 주소 없이
 * 저장 위치(키)만 남겨 볼 때마다 짧게 유효한 임시 주소(temporaryUrl)를 만들어 내려준다.
 */
public interface FileStorage {

	/** 비공개 파일 임시 주소가 유효한 시간(분)의 범위. 정책상 5~10분이다(#286). */
	long MIN_PRIVATE_URL_MINUTES = 5;
	long MAX_PRIVATE_URL_MINUTES = 10;

	/**
	 * @param extension 점을 뺀 확장자 (예: png)
	 * @return 저장된 파일에 접근할 수 있는 주소
	 */
	String store(byte[] content, String extension);

	/** store가 돌려주는 형식의 주소인지. 상품·배너 이미지 주소는 이 주소만 받는다. */
	boolean isStoredUrl(String url);

	/**
	 * 주소에서 저장 위치(키)를 뽑는다. 이 저장소가 만드는 형식이 아니면 null.
	 * 주소의 호스트는 보지 않는다. CDN 주소가 바뀌어도 예전 주소가 가리키는 파일을 찾을 수 있어야 정리 작업이 쓰는 파일을 지우지 않는다.
	 */
	String keyOf(String url);

	/**
	 * 비공개로 저장하고 저장 위치(키)를 돌려준다(#286). 공개 주소가 없어 temporaryUrl로 만든 임시 주소로만 읽을 수 있다.
	 *
	 * @param extension 점을 뺀 확장자 (예: png)
	 */
	String storePrivate(byte[] content, String extension);

	/** 비공개 파일을 잠깐 읽을 수 있는 주소. 이 저장소가 storePrivate로 만든 키가 아니거나 주소를 만들지 못하면 null */
	TemporaryUrl temporaryUrl(String privateKey);

	/** cutoff보다 먼저 저장된 파일(공개·비공개)의 키를 묶음으로 넘긴다. */
	void forEachKeyStoredBefore(Instant cutoff, Consumer<List<String>> batch);

	/** 공개·비공개 파일을 지운다. 이 저장소가 만드는 형식의 키가 아니면 아무것도 하지 않는다. */
	void delete(String key);

	/**
	 * 비공개 파일의 임시 주소
	 *
	 * @param url       이 주소를 아는 누구나 expiresAt까지 파일을 읽을 수 있다. 저장하거나 기록에 남기지 않는다.
	 * @param expiresAt 이 시각이 지나면 url로 읽을 수 없다.
	 */
	record TemporaryUrl(String url, Instant expiresAt) {
	}

	/** 설정한 임시 주소 유효 시간. 5~10분이 아니면 서버가 뜨지 않는다. */
	static Duration privateUrlExpiration(long minutes) {
		Assert.isTrue(minutes >= MIN_PRIVATE_URL_MINUTES && minutes <= MAX_PRIVATE_URL_MINUTES,
				"UPLOAD_PRIVATE_URL_EXPIRATION_MINUTES must be between 5 and 10");
		return Duration.ofMinutes(minutes);
	}
}
