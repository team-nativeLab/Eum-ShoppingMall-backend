package com.example.shopping.domain.upload.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.servlet.resource.ResourceResolverChain;

import com.example.shopping.global.security.KeyedHash;
import com.example.shopping.global.security.SecretHashes;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

/**
 * 서버의 로컬 디스크(upload.dir)에 저장하고 /files/** 경로로 내려준다.
 * 서버가 여러 대이거나 재배포 때 디스크가 초기화되는 환경에서는 쓸 수 없으므로, 운영에서는 S3 같은 외부 저장소 구현으로 바꿔야 한다.
 * 비공개 파일(#286)은 upload.dir/private/에 두고, S3 Presigned URL처럼 만료 시각과 서명을 붙인 임시 주소
 * (/files/private/{파일 이름}?expires=…&signature=…)로만 내려준다. 서명이 맞지 않거나 만료된 주소는 404다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "upload.storage", havingValue = "local", matchIfMissing = true)
public class LocalFileStorage implements FileStorage, WebMvcConfigurer {

	private static final String PUBLIC_PATH = "/files";
	private static final String PRIVATE_DIR = "private";
	// 경로 조작(../)이 들어갈 수 없는 파일 이름만 다룬다.
	private static final Pattern OWN_KEY = Pattern.compile("^[A-Za-z0-9_-]+\\.(jpg|png|gif|webp)$");
	private static final Pattern PRIVATE_NAME = Pattern.compile("^[0-9a-f-]{36}\\.(jpg|png|gif|webp)$");
	private static final Pattern PRIVATE_KEY = Pattern.compile("^" + PRIVATE_DIR + "/[0-9a-f-]{36}\\.(jpg|png|gif|webp)$");

	private final Path root;
	private final Path privateRoot;
	private final KeyedHash urlSigner;
	private final Duration privateUrlExpiration;
	private final Clock clock;

	@Autowired
	public LocalFileStorage(@Value("${upload.dir}") String dir, SecretHashes secretHashes,
			@Value("${upload.private-url-expiration-minutes:10}") long privateUrlExpirationMinutes) throws IOException {
		this(dir, secretHashes, privateUrlExpirationMinutes, Clock.systemUTC());
	}

	public LocalFileStorage(String dir, SecretHashes secretHashes, long privateUrlExpirationMinutes, Clock clock)
			throws IOException {
		this.root = Path.of(dir).toAbsolutePath().normalize();
		this.privateRoot = root.resolve(PRIVATE_DIR);
		this.urlSigner = secretHashes.forPurpose(SecretHashes.PRIVATE_FILE_URL);
		this.privateUrlExpiration = FileStorage.privateUrlExpiration(privateUrlExpirationMinutes);
		this.clock = clock;
		Files.createDirectories(privateRoot);
	}

	@Override
	public String store(byte[] content, String extension) {
		// 파일명은 서버가 정한다. 클라이언트가 보낸 파일명은 경로 조작에 쓰일 수 있어 사용하지 않는다.
		String filename = UUID.randomUUID() + "." + extension;
		write(root.resolve(filename), content);
		return PUBLIC_PATH + "/" + filename;
	}

	@Override
	public String storePrivate(byte[] content, String extension) {
		String filename = UUID.randomUUID() + "." + extension;
		write(privateRoot.resolve(filename), content);
		return PRIVATE_DIR + "/" + filename;
	}

	@Override
	public TemporaryUrl temporaryUrl(String privateKey) {
		if (privateKey == null || !PRIVATE_KEY.matcher(privateKey).matches()) {
			return null;
		}
		long expires = clock.instant().plus(privateUrlExpiration).getEpochSecond();
		String url = PUBLIC_PATH + "/" + privateKey + "?expires=" + expires + "&signature="
				+ urlSigner.hash(privateKey, Long.toString(expires));
		return new TemporaryUrl(url, Instant.ofEpochSecond(expires));
	}

	/** 임시 주소의 만료 시각과 서명이 맞고 아직 만료되지 않았는지(#286) */
	public boolean canRead(String privateKey, String expires, String signature) {
		if (privateKey == null || !PRIVATE_KEY.matcher(privateKey).matches() || expires == null
				|| !expires.matches("\\d{1,12}")) {
			return false;
		}
		return clock.instant().getEpochSecond() < Long.parseLong(expires)
				&& urlSigner.matches(signature, privateKey, expires);
	}

	@Override
	public boolean isStoredUrl(String url) {
		return keyOf(url) != null;
	}

	@Override
	public String keyOf(String url) {
		if (!url.startsWith(PUBLIC_PATH + "/")) {
			return null;
		}
		String key = url.substring(PUBLIC_PATH.length() + 1);
		return OWN_KEY.matcher(key).matches() ? key : null;
	}

	@Override
	public void forEachKeyStoredBefore(Instant cutoff, Consumer<List<String>> batch) {
		batch.accept(filesStoredBefore(root, OWN_KEY, cutoff, ""));
		batch.accept(filesStoredBefore(privateRoot, PRIVATE_NAME, cutoff, PRIVATE_DIR + "/"));
	}

	@Override
	public void delete(String key) {
		if (!OWN_KEY.matcher(key).matches() && !PRIVATE_KEY.matcher(key).matches()) {
			return;
		}
		try {
			Files.deleteIfExists(root.resolve(key));
		} catch (IOException e) {
			log.warn("업로드 파일을 지우지 못했습니다: {}", key, e);
		}
	}

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		// 공개 파일은 upload.dir 바로 아래의 파일 이름만 내려준다. 비공개 폴더(private/)는 이 경로로 읽을 수 없다.
		registry.addResourceHandler(PUBLIC_PATH + "/**")
				.addResourceLocations(root.toUri().toString())
				.setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
				.resourceChain(false)
				.addResolver(new PathResourceResolver() {
					@Override
					protected Resource getResource(String resourcePath, Resource location) throws IOException {
						return OWN_KEY.matcher(resourcePath).matches() ? super.getResource(resourcePath, location) : null;
					}
				});
		// 비공개 파일은 서명과 만료 시각이 맞는 임시 주소로만 내려주고, 브라우저·중간 서버에 남기지 않는다.
		registry.addResourceHandler(PUBLIC_PATH + "/" + PRIVATE_DIR + "/**")
				.addResourceLocations(privateRoot.toUri().toString())
				.setCacheControl(CacheControl.noStore())
				.resourceChain(false)
				.addResolver(new PathResourceResolver() {
					@Override
					protected Resource resolveResourceInternal(HttpServletRequest request, String requestPath,
							List<? extends Resource> locations, ResourceResolverChain chain) {
						if (request == null || !PRIVATE_NAME.matcher(requestPath).matches()
								|| !canRead(PRIVATE_DIR + "/" + requestPath, request.getParameter("expires"),
										request.getParameter("signature"))) {
							return null;
						}
						return super.resolveResourceInternal(request, requestPath, locations, chain);
					}
				});
	}

	private static void write(Path path, byte[] content) {
		try {
			Files.write(path, content);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static List<String> filesStoredBefore(Path dir, Pattern name, Instant cutoff, String keyPrefix) {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files
					.filter(file -> name.matcher(file.getFileName().toString()).matches())
					.filter(file -> modifiedBefore(file, cutoff))
					.map(file -> keyPrefix + file.getFileName())
					.toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static boolean modifiedBefore(Path file, Instant cutoff) {
		try {
			return Files.getLastModifiedTime(file).toInstant().isBefore(cutoff);
		} catch (IOException e) {
			return false;
		}
	}
}
