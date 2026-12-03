package com.example.shopping.domain.order.entity;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/** 우편번호 범위 목록(#254). "40200-40240, 23100"처럼 쉼표·공백·줄바꿈으로 구분하고, 한 개는 그 번호만 뜻한다. */
final class ZipRanges {

	private static final Pattern SEPARATOR = Pattern.compile("[,\\s]+");
	private static final Pattern RANGE = Pattern.compile("\\d{5}(-\\d{5})?");

	private ZipRanges() {
	}

	/** 형식을 확인하고 "40200-40240,23100"처럼 정리한다. 형식이 틀리거나 시작이 끝보다 크면 400 */
	static String normalize(String ranges) {
		String trimmed = ranges.trim();
		if (trimmed.isEmpty()) {
			return "";
		}
		String normalized = Arrays.stream(SEPARATOR.split(trimmed))
				.peek(ZipRanges::validate)
				.collect(Collectors.joining(","));
		if (normalized.length() > 4000) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return normalized;
	}

	static boolean contains(String ranges, int zip) {
		if (ranges == null || ranges.isEmpty()) {
			return false;
		}
		for (String range : ranges.split(",")) {
			int dash = range.indexOf('-');
			int start = Integer.parseInt(dash < 0 ? range : range.substring(0, dash));
			int end = dash < 0 ? start : Integer.parseInt(range.substring(dash + 1));
			if (zip >= start && zip <= end) {
				return true;
			}
		}
		return false;
	}

	/** 다섯 자리 우편번호면 숫자로, 아니면 null */
	static Integer parse(String zipCode) {
		if (zipCode == null || !zipCode.trim().matches("\\d{5}")) {
			return null;
		}
		return Integer.parseInt(zipCode.trim());
	}

	private static void validate(String range) {
		if (!RANGE.matcher(range).matches()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		int dash = range.indexOf('-');
		if (dash > 0 && Integer.parseInt(range.substring(0, dash)) > Integer.parseInt(range.substring(dash + 1))) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}
}
