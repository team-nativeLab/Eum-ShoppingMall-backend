package com.example.shopping.domain.product.service;

import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.product.dto.response.AdminProductDetailResponse;
import com.example.shopping.domain.product.dto.response.AdminProductSummaryResponse;
import com.example.shopping.domain.product.dto.request.ProductCreateRequest;
import com.example.shopping.domain.product.dto.request.ProductDetailFields;
import com.example.shopping.domain.product.dto.request.ProductUpdateRequest;
import com.example.shopping.domain.product.dto.request.SkuCreateRequest;
import com.example.shopping.domain.product.dto.request.SkuUpdateRequest;
import com.example.shopping.domain.product.entity.Category;
import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductImage;
import com.example.shopping.domain.product.entity.ProductSku;
import com.example.shopping.domain.product.entity.ProductSpecification;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.repository.CategoryRepository;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.domain.product.repository.ProductSkuRepository;
import com.example.shopping.domain.product.repository.SupplierRepository;
import com.example.shopping.domain.upload.service.UploadService;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.persistence.LikePatterns;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.validation.SortValidator;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminProductService {

	/** 상품 이미지 최대 장수. 첫 장이 대표 이미지다. */
	public static final int MAX_IMAGES = 10;

	private final ProductRepository productRepository;
	private final ProductSkuRepository productSkuRepository;
	private final CategoryRepository categoryRepository;
	private final ProductReadCache readCache;
	private final UploadService uploadService;
	private final SupplierRepository supplierRepository;
	private final FeaturedProductListener featuredProductListener;

	/** 상태를 지정하지 않으면 삭제된 상품을 뺀 전체(판매중·품절·비공개)를 조회한다. */
	public PageResponse<AdminProductSummaryResponse> search(ProductStatus status, Long categoryId, String keyword,
			Pageable pageable) {
		SortValidator.requireAllowed(pageable, Product.SORTABLE);
		Set<ProductStatus> statuses = status == null ? ProductStatus.MANAGEABLE : Set.of(requireManageable(status));
		String namePattern = StringUtils.hasText(keyword) ? LikePatterns.contains(keyword.trim()) : null;
		return PageResponse.from(productRepository.search(statuses, categoryId, namePattern, pageable)
				.map(AdminProductSummaryResponse::from));
	}

	public AdminProductDetailResponse getDetail(Long productId) {
		return AdminProductDetailResponse.from(find(productId));
	}

	/**
	 * 상품 등록. images(파일)를 보내면 저장하고 보낸 순서대로 갤러리로 쓴다(첫 장이 대표 이미지, #285).
	 * 파일은 다른 항목을 모두 확인한 뒤에 저장하고, 등록이 실패하면 저장한 파일은 참조 없는 이미지 정리가 지운다.
	 */
	@Transactional
	public AdminProductDetailResponse create(ProductCreateRequest request, List<MultipartFile> images) {
		List<MultipartFile> imageFiles = requireImageCount(images);
		ProductStatus status = request.status() == null ? ProductStatus.ON_SALE : requireManageable(request.status());
		requireUniqueProductCode(request.productCode(), null);
		boolean priceVisible = request.priceVisible() == null || request.priceVisible();
		Product product = Product.create(findCategory(request.categoryId()), request.name().trim(),
				request.description(), null, request.basePrice(), request.listPrice(), priceVisible, status);
		product.updateSearchAttributes(request.brand(), request.certifications(), request.recommendScore());
		product.updateDetail(detail(request));
		product.changeCollections(request.featured(), request.todayDeal());
		product.changeSupplier(requireSupplier(request.supplierId()));
		product.changeShipping(request.shippingFeeType(), request.shippingFee(), request.freeShippingThreshold());
		if (request.skus() != null) {
			request.skus().forEach(sku -> product.addSku(sku.optionName().trim(), sku.price(), sku.stock(),
					uploadedImageUrl(sku.imageUrl())));
		}
		validateVisibleProductHasSku(product);
		replaceImages(product, imageFiles);
		Product saved = productRepository.save(product);
		if (saved.isFeatured()) {
			featuredProductListener.featuredChanged(saved.getId(), true);
		}
		AdminProductDetailResponse response = AdminProductDetailResponse.from(saved);
		readCache.invalidateAfterCommit();
		return response;
	}

	/**
	 * 상품 수정. images(파일)를 보내면 갤러리를 그 파일들로 통째로 바꾸고(첫 장이 대표 이미지, #285), 보내지 않으면 이미지는 그대로 둔다.
	 * 파일은 다른 항목을 모두 확인한 뒤에 저장한다.
	 */
	@Transactional
	public AdminProductDetailResponse update(Long productId, ProductUpdateRequest request, List<MultipartFile> images) {
		List<MultipartFile> imageFiles = requireImageCount(images);
		Product product = find(productId);
		ProductStatus status = request.status() == null ? null : requireManageable(request.status());
		// 엔티티를 바꾸기 전에 확인한다. 바꾼 뒤에 조회하면 바뀐 코드가 먼저 DB에 반영돼 유니크 키 위반이 난다.
		requireUniqueProductCode(request.productCode(), productId);
		String name = request.name() == null ? null : request.name().trim();
		product.update(findCategory(request.categoryId()), name, request.description(), null,
				request.basePrice(), request.listPrice(), status);
		product.updateSearchAttributes(request.brand(), request.certifications(), request.recommendScore());
		product.updateDetail(detail(request));
		product.changeCollections(request.featured(), request.todayDeal());
		// 베스트 지정을 보냈으면 홈 베스트 목록을 맞춘다. 이미 맞으면 그대로다(#219 전에 따로 저장한 값도 여기서 맞춰진다).
		if (request.featured() != null) {
			featuredProductListener.featuredChanged(productId, product.isFeatured());
		}
		product.changeSupplier(requireSupplier(request.supplierId()));
		product.changeShipping(request.shippingFeeType(), request.shippingFee(), request.freeShippingThreshold());
		// 금액은 늘 보이는 것이 기본이다. 값이 없으면 숨겨 둔 상품도 다시 보이게 한다(#313).
		product.changePriceVisibility(request.priceVisible() == null || request.priceVisible());

		validateVisibleProductHasSku(product);
		replaceImages(product, imageFiles);
		// 새로 추가된 옵션의 ID와 갱신된 수정 시각을 응답에 싣기 위해 먼저 DB에 반영한다.
		AdminProductDetailResponse response = AdminProductDetailResponse.from(productRepository.saveAndFlush(product));
		readCache.invalidateAfterCommit();
		return response;
	}

	@Transactional
	public AdminProductDetailResponse addSku(Long productId, SkuCreateRequest request) {
		Product product = find(productId);
		product.addSku(request.optionName().trim(), request.price(), request.stock(),
				uploadedImageUrl(request.imageUrl()));
		AdminProductDetailResponse response = AdminProductDetailResponse.from(productRepository.saveAndFlush(product));
		readCache.invalidateAfterCommit();
		return response;
	}

	@Transactional
	public AdminProductDetailResponse updateSku(Long productId, Long skuId, SkuUpdateRequest request) {
		Product product = find(productId);
		ProductSku sku = findSku(product, skuId);
		sku.update(request.optionName().trim(), request.price());
		// 보내지 않았으면(null) 사진은 그대로 두고, null이나 빈 문자열을 보냈으면 지운다.
		if (request.imageUrl() != null) {
			sku.changeImage(uploadedImageUrl(request.imageUrl().orElse(null)));
		}
		AdminProductDetailResponse response = AdminProductDetailResponse.from(productRepository.saveAndFlush(product));
		readCache.invalidateAfterCommit();
		return response;
	}

	/** 주문·장바구니의 SKU 참조를 보존하고 고객 판매만 중지한다. 마지막 활성 옵션은 남겨 둔다. */
	@Transactional
	public AdminProductDetailResponse deactivateSku(Long productId, Long skuId) {
		Product product = find(productId);
		ProductSku sku = findSku(product, skuId);
		long activeCount = product.getActiveSkus().size();
		if (sku.isActive() && activeCount <= 1) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		sku.deactivate();
		AdminProductDetailResponse response = AdminProductDetailResponse.from(productRepository.saveAndFlush(product));
		readCache.invalidateAfterCommit();
		return response;
	}

	/**
	 * 재고 조정: 옵션 재고에 delta를 더한다(입고는 양수, 파손·분실·실사 차이는 음수).
	 * 최종 수량을 통째로 덮어쓰는 방식이 아니라서 조정 중에 주문이 들어와도 충돌하지 않는다. 상품의 판매 상태(품절 등)는 바꾸지 않는다.
	 */
	@Transactional
	public AdminProductDetailResponse adjustStock(Long productId, Long skuId, int delta) {
		findSku(find(productId), skuId);
		if (delta == 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (productSkuRepository.adjustStock(skuId, delta, ProductSku.MAX_STOCK) == 0) {
			throw new BusinessException(delta > 0 ? ErrorCode.STOCK_LIMIT_EXCEEDED : ErrorCode.OUT_OF_STOCK);
		}
		readCache.invalidateAfterCommit();
		// 위 쿼리가 영속성 컨텍스트를 비우므로 바뀐 재고가 반영된 상태로 다시 읽는다.
		return AdminProductDetailResponse.from(find(productId));
	}

	/** 홈 베스트 목록에서도 뺀다(#219). */
	@Transactional
	public void delete(Long productId) {
		find(productId).delete();
		featuredProductListener.productDeleted(productId);
		readCache.invalidateAfterCommit();
	}

	/** 이미 삭제된 상품은 없는 상품으로 취급한다. */
	/** 발주처를 골랐으면 있는지 확인한다. 없으면 404 */
	private Long requireSupplier(Long supplierId) {
		if (supplierId != null && !supplierRepository.existsById(supplierId)) {
			throw new BusinessException(ErrorCode.SUPPLIER_NOT_FOUND);
		}
		return supplierId;
	}

	private Product find(Long productId) {
		return productRepository.findById(productId)
				.filter(product -> ProductStatus.MANAGEABLE.contains(product.getStatus()))
				.orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
	}

	/** 보낸 이미지 파일. 없으면 빈 목록, 10장을 넘으면 400(PRODUCT_IMAGE_LIMIT_EXCEEDED) */
	private static List<MultipartFile> requireImageCount(List<MultipartFile> images) {
		if (images == null) {
			return List.of();
		}
		if (images.size() > MAX_IMAGES) {
			throw new BusinessException(ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED);
		}
		return images;
	}

	/** 파일을 보냈으면 저장하고 갤러리를 통째로 바꾼다. 대체 문구는 비워 둔다. */
	private void replaceImages(Product product, List<MultipartFile> imageFiles) {
		if (imageFiles.isEmpty()) {
			return;
		}
		product.replaceImages(uploadService.storeImages(imageFiles).stream()
				.map(image -> new ProductImage(image.url(), ""))
				.toList());
	}

	/** 요청의 상세 화면 정보. 글은 앞뒤 공백을 지운다(빈 문자열은 지운다는 뜻이라 그대로 넘긴다). */
	private Product.Detail detail(ProductDetailFields fields) {
		List<ProductSpecification> specifications = fields.specifications() == null ? null
				: fields.specifications().stream()
						.map(row -> new ProductSpecification(row.label().trim(), row.value().trim()))
						.toList();
		return new Product.Detail(trim(fields.productCode()), trim(fields.modelName()), trim(fields.summary()),
				trim(fields.countryOfOrigin()), trim(fields.shippingEstimate()), fields.descriptionFormat(),
				specifications);
	}

	/** 다른 상품이 같은 코드를 쓰면 409. 빈 값(코드 없음·지움)은 확인하지 않는다. 동시에 같은 코드로 저장하면 유니크 키가 막는다. */
	private void requireUniqueProductCode(String productCode, Long productId) {
		String code = trim(productCode);
		if (code == null || code.isEmpty()) {
			return;
		}
		boolean taken = productId == null ? productRepository.existsByProductCode(code)
				: productRepository.existsByProductCodeAndIdNot(code, productId);
		if (taken) {
			throw new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED);
		}
	}

	/** 옵션 사진 주소. 비어 있으면 없음(null)이고, 업로드 API가 돌려준 주소가 아니면 400(INVALID_IMAGE_URL) */
	private String uploadedImageUrl(String url) {
		if (!StringUtils.hasText(url)) {
			return null;
		}
		String trimmed = url.trim();
		uploadService.requireUploadedImageUrl(trimmed);
		return trimmed;
	}

	private static String trim(String value) {
		return value == null ? null : value.trim();
	}

	private ProductSku findSku(Product product, Long skuId) {
		return product.getSkus().stream()
				.filter(sku -> sku.getId().equals(skuId))
				.findFirst()
				.orElseThrow(() -> new BusinessException(ErrorCode.SKU_NOT_FOUND));
	}

	/** 고객에게 노출되는 상품은 장바구니·주문이 참조할 옵션이 하나 이상 있어야 한다. */
	private void validateVisibleProductHasSku(Product product) {
		if (ProductStatus.CUSTOMER_VISIBLE.contains(product.getStatus()) && product.getActiveSkus().isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}

	private Category findCategory(Long categoryId) {
		if (categoryId == null) {
			return null;
		}
		return categoryRepository.findById(categoryId)
				.orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
	}

	/** DELETED는 삭제 API로만 바꿀 수 있고, 직접 지정하거나 검색 조건으로 쓸 수 없다. */
	private ProductStatus requireManageable(ProductStatus status) {
		if (!ProductStatus.MANAGEABLE.contains(status)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return status;
	}
}
