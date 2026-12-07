package com.example.shopping.domain.upload.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

class UploadServiceTests {

	@Test
	void oversized_upload_is_rejected_before_reading_or_storage() throws Exception {
		FileStorage fileStorage = mock(FileStorage.class);
		ObjectProvider<PresignedUploadStorage> presignedStorage = mock(ObjectProvider.class);
		MultipartFile file = mock(MultipartFile.class);
		when(file.getSize()).thenReturn(UploadService.MAX_FILE_BYTES + 1);
		UploadService service = new UploadService(fileStorage, presignedStorage);

		assertThatThrownBy(() -> service.uploadImage(file))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> org.assertj.core.api.Assertions.assertThat(error.getErrorCode())
							.isEqualTo(ErrorCode.FILE_TOO_LARGE));
		verify(file, never()).getBytes();
		verifyNoInteractions(fileStorage);
	}
}
