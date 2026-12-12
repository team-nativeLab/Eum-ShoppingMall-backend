package com.example.shopping.domain.upload.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.util.UriComponentsBuilder;

import com.example.shopping.global.security.JwtProperties;
import com.example.shopping.global.security.SecretHashes;

/** 로컬 저장소의 비공개 파일(#286). 임시 주소는 S3 Presigned URL처럼 만료 시각과 서버 비밀 키로 만든 서명을 붙인다. */
class LocalFileStorageTest {

	private static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");
	private static final SecretHashes SECRET_HASHES = secretHashes("local-file-storage-test-secret-0123456789");

	@TempDir
	private Path dir;

	@Test
	void 비공개_파일은_private_폴더에_두고_10분_뒤_만료되는_서명_주소를_만든다() throws Exception {
		LocalFileStorage storage = storage(NOW);

		String key = storage.storePrivate(new byte[] { 1, 2, 3 }, "png");

		assertThat(key).matches("private/[0-9a-f-]{36}\\.png");
		assertThat(dir.resolve(key)).hasBinaryContent(new byte[] { 1, 2, 3 });
		FileStorage.TemporaryUrl url = storage.temporaryUrl(key);
		long expires = NOW.plus(Duration.ofMinutes(10)).getEpochSecond();
		assertThat(url.expiresAt()).isEqualTo(Instant.ofEpochSecond(expires));
		assertThat(url.url()).matches("/files/\\Q" + key + "\\E\\?expires=" + expires + "&signature=[0-9a-f]{64}");
		// 공개 이미지 주소로는 받지 않는다.
		assertThat(storage.isStoredUrl("/files/" + key)).isFalse();
		assertThat(storage.keyOf("/files/" + key)).isNull();
	}

	@Test
	void 서명이_맞고_만료되기_전인_주소만_읽을_수_있다() throws Exception {
		String key = storage(NOW).storePrivate(new byte[] { 1 }, "jpg");
		var query = UriComponentsBuilder.fromUriString(storage(NOW).temporaryUrl(key).url()).build().getQueryParams();
		String expires = query.getFirst("expires");
		String signature = query.getFirst("signature");

		assertThat(storage(NOW.plus(Duration.ofMinutes(9))).canRead(key, expires, signature)).isTrue();
		assertThat(storage(NOW.plus(Duration.ofMinutes(10))).canRead(key, expires, signature)).isFalse();

		LocalFileStorage storage = storage(NOW);
		// 만료 시각을 늘리거나, 다른 파일에 쓰거나, 서명을 바꾸거나 빼면 거절한다.
		assertThat(storage.canRead(key, String.valueOf(Long.parseLong(expires) + 3600), signature)).isFalse();
		assertThat(storage.canRead("private/" + UUID.randomUUID() + ".jpg", expires, signature)).isFalse();
		assertThat(storage.canRead(key, expires, "0".repeat(64))).isFalse();
		assertThat(storage.canRead(key, expires, null)).isFalse();
		assertThat(storage.canRead(key, null, signature)).isFalse();
		assertThat(storage.canRead(key, "1e9", signature)).isFalse();
		// 서버 비밀 값(JWT_SECRET)이 다른 서버가 만든 서명은 맞지 않는다.
		LocalFileStorage otherServer = new LocalFileStorage(dir.toString(),
				secretHashes("another-server-secret-another-0123456789"), 10, Clock.fixed(NOW, ZoneOffset.UTC));
		assertThat(otherServer.canRead(key, expires, signature)).isFalse();
	}

	@Test
	void 이_저장소가_만든_비공개_키가_아니면_주소를_만들지_않는다() throws Exception {
		LocalFileStorage storage = storage(NOW);

		for (String key : new String[] { "a.png", "private/../a.png", "private/a.png",
				"private/" + UUID.randomUUID() + ".txt", null }) {
			assertThat(storage.temporaryUrl(key)).isNull();
		}
	}

	@Test
	void 정리_작업은_공개_비공개_파일을_모두_찾아_지울_수_있다() throws Exception {
		LocalFileStorage storage = storage(NOW);
		String publicKey = storage.keyOf(storage.store(new byte[] { 1 }, "png"));
		String privateKey = storage.storePrivate(new byte[] { 2 }, "webp");

		List<String> listed = new ArrayList<>();
		storage.forEachKeyStoredBefore(Instant.now().plusSeconds(60), listed::addAll);
		assertThat(listed).containsExactlyInAnyOrder(publicKey, privateKey);

		storage.delete(privateKey);
		storage.delete("private/../" + publicKey);
		assertThat(dir.resolve(privateKey)).doesNotExist();
		assertThat(dir.resolve(publicKey)).exists();
	}

	@Test
	void 임시_주소의_유효_시간은_5분에서_10분_사이여야_한다() {
		assertThatThrownBy(() -> new LocalFileStorage(dir.toString(), SECRET_HASHES, 4, Clock.systemUTC()))
				.hasMessageContaining("UPLOAD_PRIVATE_URL_EXPIRATION_MINUTES");
		assertThatThrownBy(() -> new LocalFileStorage(dir.toString(), SECRET_HASHES, 11, Clock.systemUTC()))
				.hasMessageContaining("UPLOAD_PRIVATE_URL_EXPIRATION_MINUTES");
	}

	private LocalFileStorage storage(Instant now) throws IOException {
		return new LocalFileStorage(dir.toString(), SECRET_HASHES, 10, Clock.fixed(now, ZoneOffset.UTC));
	}

	private static SecretHashes secretHashes(String secret) {
		return new SecretHashes(new JwtProperties(secret, 900, 1_209_600, true, "Strict"));
	}
}
