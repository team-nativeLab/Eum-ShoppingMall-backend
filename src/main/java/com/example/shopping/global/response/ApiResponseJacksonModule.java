package com.example.shopping.global.response;

import java.util.List;

import org.springframework.stereotype.Component;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

/**
 * 성공 응답은 값이 없어도 data를 빼지 않고 null로 보낸다(#263). 실패 응답은 지금처럼 data를 뺀다.
 * ApiResponse는 null인 필드를 빼므로(JsonInclude.NON_NULL), 이 모듈이 없으면 대표 브랜드가 없을 때 data 키가 사라져
 * 프론트가 {success, code, message, data} 형식으로 읽지 못한다. 돌려줄 값이 없는 API(ApiResponse&lt;Void&gt;, 삭제 등)도
 * 같은 규칙을 따른다. Spring 7의 JSON 변환기는 응답 객체의 실제 클래스로 쓰므로 선언한 타입(Void)으로는 나눌 수 없다.
 * Spring Boot가 JacksonModule 빈을 HTTP 응답에 쓰는 JsonMapper에 등록한다.
 */
@Component
public class ApiResponseJacksonModule extends SimpleModule {

	public ApiResponseJacksonModule() {
		super(ApiResponseJacksonModule.class.getSimpleName());
		setSerializerModifier(new DataModifier());
	}

	/** ApiResponse의 data 필드를 NullDataWriter로 바꾼다. */
	static final class DataModifier extends ValueSerializerModifier {

		private static final long serialVersionUID = 1L;

		@Override
		public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier beanDesc,
				List<BeanPropertyWriter> properties) {
			if (ApiResponse.class.equals(beanDesc.getBeanClass())) {
				properties.replaceAll(property -> "data".equals(property.getName()) ? new NullDataWriter(property)
						: property);
			}
			return properties;
		}
	}

	/** 성공 응답이면 data가 null이어도 "data": null로 쓴다. 실패 응답은 원래대로 뺀다. */
	static final class NullDataWriter extends BeanPropertyWriter {

		private static final long serialVersionUID = 1L;

		NullDataWriter(BeanPropertyWriter base) {
			super(base);
		}

		@Override
		public void serializeAsProperty(Object bean, JsonGenerator g, SerializationContext ctxt) throws Exception {
			if (bean instanceof ApiResponse<?> response && response.success() && response.data() == null) {
				g.writeName(_name);
				g.writeNull();
				return;
			}
			super.serializeAsProperty(bean, g, ctxt);
		}
	}
}
