package com.example.shopping.global.request;

import java.util.Optional;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * 수정 요청에서 "보내지 않음"과 "null"을 구분하는 글 항목. 보내지 않으면 null(그대로 둔다), null을 보내면 빈 Optional(지운다)이다.
 * Jackson은 기본으로 둘 다 빈 Optional로 읽으므로, 구분해야 하는 항목에 @JsonDeserialize(using = ...)로 붙인다.
 */
public class NullableTextDeserializer extends ValueDeserializer<Optional<String>> {

	@Override
	public Optional<String> deserialize(JsonParser parser, DeserializationContext context) {
		return Optional.ofNullable(context.readValue(parser, String.class));
	}

	@Override
	public Object getNullValue(DeserializationContext context) {
		return Optional.empty();
	}

	@Override
	public Object getAbsentValue(DeserializationContext context) {
		return null;
	}
}
