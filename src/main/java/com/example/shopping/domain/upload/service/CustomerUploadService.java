package com.example.shopping.domain.upload.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.upload.dto.response.CustomerUploadResponse;
import com.example.shopping.domain.upload.entity.CustomerUpload;
import com.example.shopping.domain.upload.entity.CustomerUploadUsage;
import com.example.shopping.domain.upload.repository.CustomerUploadRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/**
 * 고객 이미지 업로드(1-3). 관리자 업로드와 같은 검사(5MB, JPG·PNG·GIF·WEBP 실제 이미지 디코딩)를 거쳐 같은 저장소에 두고,
 * 올린 회원과 fileKey를 기록한다. 리뷰·신청에는 올린 회원만, 올릴 때 정한 용도에만, 한 번만, 정리 작업이 지우기 전에만 붙일 수 있다.
 * 리뷰 사진은 공개 주소로, 신청 증빙 사진은 비공개로 저장하고 몇 분만 유효한 임시 주소를 준다(#286).
 */
@Service
public class CustomerUploadService {

	private final UploadService uploadService;
	private final FileStorage fileStorage;
	private final CustomerUploadRepository customerUploadRepository;
	/** 붙일 수 있는 기간. 참조 없는 이미지 정리(min-age)보다 1시간 짧게 두어, 지워진 파일을 붙이지 않게 한다. */
	private final Duration attachWindow;

	public CustomerUploadService(UploadService uploadService, FileStorage fileStorage,
			CustomerUploadRepository customerUploadRepository,
			@Value("${upload.cleanup.min-age-hours:24}") long cleanupMinAgeHours) {
		this.uploadService = uploadService;
		this.fileStorage = fileStorage;
		this.customerUploadRepository = customerUploadRepository;
		this.attachWindow = Duration.ofHours(Math.max(1, cleanupMinAgeHours - 1));
	}

	/** purpose가 CLAIM이면 비공개로 저장하고 임시 주소를, 아니면(REVIEW) 공개 주소를 준다. */
	@Transactional
	public CustomerUploadResponse upload(Long memberId, MultipartFile file, CustomerUploadUsage purpose) {
		if (purpose == CustomerUploadUsage.CLAIM) {
			UploadService.StoredPrivateImage image = uploadService.storePrivateImage(file);
			CustomerUpload upload = customerUploadRepository.save(CustomerUpload.createPrivate(memberId, purpose,
					image.key(), image.contentType(), image.sizeBytes()));
			FileStorage.TemporaryUrl url = fileStorage.temporaryUrl(upload.getStorageKey());
			return new CustomerUploadResponse(upload.getFileKey(), purpose, url == null ? null : url.url(),
					url == null ? null : CustomerUploadResponse.toOffset(url.expiresAt()));
		}
		UploadService.StoredImage image = uploadService.storeImage(file);
		CustomerUpload upload = customerUploadRepository.save(CustomerUpload.createPublic(memberId, purpose,
				image.url(), image.contentType(), image.sizeBytes()));
		return new CustomerUploadResponse(upload.getFileKey(), purpose, upload.getUrl(), null);
	}

	/**
	 * 내가 올린 이미지를 이 용도로 쓴다고 기록하고, 보낸 순서대로 돌려준다. 같은 트랜잭션의 리뷰·신청 저장이 실패하면 기록도 되돌린다.
	 * 남이 올렸거나, 없거나, 다른 용도로 올렸거나(#286), 이미 다른 곳에 붙였거나, 붙일 수 있는 기간이 지났거나,
	 * 같은 키를 두 번 보내면 400(UPLOAD_FILE_KEY_INVALID)
	 */
	@Transactional
	public List<CustomerUpload> use(Long memberId, List<String> fileKeys, CustomerUploadUsage usage) {
		if (fileKeys == null || fileKeys.isEmpty()) {
			return List.of();
		}
		if (new HashSet<>(fileKeys).size() != fileKeys.size()) {
			throw new BusinessException(ErrorCode.UPLOAD_FILE_KEY_INVALID);
		}
		Map<String, CustomerUpload> owned = customerUploadRepository.findOwnedForUpdate(fileKeys, memberId).stream()
				.collect(Collectors.toMap(CustomerUpload::getFileKey, Function.identity()));
		LocalDateTime now = LocalDateTime.now();
		LocalDateTime oldest = now.minus(attachWindow);
		return fileKeys.stream().map(fileKey -> {
			CustomerUpload upload = owned.get(fileKey);
			if (upload == null || upload.getPurpose() != usage || upload.isUsed()
					|| upload.getCreatedAt().isBefore(oldest)) {
				throw new BusinessException(ErrorCode.UPLOAD_FILE_KEY_INVALID);
			}
			upload.markUsed(usage, now);
			return upload;
		}).toList();
	}
}
