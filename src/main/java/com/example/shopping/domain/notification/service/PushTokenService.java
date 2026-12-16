package com.example.shopping.domain.notification.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.notification.dto.request.PushTokenRequest;
import com.example.shopping.domain.notification.entity.PushToken;
import com.example.shopping.domain.notification.repository.PushTokenRepository;

import lombok.RequiredArgsConstructor;

/** 앱 푸시를 받을 기기 등록·해제. 토큰은 로그에 남기지 않는다. */
@Service
@RequiredArgsConstructor
public class PushTokenService {

	private final PushTokenRepository pushTokenRepository;

	/**
	 * 기기 등록·갱신. 같은 기기 식별자가 있으면 덮어쓰고(다른 계정이 쓰던 기기면 이 회원으로 옮긴다),
	 * 같은 토큰을 다른 기기 식별자로 등록한 줄은 지운다. 기기가 10개를 넘으면 가장 오래 등록하지 않은 기기를 지운다.
	 */
	@Transactional
	public void register(Long memberId, PushTokenRequest request) {
		LocalDateTime now = LocalDateTime.now();
		String token = request.token().strip();
		pushTokenRepository.deleteSameTokenOnOtherDevices(token, request.deviceId());
		pushTokenRepository.findByDeviceId(request.deviceId()).ifPresentOrElse(
				existing -> existing.refresh(memberId, request.platform(), token, now),
				() -> pushTokenRepository.save(PushToken.of(memberId, request.deviceId(), request.platform(), token,
						now)));
		List<PushToken> devices = pushTokenRepository.findByMemberIdOrderByLastRegisteredAtAsc(memberId);
		int excess = devices.size() - PushToken.MAX_PER_MEMBER;
		if (excess > 0) {
			pushTokenRepository.deleteAllInBatch(devices.subList(0, excess));
		}
	}

	/** 기기 해제(로그아웃·알림 끄기). 이 회원의 기기가 아니거나 없어도 성공이다. */
	@Transactional
	public void unregister(Long memberId, String deviceId) {
		pushTokenRepository.deleteByMemberIdAndDeviceId(memberId, deviceId);
	}
}
