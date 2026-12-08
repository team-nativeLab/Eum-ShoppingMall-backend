package com.example.shopping.domain.home.controller;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.home.dto.CompanyInfo;
import com.example.shopping.domain.home.dto.response.AppConfigResponse;
import com.example.shopping.domain.home.dto.response.ContentResponse;
import com.example.shopping.domain.home.dto.response.HomeResponse;
import com.example.shopping.domain.home.service.CompanyInfoService;
import com.example.shopping.domain.home.service.HomeService;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 메인 화면, 사업자 정보, 고정 콘텐츠, 앱 구동 설정(누구나) */
@Tag(name = "메인")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@EnableConfigurationProperties(AppConfigResponse.class)
public class HomeController {

	private static final String HOME_EXAMPLE = """
			{"success":true,"code":"SUCCESS","message":"OK","data":{
			  "banners":[],"newProducts":[],"heroSlides":[],
			  "promoBanners":[
			    {"id":"mock-promo-1","title":["현장을 위한","맞춤 안전 솔루션"],
			     "description":"공간과 환경에 맞는\\n최적의 솔루션을 제안합니다.",
			     "imageUrl":"/assets/web/promo-blueprint-v2.webp","tone":"dark",
			     "destination":"/category/respiratory-protection"},
			    {"id":"mock-promo-2","title":["작은 변화가","큰 안전을 만듭니다."],
			     "description":"안전맛집이 제안하는\\n안전 솔루션을 경험해 보십시오.",
			     "imageUrl":"/assets/web/promo-concrete-v2.webp","tone":"light",
			     "destination":"/category/hand-protection"},
			    {"id":"mock-promo-3","title":["지속 가능한","안전의 가치"],
			     "description":"지금도, 더 안전한 내일을 위해\\n안전맛집이 함께합니다.",
			     "imageUrl":"/assets/web/promo-forest-v2.webp","tone":"dark",
			     "destination":"/discounts"}
			  ],"serviceBenefits":[],"featuredProducts":[]
			},"timestamp":"2026-12-07T12:00:00+09:00"}
			""";

	private static final String COMPANY_EMPTY_EXAMPLE = """
			{"success":true,"code":"SUCCESS","message":"OK","data":{
			  "companyName":"","representative":"","businessRegistrationNumber":"","mailOrderSalesNumber":"",
			  "address":"","email":"","quoteEmail":null,"privacyOfficer":"","customerCenterPhone":"",
			  "customerCenterTel":null,"customerCenterHours":""
			},"timestamp":"2026-12-07T12:00:00+09:00"}
			""";

	private static final String CONTENT_EMPTY_EXAMPLE = """
			{"success":true,"code":"SUCCESS","message":"OK",
			 "data":{"code":"company","title":"","body":"","updatedAt":null},
			 "timestamp":"2026-12-07T12:00:00+09:00"}
			""";

	private final HomeService homeService;
	private final CompanyInfoService companyInfoService;
	private final AppConfigResponse appConfig;

	/** WEB-001, 002 메인 콘텐츠 (관리자 홈 편성, 노출 중인 배너, 신상품) */
	@GetMapping("/home")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
			description = "프로모션 카드 제목은 줄 순서대로 title 배열에 담고, description은 줄바꿈을 포함한 문자열로 반환한다.",
			content = @Content(mediaType = "application/json", examples = @ExampleObject(name = "프로모션 카드 포함 홈 응답", value = HOME_EXAMPLE)))
	public ApiResponse<HomeResponse> home() {
		return ApiResponse.ok(homeService.getHome());
	}

	/**
	 * 푸터의 사업자·고객센터 정보. 관리자가 아직 저장하지 않았어도 200이며, 같은 모양으로 문자열 항목은 빈 문자열,
	 * quoteEmail·customerCenterTel은 null을 준다(companyName이 빈 문자열이면 저장 전이다). 404를 주지 않는다.
	 */
	@GetMapping("/company")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
			description = "저장한 사업자 정보. 저장 전이면 문자열 항목은 빈 문자열, quoteEmail·customerCenterTel은 null이다.",
			content = @Content(mediaType = "application/json", examples = {
					@ExampleObject(name = "저장 전", value = COMPANY_EMPTY_EXAMPLE) }))
	public ApiResponse<CompanyInfo> company() {
		return ApiResponse.ok(companyInfoService.get());
	}

	/**
	 * WEB-025 회사소개(company)·이용약관(terms)·개인정보처리방침(privacy-policy) 등 서버가 허용한 고정 콘텐츠.
	 * 아직 등록하지 않은 콘텐츠도 200이며 title·body는 빈 문자열, updatedAt은 null이다(404를 주지 않는다).
	 * 서버가 허용하지 않는 code는 400(INVALID_INPUT)이다.
	 *
	 * @param code 콘텐츠 코드(company, terms, privacy-policy)
	 */
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
			description = "등록한 콘텐츠. 등록 전이면 title·body가 빈 문자열이고 updatedAt이 null이다.",
			content = @Content(mediaType = "application/json", examples = {
					@ExampleObject(name = "등록 전", value = CONTENT_EMPTY_EXAMPLE) }))
	@GetMapping("/contents/{code}")
	public ApiResponse<ContentResponse> content(@PathVariable String code) {
		return ApiResponse.ok(homeService.getContent(code));
	}

	/** APP-001 앱 구동 설정 (버전, 점검 여부) */
	@GetMapping("/app/config")
	public ApiResponse<AppConfigResponse> appConfig() {
		return ApiResponse.ok(appConfig);
	}
}
