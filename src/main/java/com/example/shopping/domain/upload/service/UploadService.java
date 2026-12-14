package com.example.shopping.domain.upload.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.upload.dto.request.PresignedUploadCompleteRequest;
import com.example.shopping.domain.upload.dto.request.PresignedUrlRequest;
import com.example.shopping.domain.upload.dto.response.PresignedUrlResponse;
import com.example.shopping.domain.upload.dto.response.UploadResponse;
import com.example.shopping.domain.upload.service.PresignedUploadStorage.PresignedUpload;
import com.example.shopping.domain.upload.service.PresignedUploadStorage.UploadedObject;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UploadService {

	/** 올릴 수 있는 최대 크기(5MB). 서버를 거치는 업로드의 multipart 설정과 같게 맞췄다. */
	public static final long MAX_FILE_BYTES = 5L * 1024 * 1024;

	private static final Map<String, String> EXTENSIONS = Map.of(
			"image/jpeg", "jpg",
			"image/png", "png",
			"image/gif", "gif",
			"image/webp", "webp");

	private static final Map<String, String> CONTENT_TYPES = Map.of(
			"jpg", "image/jpeg",
			"png", "image/png",
			"gif", "image/gif",
			"webp", "image/webp");

	private final FileStorage fileStorage;

	// upload.storage=s3일 때만 있다.
	private final ObjectProvider<PresignedUploadStorage> presignedUploadStorage;

	/** JPG, PNG, GIF, WEBP 이미지만 받는다. */
	public UploadResponse uploadImage(MultipartFile file) {
		return new UploadResponse(storeImage(file).url());
	}

	/**
	 * 관리자·고객 업로드가 함께 쓰는 저장. 5MB를 넘으면 413(FILE_TOO_LARGE), 파일 앞부분(시그니처)이 JPG·PNG·GIF·WEBP가 아니면
	 * 400(INVALID_FILE)이다. 파일명과 브라우저가 보낸 형식은 믿지 않는다.
	 */
	public StoredImage storeImage(MultipartFile file) {
		ValidImage image = validate(file);
		return new StoredImage(fileStorage.store(image.content(), image.extension()),
				CONTENT_TYPES.get(image.extension()), image.content().length);
	}

	/**
	 * 비공개로 저장한다(반품·교환 증빙 사진, #286). 검사는 storeImage와 같고, 공개 주소 대신 저장 위치(키)를 돌려준다.
	 * 읽을 때는 FileStorage.temporaryUrl로 몇 분만 유효한 주소를 만든다.
	 */
	public StoredPrivateImage storePrivateImage(MultipartFile file) {
		ValidImage image = validate(file);
		return new StoredPrivateImage(fileStorage.storePrivate(image.content(), image.extension()),
				CONTENT_TYPES.get(image.extension()), image.content().length);
	}

	/**
	 * 여러 장을 보낸 순서대로 저장한다(상품 이미지, #285). 모두 확인한 뒤에 저장하므로 한 장이라도 잘못되면 아무것도 저장하지 않는다.
	 * 메모리를 아끼려고 확인할 때 읽은 내용은 버리고 저장할 때 다시 읽는다.
	 */
	public List<StoredImage> storeImages(List<MultipartFile> files) {
		files.forEach(this::validate);
		return files.stream().map(this::storeImage).toList();
	}

	/** 5MB를 넘으면 413(FILE_TOO_LARGE), 실제 내용이 JPG·PNG·GIF·WEBP 이미지가 아니면 400(INVALID_FILE) */
	private ValidImage validate(MultipartFile file) {
		if (file.getSize() > MAX_FILE_BYTES) {
			throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
		}
		byte[] content;
		try {
			content = file.getBytes();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		if (content.length > MAX_FILE_BYTES) {
			throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
		}
		String extension = detectImageExtension(content);
		if (extension == null || !ImageContentValidator.isValid(extension, content)) {
			throw new BusinessException(ErrorCode.INVALID_FILE);
		}
		return new ValidImage(content, extension);
	}

	private record ValidImage(byte[] content, String extension) {
	}

	/**
	 * 저장한 이미지
	 *
	 * @param url         공개 주소
	 * @param contentType 실제 내용으로 판별한 형식(image/jpeg 등)
	 * @param sizeBytes   크기(바이트)
	 */
	public record StoredImage(String url, String contentType, long sizeBytes) {
	}

	/**
	 * 비공개로 저장한 이미지(#286)
	 *
	 * @param key         저장 위치. 공개 주소가 없고 FileStorage.temporaryUrl로 임시 주소를 만든다.
	 * @param contentType 실제 내용으로 판별한 형식(image/jpeg 등)
	 * @param sizeBytes   크기(바이트)
	 */
	public record StoredPrivateImage(String key, String contentType, long sizeBytes) {
	}

	/**
	 * 서버를 거치지 않고 S3에 직접 올릴 주소를 만든다. 형식과 크기는 서명에 들어가므로 다르게 올리면 S3가 거절한다.
	 * 다 올린 뒤 completePresignedUpload로 확인을 받아야 이미지 주소를 받을 수 있다.
	 */
	public PresignedUrlResponse getPresignedUrl(PresignedUrlRequest request) {
		PresignedUpload upload = presignedStorage().presign(EXTENSIONS.get(request.contentType()),
				request.contentType(), request.contentLength());
		return PresignedUrlResponse.from(upload);
	}

	/**
	 * 직접 올린 파일을 전부 읽어 이미지 디코더와 크기 제한으로 다시 검사하고, 통과하지 못하면 지운다.
	 */
	public UploadResponse completePresignedUpload(PresignedUploadCompleteRequest request) {
		PresignedUploadStorage storage = presignedStorage();
		String key = request.fileKey();
		UploadedObject uploaded = storage.inspect(key, Math.toIntExact(MAX_FILE_BYTES));

		String extension = detectImageExtension(uploaded.content());
		// 경로의 확장자는 업로드 주소를 받을 때 고른 형식이다. 실제 내용이 그 형식과 달라도 거절한다.
		if (uploaded.size() == 0 || uploaded.size() > MAX_FILE_BYTES
				|| uploaded.size() != uploaded.content().length || extension == null
				|| !ImageContentValidator.isValid(extension, uploaded.content())
				|| !key.endsWith("." + extension)) {
			storage.delete(key);
			throw new BusinessException(ErrorCode.INVALID_FILE);
		}
		return new UploadResponse(storage.publicUrl(key));
	}

	/**
	 * 상품·배너 이미지 주소는 업로드 API가 돌려준 주소만 받는다. 빈 값(이미지 없음)은 통과시킨다.
	 * 외부 주소를 막아 두면 이미지가 사라지거나 바뀌는 일이 없고, 참조 없는 이미지 정리가 우리 파일만 다루면 된다.
	 */
	public void requireUploadedImageUrl(String url) {
		if (StringUtils.hasText(url) && !isUploadedImageUrl(url)) {
			throw new BusinessException(ErrorCode.INVALID_IMAGE_URL);
		}
	}

	/** 업로드 API가 돌려준 주소인지 */
	public boolean isUploadedImageUrl(String url) {
		return fileStorage.isStoredUrl(url);
	}

	private PresignedUploadStorage presignedStorage() {
		PresignedUploadStorage storage = presignedUploadStorage.getIfAvailable();
		if (storage == null) {
			throw new BusinessException(ErrorCode.PRESIGNED_UPLOAD_NOT_SUPPORTED);
		}
		return storage;
	}

	/**
	 * 파일 내용의 앞부분(시그니처)으로 이미지 종류를 판별한다. 실제 디코딩 검증은 ImageContentValidator가 맡는다.
	 * 클라이언트가 보낸 파일명과 Content-Type은 얼마든지 꾸밀 수 있어 믿지 않는다.
	 */
	private String detectImageExtension(byte[] content) {
		if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
			return "jpg";
		}
		if (startsWith(content, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
			return "png";
		}
		if (startsWith(content, 'G', 'I', 'F', '8')) {
			return "gif";
		}
		if (content.length >= 12 && startsWith(content, 'R', 'I', 'F', 'F')
				&& content[8] == 'W' && content[9] == 'E' && content[10] == 'B' && content[11] == 'P') {
			return "webp";
		}
		return null;
	}

	private boolean startsWith(byte[] content, int... signature) {
		if (content.length < signature.length) {
			return false;
		}
		for (int i = 0; i < signature.length; i++) {
			if ((content[i] & 0xFF) != signature[i]) {
				return false;
			}
		}
		return true;
	}
}
