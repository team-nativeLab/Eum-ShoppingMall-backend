package com.example.shopping.domain.member.entity;

/**
 * 사업자등록번호(#283). 숫자 10자리이고 마지막 자리는 국세청 검증 규칙의 검증 숫자다. 저장은 숫자만, 보여 줄 때는 000-00-00000이다.
 * 개인 사업자는 개인 정보이므로 로그에 남기지 않는다.
 */
public final class BusinessRegistrationNumber {

	private static final int[] WEIGHTS = { 1, 3, 7, 1, 3, 7, 1, 3, 5 };

	private BusinessRegistrationNumber() {
	}

	/** 하이픈을 뺀 숫자 10자리. 형식이 맞지 않으면 null */
	public static String normalize(String value) {
		if (value == null) {
			return null;
		}
		String digits = value.replace("-", "");
		return digits.matches("\\d{10}") ? digits : null;
	}

	/** 숫자 10자리의 검증 숫자가 맞는지 */
	public static boolean isValid(String digits) {
		if (digits == null || !digits.matches("\\d{10}")) {
			return false;
		}
		int sum = 0;
		for (int i = 0; i < WEIGHTS.length; i++) {
			sum += (digits.charAt(i) - '0') * WEIGHTS[i];
		}
		sum += (digits.charAt(8) - '0') * 5 / 10;
		return (10 - sum % 10) % 10 == digits.charAt(9) - '0';
	}

	/** 000-00-00000. 숫자 10자리가 아니면 그대로 */
	public static String format(String digits) {
		if (digits == null || digits.length() != 10) {
			return digits;
		}
		return digits.substring(0, 3) + "-" + digits.substring(3, 5) + "-" + digits.substring(5);
	}
}
