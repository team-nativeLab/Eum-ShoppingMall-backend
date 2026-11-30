package com.example.shopping.domain.payment.gateway;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 환불 계좌를 받을 수 있는 은행(#241). 토스페이먼츠 은행 코드(두 자리)와 이름이다.
 * 출처: https://docs.tosspayments.com/codes/org-codes 의 은행 코드 표. 토스가 은행을 더하면 여기에 더한다.
 */
public enum RefundBank {
	KYONGNAM("39", "경남은행"),
	GWANGJU("34", "광주은행"),
	LOCAL_NONGHYEOP("12", "단위농협(지역농축협)"),
	BUSAN("32", "부산은행"),
	SAEMAUL("45", "새마을금고"),
	SANLIM("64", "산림조합"),
	SHINHAN("88", "신한은행"),
	SHINHYEOP("48", "신협"),
	CITI("27", "씨티은행"),
	WOORI("20", "우리은행"),
	POST("71", "우체국예금보험"),
	SAVING_BANK("50", "저축은행중앙회"),
	JEONBUK("37", "전북은행"),
	JEJU("35", "제주은행"),
	KAKAO_BANK("90", "카카오뱅크"),
	K_BANK("89", "케이뱅크"),
	TOSS_BANK("92", "토스뱅크"),
	HANA("81", "하나은행"),
	HSBC("54", "홍콩상하이은행"),
	BANK_OF_AMERICA("60", "Bank of America"),
	IBK("03", "IBK기업은행"),
	KOOKMIN("06", "KB국민은행"),
	DAEGU("31", "iM뱅크(대구)"),
	KDB("02", "한국산업은행"),
	NONGHYEOP("11", "NH농협은행"),
	SC("23", "SC제일은행"),
	SUHYEOP("07", "Sh수협은행"),
	SUHYEOP_LOCAL("30", "수협중앙회");

	private static final Map<String, RefundBank> BY_CODE = Arrays.stream(values())
			.collect(Collectors.toUnmodifiableMap(RefundBank::code, Function.identity()));

	private final String code;
	private final String displayName;

	RefundBank(String code, String displayName) {
		this.code = code;
		this.displayName = displayName;
	}

	public String code() {
		return code;
	}

	public String displayName() {
		return displayName;
	}

	public static boolean isKnown(String code) {
		return code != null && BY_CODE.containsKey(code);
	}
}
