package com.example.shopping.domain.member.identity;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** 휴대폰 본인인증 대행사 연결(#239). 응답이 늦어도 요청이 오래 붙잡히지 않게 연결·응답 대기 시간을 제한한다. */
@Configuration
@EnableConfigurationProperties(IdentityVerificationProperties.class)
public class IdentityVerificationConfig {

	@Bean
	IdentityVerificationClient identityVerificationClient(IdentityVerificationProperties properties) {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		return new PortOneIdentityVerificationClient(RestClient.builder().requestFactory(requestFactory).build(),
				properties, Clock.systemUTC());
	}
}
