package com.example.shopping.domain.upload.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.upload.entity.CustomerUpload;

import jakarta.persistence.LockModeType;

public interface CustomerUploadRepository extends JpaRepository<CustomerUpload, Long> {

	/** 이 회원이 올린 업로드 중 키가 맞는 것. 같은 파일을 두 요청이 동시에 붙이지 못하게 잠근다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from CustomerUpload u where u.fileKey in :fileKeys and u.memberId = :memberId")
	List<CustomerUpload> findOwnedForUpdate(@Param("fileKeys") Collection<String> fileKeys,
			@Param("memberId") Long memberId);
}
