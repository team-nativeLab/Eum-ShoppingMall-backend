package com.example.shopping.domain.member.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberRole;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.notification.repository.NotificationMessageRepository;
import com.example.shopping.domain.notification.service.NotificationService;
import com.example.shopping.global.validation.ContactFormats;

import lombok.extern.slf4j.Slf4j;

/**
 * 이메일(아이디) 찾기(#234). 이름과 휴대폰 번호가 맞는 회원에게, 가입한 휴대폰 번호로 이메일을 알림톡으로 보낸다.
 * 화면에는 계정이 있는지 보여 주지 않으므로 응답은 늘 같다(이메일 인증번호 발송과 같은 방식).
 * 남의 휴대폰으로 알림을 잇달아 보내지 못하게 같은 번호에는 하루 3통까지만 보내고, 요청은 IP별로 제한한다(ApiPolicy).
 * 관리자 계정은 찾지 않는다. 보내는 글은 회원의 저장된 이름과 이메일뿐이라 요청에 쓴 글이 알림에 실리지 않는다.
 */
@Slf4j
@Service
public class FindEmailService {

	public static final String REFERENCE_TYPE = "FIND_EMAIL";
	static final int DAILY_LIMIT_PER_PHONE = 3;
	private static final int MAX_ACCOUNTS = 5;

	private final MemberRepository memberRepository;
	private final NotificationMessageRepository notificationMessageRepository;
	private final NotificationService notificationService;
	private final String templateCode;

	public FindEmailService(MemberRepository memberRepository,
			NotificationMessageRepository notificationMessageRepository, NotificationService notificationService,
			@Value("${app.notification.alimtalk.find-email-template:FIND_EMAIL}") String templateCode) {
		this.memberRepository = memberRepository;
		this.notificationMessageRepository = notificationMessageRepository;
		this.notificationService = notificationService;
		this.templateCode = templateCode;
	}

	/** 맞는 회원이 없거나 오늘 보낼 수 있는 수를 넘었으면 아무것도 하지 않는다. 어느 경우든 응답은 같다. */
	@Transactional
	public void sendEmails(String name, String phone) {
		String normalizedPhone = ContactFormats.phone(phone);
		List<Member> members = memberRepository.findTop5ByNameAndPhoneAndStatusAndRoleOrderByIdAsc(name.trim(),
				normalizedPhone, MemberStatus.ACTIVE, MemberRole.USER);
		if (members.isEmpty()) {
			return;
		}
		long sentToday = notificationMessageRepository.countByReferenceTypeAndRecipientAndCreatedAtAfter(
				REFERENCE_TYPE, normalizedPhone, LocalDateTime.now().minusDays(1));
		if (sentToday >= DAILY_LIMIT_PER_PHONE) {
			log.info("이메일 찾기 알림을 보내지 않습니다: 같은 번호로 하루 {}통을 넘었습니다.", DAILY_LIMIT_PER_PHONE);
			return;
		}
		Map<String, String> variables = new LinkedHashMap<>();
		variables.put("이름", members.get(0).getName());
		variables.put("이메일", members.stream().limit(MAX_ACCOUNTS).map(Member::getEmail)
				.collect(Collectors.joining(", ")));
		notificationService.enqueueAlimtalk(normalizedPhone, templateCode, variables, REFERENCE_TYPE,
				members.get(0).getId());
	}
}
