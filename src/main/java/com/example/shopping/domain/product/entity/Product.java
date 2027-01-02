package com.example.shopping.domain.product.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.util.StringUtils;

import com.example.shopping.global.entity.BaseTimeEntity;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends BaseTimeEntity {

	/** 관리자 상품 목록에서 ?sort=로 지정할 수 있는 정렬 기준 */
	public static final Set<String> SORTABLE = Set.of("id", "name", "basePrice", "createdAt", "recommendScore",
			"salesCount");

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "category_id")
	private Category category;

	@Column(nullable = false, length = 200)
	private String name;

	@Column(length = 100)
	private String brand;

	@Column(columnDefinition = "TEXT")
	private String description;

	// 대표 이미지. 파일 업로드 API가 돌려준 URL을 넣는다.
	@Column(length = 500)
	private String imageUrl;

	// 금액은 원 단위 정수
	@Column(nullable = false)
	private long basePrice;

	// 정가. 판매가(basePrice)보다 높으면 화면에 할인 전 가격으로 줄을 그어 보여 준다. 없으면 null
	private Long listPrice;

	// false면 "금액 미표시" 상품 (WEB-006)
	@Column(nullable = false)
	private boolean priceVisible = true;

	// 받은 안전 인증들. 인증 종류 필터와 "안전 인증 제품만 보기"에 쓴다.
	@ElementCollection
	@CollectionTable(name = "product_certification", joinColumns = @JoinColumn(name = "product_id"),
			foreignKey = @ForeignKey(name = "fk_product_certification_product"))
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "certification", nullable = false, length = 30)
	private Set<Certification> certifications = new HashSet<>();

	// 추천순 정렬에 쓰는 점수. 관리자가 정하며 클수록 앞에 나온다.
	@ColumnDefault("0")
	@Column(nullable = false)
	private int recommendScore;

	// 결제 완료된 누적 판매 수량. 인기순 정렬에 쓴다. 주문이 취소되면 그만큼 줄어든다.
	@ColumnDefault("0")
	@Column(nullable = false)
	private long salesCount;

	// 보이는 리뷰 수와 별점 합계. 목록마다 리뷰를 세지 않도록 리뷰를 쓰거나 숨길 때 함께 바꾼다(ProductRepository.adjustReviewStats).
	@ColumnDefault("0")
	@Column(nullable = false)
	private int reviewCount;

	@ColumnDefault("0")
	@Column(nullable = false)
	private int ratingSum;

	// 베스트 상품 목록(?collection=featured)에 넣을지(#207). 홈의 베스트 영역은 홈 편성에서 고른 목록을 쓴다.
	@ColumnDefault("false")
	@Column(nullable = false)
	private boolean featured;

	// 오늘의 상품 목록(?collection=today)에 넣을지(#207)
	@ColumnDefault("false")
	@Column(nullable = false)
	private boolean todayDeal;

	// 발주처(#208). 관리자만 본다. 상품에 연결된 발주처는 지울 수 없다(fk_product_supplier).
	@Column(name = "supplier_id")
	private Long supplierId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private ProductStatus status = ProductStatus.ON_SALE;

	@OneToMany(mappedBy = "product", cascade = CascadeType.ALL)
	private List<ProductSku> skus = new ArrayList<>();

	// 관리자가 붙이는 상품 코드. 상품끼리 겹치지 않는다. 없으면 null
	@Column(unique = true, length = 50)
	private String productCode;

	@Column(length = 100)
	private String modelName;

	// 목록·상세 위쪽에 보이는 한 줄 요약
	@Column(length = 300)
	private String summary;

	@Column(length = 50)
	private String countryOfOrigin;

	// 상품별 배송 예정 안내(예: 평일 기준 2~3일 이내 출고)
	@Column(length = 100)
	private String shippingEstimate;

	// 상품별 배송비 방식(#283). DEFAULT면 쇼핑몰 기본 배송비 정책을 따른다.
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'DEFAULT'")
	@Column(nullable = false, length = 20)
	private ShippingFeeType shippingFeeType = ShippingFeeType.DEFAULT;

	// 상품별 배송비(원). FIXED·CONDITIONAL_FREE에서만 쓰고 다른 방식이면 null
	private Long shippingFee;

	// 조건부 무료 기준(원). 이 상품 금액이 이 값 이상이면 무료. CONDITIONAL_FREE에서만 쓰고 다른 방식이면 null
	private Long freeShippingThreshold;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'PLAIN'")
	@Column(nullable = false, length = 20)
	private ProductDescriptionFormat descriptionFormat = ProductDescriptionFormat.PLAIN;

	// 상세 갤러리. 첫 이미지가 대표 이미지(imageUrl)다.
	@ElementCollection
	@CollectionTable(name = "product_image", joinColumns = @JoinColumn(name = "product_id"),
			foreignKey = @ForeignKey(name = "fk_product_image_product"))
	@OrderColumn(name = "sort_order")
	private List<ProductImage> images = new ArrayList<>();

	@ElementCollection
	@CollectionTable(name = "product_specification", joinColumns = @JoinColumn(name = "product_id"),
			foreignKey = @ForeignKey(name = "fk_product_specification_product"))
	@OrderColumn(name = "sort_order")
	private List<ProductSpecification> specifications = new ArrayList<>();

	/** @param listPrice 정가. 없으면 null 또는 0 */
	public static Product create(Category category, String name, String description, String imageUrl, long basePrice,
			Long listPrice, boolean priceVisible, ProductStatus status) {
		Product product = new Product();
		product.category = category;
		product.name = name;
		product.description = blankToNull(description);
		product.imageUrl = blankToNull(imageUrl);
		product.basePrice = basePrice;
		product.listPrice = zeroToNull(listPrice);
		product.priceVisible = priceVisible;
		product.status = status;
		return product;
	}

	/** null인 항목은 바꾸지 않는다. 설명·이미지는 빈 문자열을, 정가는 0을 주면 지운다. */
	public void update(Category category, String name, String description, String imageUrl, Long basePrice,
			Long listPrice, ProductStatus status) {
		if (category != null) {
			this.category = category;
		}
		if (name != null) {
			this.name = name;
		}
		if (description != null) {
			this.description = blankToNull(description);
		}
		if (imageUrl != null) {
			this.imageUrl = blankToNull(imageUrl);
		}
		if (basePrice != null) {
			this.basePrice = basePrice;
		}
		if (listPrice != null) {
			this.listPrice = zeroToNull(listPrice);
		}
		if (status != null) {
			this.status = status;
		}
	}

	/**
	 * 검색 필터·정렬에 쓰는 값. null인 항목은 바꾸지 않는다.
	 * 브랜드는 빈 문자열을, 인증은 빈 목록을 주면 지운다. 인증은 보낸 목록으로 통째로 바꾼다.
	 */
	public void updateSearchAttributes(String brand, Collection<Certification> certifications,
			Integer recommendScore) {
		if (brand != null) {
			this.brand = blankToNull(brand);
		}
		if (certifications != null) {
			this.certifications.clear();
			this.certifications.addAll(certifications);
		}
		if (recommendScore != null) {
			this.recommendScore = recommendScore;
		}
	}

	/** 발주처 지정(#208). null이면 바꾸지 않는다. */
	public void changeSupplier(Long supplierId) {
		if (supplierId != null) {
			this.supplierId = supplierId;
		}
	}

	/** 베스트·오늘의 상품 지정(#207). null인 항목은 바꾸지 않는다. */
	public void changeCollections(Boolean featured, Boolean todayDeal) {
		if (featured != null) {
			this.featured = featured;
		}
		if (todayDeal != null) {
			this.todayDeal = todayDeal;
		}
	}

	/** 상세 화면 정보. null인 항목은 바꾸지 않는다. 글은 빈 문자열을 주면 지우고, 사양은 보낸 목록으로 통째로 바꾼다. */
	public void updateDetail(Detail detail) {
		if (detail.productCode() != null) {
			this.productCode = blankToNull(detail.productCode());
		}
		if (detail.modelName() != null) {
			this.modelName = blankToNull(detail.modelName());
		}
		if (detail.summary() != null) {
			this.summary = blankToNull(detail.summary());
		}
		if (detail.countryOfOrigin() != null) {
			this.countryOfOrigin = blankToNull(detail.countryOfOrigin());
		}
		if (detail.shippingEstimate() != null) {
			this.shippingEstimate = blankToNull(detail.shippingEstimate());
		}
		if (detail.descriptionFormat() != null) {
			this.descriptionFormat = detail.descriptionFormat();
		}
		if (detail.specifications() != null) {
			this.specifications.clear();
			this.specifications.addAll(detail.specifications());
		}
	}

	/**
	 * 상품별 배송비(#283). 보낸 값만 바꾸고 나머지는 지금 값을 쓴 뒤, 방식에 맞는지 확인한다.
	 * 방식에 쓰지 않는 금액은 지운다(DEFAULT·FREE면 배송비와 기준, FIXED면 기준).
	 */
	public void changeShipping(ShippingFeeType type, Long fee, Long threshold) {
		if (type == null && fee == null && threshold == null) {
			return;
		}
		ShippingFeeType nextType = type == null ? this.shippingFeeType : type;
		Long nextFee = fee == null ? this.shippingFee : fee;
		Long nextThreshold = threshold == null ? this.freeShippingThreshold : threshold;
		boolean needsFee = nextType == ShippingFeeType.FIXED || nextType == ShippingFeeType.CONDITIONAL_FREE;
		boolean needsThreshold = nextType == ShippingFeeType.CONDITIONAL_FREE;
		if ((needsFee && nextFee == null) || (needsThreshold && nextThreshold == null)) {
			throw new BusinessException(ErrorCode.PRODUCT_SHIPPING_FEE_INVALID);
		}
		this.shippingFeeType = nextType;
		this.shippingFee = needsFee ? nextFee : null;
		this.freeShippingThreshold = needsThreshold ? nextThreshold : null;
	}

	/** 상세 화면 정보. 의미는 updateDetail 참고 */
	public record Detail(String productCode, String modelName, String summary, String countryOfOrigin,
			String shippingEstimate, ProductDescriptionFormat descriptionFormat,
			List<ProductSpecification> specifications) {
	}

	/** 상세 갤러리를 통째로 바꾸고 대표 이미지를 첫 이미지로 맞춘다(#285). */
	public void replaceImages(List<ProductImage> images) {
		this.images.clear();
		this.images.addAll(images);
		this.imageUrl = this.images.isEmpty() ? null : this.images.get(0).getUrl();
	}

	/** @param imageUrl 옵션 사진 주소. 없으면 null */
	public void addSku(String optionName, long price, int stock, String imageUrl) {
		skus.add(ProductSku.create(this, optionName, price, stock, imageUrl));
	}

	public List<ProductSku> getActiveSkus() {
		return skus.stream().filter(ProductSku::isActive).toList();
	}

	public void changePriceVisibility(boolean priceVisible) {
		this.priceVisible = priceVisible;
	}

	/** 소프트 삭제. 주문 내역이 참조하므로 행은 지우지 않는다. 베스트 지정도 푼다(홈 베스트 목록에서도 빠진다, #219). */
	public void delete() {
		this.status = ProductStatus.DELETED;
		this.featured = false;
	}

	/** 보이는 리뷰의 평균 별점(소수 첫째 자리). 리뷰가 없으면 null */
	public Double getRating() {
		return reviewCount <= 0 ? null : Math.round(ratingSum * 10.0 / reviewCount) / 10.0;
	}

	/**
	 * 실제 판매가. 판매 중인 옵션 중 가장 낮은 가격이고, 옵션이 없으면 대표 판매가(basePrice)다(#305).
	 * 가격대 필터·가격순 정렬·할인 판정(ProductSearchRepositoryImpl.salePrice)과 같은 기준이어야 한다.
	 */
	public long getSalePrice() {
		return getActiveSkus().stream().mapToLong(ProductSku::getPrice).min().orElse(basePrice);
	}

	/** 고객에게 보여 주는 판매가. 금액 미표시 상품은 가격을 응답에 싣지 않도록 null을 돌려준다. */
	public Long getDisplayPrice() {
		return priceVisible ? getSalePrice() : null;
	}

	/** 정가도 판매가와 함께 숨긴다. */
	public Long getDisplayListPrice() {
		return priceVisible ? listPrice : null;
	}

	/** 인증을 정해진 순서(KCs 안전인증, 자율안전확인, 형식승인)로 돌려준다. */
	public Set<Certification> getCertifications() {
		return certifications.isEmpty() ? EnumSet.noneOf(Certification.class) : EnumSet.copyOf(certifications);
	}

	/**
	 * 품절 여부. 관리자가 품절로 지정했거나, 옵션이 있는데 모든 옵션의 재고가 없으면 품절이다.
	 * 옵션이 하나도 없는 상품(견적 상품 등)은 재고로 판단하지 않는다.
	 */
	public boolean isSoldOut() {
		List<ProductSku> activeSkus = getActiveSkus();
		return status == ProductStatus.SOLD_OUT
				|| (!activeSkus.isEmpty() && activeSkus.stream().allMatch(sku -> sku.getStock() <= 0));
	}

	/** 옵션이 여러 개라 장바구니에 담기 전에 옵션을 골라야 하는지 */
	public boolean isOptionRequired() {
		return getActiveSkus().size() > 1;
	}

	/** 옵션이 하나뿐이면 그 옵션. 목록에서 옵션 선택 없이 바로 장바구니에 담을 때 쓴다. */
	public Long getDefaultSkuId() {
		List<ProductSku> activeSkus = getActiveSkus();
		return activeSkus.size() == 1 ? activeSkus.getFirst().getId() : null;
	}

	private static String blankToNull(String value) {
		return StringUtils.hasText(value) ? value.trim() : null;
	}

	private static Long zeroToNull(Long value) {
		return value == null || value == 0 ? null : value;
	}
}
