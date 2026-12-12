package com.example.shopping.domain.claim.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.example.shopping.domain.upload.service.ImageReferences;

import lombok.RequiredArgsConstructor;

/** 신청에 붙인 고객 업로드 이미지(1-3). 참조 없는 이미지 정리가 지우지 않게 알려 준다. */
@Component
@RequiredArgsConstructor
public class ClaimAttachmentImageReferences implements ImageReferences {

	private final JdbcTemplate jdbcTemplate;

	@Override
	public List<String> findAllImageUrls() {
		return jdbcTemplate.queryForList("select url from order_claim_attachment where url is not null", String.class);
	}

	/** 비공개로 저장한 증빙 사진(#286) */
	@Override
	public List<String> findAllPrivateKeys() {
		return jdbcTemplate.queryForList("select storage_key from order_claim_attachment where storage_key is not null",
				String.class);
	}
}
