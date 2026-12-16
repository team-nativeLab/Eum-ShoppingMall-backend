package com.example.shopping.domain.notification.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.consent.service.ConsentService;
import com.example.shopping.domain.notification.dto.request.NotificationSettingRequest;
import com.example.shopping.domain.notification.dto.response.NotificationSettingResponse;
import com.example.shopping.domain.notification.entity.NotificationCategory;
import com.example.shopping.domain.notification.entity.NotificationSetting;
import com.example.shopping.domain.notification.repository.NotificationSettingRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 앱 푸시 수신 설정. 광고성 푸시는 마케팅 정보 수신 동의(PUT /api/v1/me/marketing-consent)가 있어야 켤 수 있고,
 * 나중에 동의를 철회하면 설정값과 관계없이 보내지 않는다.
 */
@Service
@RequiredArgsConstructor
public class NotificationSettingService {

	private final NotificationSettingRepository notificationSettingRepository;
	private final ConsentService consentService;

	@Transactional(readOnly = true)
	public NotificationSettingResponse get(Long memberId) {
		return toResponse(find(memberId), consentService.marketingAgreed(memberId));
	}

	@Transactional
	public NotificationSettingResponse update(Long memberId, NotificationSettingRequest request) {
		boolean marketingAgreed = consentService.marketingAgreed(memberId);
		if (request.marketingPush() && !marketingAgreed) {
			throw new BusinessException(ErrorCode.MARKETING_CONSENT_REQUIRED);
		}
		NotificationSetting setting = notificationSettingRepository.findById(memberId)
				.orElseGet(() -> notificationSettingRepository.save(NotificationSetting.defaults(memberId)));
		setting.change(request.orderShipping(), request.claim(), request.inquiryAnswer(), request.marketingPush());
		return toResponse(setting, marketingAgreed);
	}

	/** 이 항목의 앱 푸시를 보내도 되는지 */
	@Transactional(readOnly = true)
	public boolean allowsPush(Long memberId, NotificationCategory category) {
		NotificationSetting setting = find(memberId);
		if (category == NotificationCategory.MARKETING) {
			return setting.isMarketingPush() && consentService.marketingAgreed(memberId);
		}
		return setting.allows(category);
	}

	private NotificationSetting find(Long memberId) {
		return notificationSettingRepository.findById(memberId).orElseGet(() -> NotificationSetting.defaults(memberId));
	}

	private static NotificationSettingResponse toResponse(NotificationSetting setting, boolean marketingAgreed) {
		return new NotificationSettingResponse(setting.isOrderShipping(), setting.isClaim(), setting.isInquiryAnswer(),
				setting.isMarketingPush() && marketingAgreed);
	}
}
