package com.example.shopping.domain.product.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;

import com.example.shopping.domain.cart.entity.CartItem;
import com.example.shopping.domain.product.dto.response.CategoryResponse;
import com.example.shopping.domain.product.dto.response.ProductDetailResponse;
import com.example.shopping.domain.product.dto.response.ProductFacetsResponse;
import com.example.shopping.domain.product.dto.response.ProductFacetsResponse.FacetItem;
import com.example.shopping.domain.product.dto.request.ProductSearchRequest;
import com.example.shopping.domain.product.dto.response.ProductSuggestionResponse;
import com.example.shopping.domain.product.dto.response.ProductSummaryResponse;
import com.example.shopping.domain.product.entity.Category;
import com.example.shopping.domain.product.entity.Certification;
import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.repository.CategoryRepository;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.domain.product.repository.ProductSearchCondition;
import com.example.shopping.domain.product.repository.ProductSearchRepository.CategoryBrandCount;
import com.example.shopping.domain.product.repository.ProductCollection;
import com.example.shopping.domain.product.repository.ProductSort;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.validation.SortValidator;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

	/** 한 번에 상세를 받을 수 있는 상품 수. 장바구니에 담을 수 있는 상품 종류 수(CartItem.MAX_KINDS)와 같다. */
	static final int MAX_DETAIL_IDS = CartItem.MAX_KINDS;
	private static final TypeReference<List<CategoryResponse>> CATEGORY_LIST = new TypeReference<>() {};
	private static final TypeReference<List<ProductSuggestionResponse>> SUGGESTION_LIST = new TypeReference<>() {};
	private static final TypeReference<PageResponse<ProductSummaryResponse>> SEARCH_PAGE = new TypeReference<>() {};
	private static final TypeReference<List<ProductSummaryResponse>> SUMMARY_LIST = new TypeReference<>() {};

	/** 검색창 자동 완성에 보여 줄 최대 개수 */
	private static final int SUGGESTION_LIMIT = 5;

	/** 연관·추천 상품의 기본 개수와 최대 개수 */
	public static final int DEFAULT_COLLECTION_LIMIT = 10;
	public static final int MAX_COLLECTION_LIMIT = 20;

	/** 검색어 길이와 한 번에 고를 수 있는 브랜드 수. 매우 긴 검색어나 수천 개의 브랜드로 DB에 부하를 주지 못하게 한다. */
	private static final int MAX_KEYWORD_LENGTH = 100;
	private static final int MAX_BRANDS = 50;

	private final ProductRepository productRepository;
	private final CategoryRepository categoryRepository;
	private final ProductReadCache readCache;

	public List<CategoryResponse> getCategories() {
		return readCache.getOrLoad(new ReadKey("categories", null, null), CATEGORY_LIST,
				() -> visibleCategories().stream().map(CategoryResponse::from).toList());
	}

	/** 고객용 상품 목록·검색. 조건의 뜻은 ProductSearchRequest 참고 */
	public PageResponse<ProductSummaryResponse> search(ProductSearchRequest request, Pageable pageable) {
		SortValidator.requirePageInRange(pageable);
		Long minPrice = request.minPrice();
		Long maxPrice = request.maxPrice();
		if ((minPrice != null && minPrice < 0) || (maxPrice != null && maxPrice < 0)
				|| (minPrice != null && maxPrice != null && minPrice > maxPrice)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		List<String> brandNames = request.brand() == null ? List.of()
				: request.brand().stream().filter(StringUtils::hasText).map(String::trim).distinct().toList();
		if (brandNames.size() > MAX_BRANDS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		Set<Certification> certifications = request.certification() == null ? Set.of()
				: Set.copyOf(request.certification());
		String keyword = keyword(request.query());
		ProductSort sort = ProductSort.parse(request.sort());
		ProductCollection collection = ProductCollection.parse(request.collection());
		int pageNumber = pageable.getPageNumber();
		int pageSize = pageable.getPageSize();
		SearchKey key = new SearchKey(request.categoryId(), keyword, brandNames.stream().sorted().toList(), minPrice,
				maxPrice, Boolean.TRUE.equals(request.certified()), certifications.stream().sorted().toList(),
				Boolean.TRUE.equals(request.excludeSoldOut()), sort, pageNumber, pageSize, collection);
		return readCache.getOrLoad(key, SEARCH_PAGE, () -> {
			ProductSearchCondition condition = new ProductSearchCondition(ProductStatus.CUSTOMER_VISIBLE,
					categoryScope(request.categoryId()), keyword, brandNames, minPrice, maxPrice,
					certifications, Boolean.TRUE.equals(request.certified()),
					Boolean.TRUE.equals(request.excludeSoldOut()), collection);
			Page<Product> page = productRepository.searchForCustomer(condition, sort,
					PageRequest.of(pageNumber, pageSize));
			return PageResponse.from(page.map(ProductSummaryResponse::from));
		});
	}

	/**
	 * 검색 화면의 카테고리 탭과 필터(브랜드, 인증)에 보여 줄 항목별 상품 수.
	 * 가격·브랜드·인증·품절 필터는 개수에 반영하지 않는다 (필터를 골라도 다른 선택지의 개수가 바뀌지 않게).
	 */
	public ProductFacetsResponse getFacets(Long categoryId, String query) {
		String keyword = keyword(query);
		return readCache.getOrLoad(new ReadKey("facets", categoryId, keyword), ProductFacetsResponse.class,
				() -> loadFacets(categoryId, keyword));
	}

	/**
	 * 상품을 두 번만 읽는다. 검색어 조건으로 (카테고리, 브랜드)별 개수를 한 번 세어 전체·카테고리 범위·카테고리별·브랜드별 개수를
	 * 모두 합쳐 구하고, 인증별 개수만 따로 센다(상품 하나가 인증 여러 개를 가질 수 있어서).
	 */
	private ProductFacetsResponse loadFacets(Long categoryId, String keyword) {
		List<Category> all = categoryRepository.findAll();
		Set<Long> scope = withDescendants(all, categoryId);
		List<CategoryBrandCount> counts = productRepository.countByCategoryAndBrand(
				ProductSearchCondition.of(ProductStatus.CUSTOMER_VISIBLE, null, keyword));
		List<CategoryBrandCount> scoped = scope == null ? counts
				: counts.stream().filter(count -> scope.contains(count.categoryId())).toList();

		Map<Long, Long> byCategory = new HashMap<>();
		counts.stream().filter(count -> count.categoryId() != null)
				.forEach(count -> byCategory.merge(count.categoryId(), count.count(), Long::sum));
		Map<String, Long> byBrand = new HashMap<>();
		scoped.stream().filter(count -> count.brand() != null)
				.forEach(count -> byBrand.merge(count.brand(), count.count(), Long::sum));
		Map<Certification, Long> byCertification = productRepository.countByCertification(
				ProductSearchCondition.of(ProductStatus.CUSTOMER_VISIBLE, scope, keyword));

		return new ProductFacetsResponse(total(scoped), total(counts), rootCategoryFacets(all, byCategory),
				facets(byBrand, Function.identity(), Function.identity()),
				facets(byCertification, Certification::name, Certification::getLabel));
	}

	private static long total(List<CategoryBrandCount> counts) {
		return counts.stream().mapToLong(CategoryBrandCount::count).sum();
	}

	/** 검색창 자동 완성. 상품명이나 브랜드에 검색어가 든 상품을 추천순으로 최대 5개 */
	public List<ProductSuggestionResponse> suggest(String query) {
		String keyword = keyword(query);
		if (keyword == null) {
			return List.of();
		}
		return readCache.getOrLoad(new ReadKey("suggestions", null, keyword), SUGGESTION_LIST, () -> {
			ProductSearchCondition condition = ProductSearchCondition.of(ProductStatus.CUSTOMER_VISIBLE, null, keyword);
			return productRepository.findTop(condition, ProductSort.RECOMMENDED, SUGGESTION_LIMIT).stream()
					.map(ProductSuggestionResponse::from).toList();
		});
	}


	public ProductDetailResponse getDetail(Long productId) {
		return ProductDetailResponse.from(visibleProduct(productId));
	}

	/**
	 * 상품 여러 개의 상세(#300). 고객에게 보이는 상품만 요청한 순서대로 한 번씩 준다. 없거나 숨긴 상품은 빠진다.
	 * ID가 없거나 50개(장바구니 최대 상품 종류 수)를 넘으면 400이다.
	 */
	public List<ProductDetailResponse> getDetails(List<Long> productIds) {
		List<Long> ids = productIds == null ? List.of()
				: productIds.stream().filter(Objects::nonNull).distinct().toList();
		if (ids.isEmpty() || ids.size() > MAX_DETAIL_IDS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		Map<Long, Product> found = productRepository.findAllById(ids).stream()
				.filter(product -> ProductStatus.CUSTOMER_VISIBLE.contains(product.getStatus()))
				.collect(Collectors.toMap(Product::getId, Function.identity()));
		return ids.stream().map(found::get).filter(Objects::nonNull).map(ProductDetailResponse::from).toList();
	}

	/**
	 * 상품 상세의 "함께 구매하면 좋은 제품". 기준 상품과 같은 최상위 카테고리의 상품을 추천순(관리자 추천 점수 → 최근 등록)으로
	 * 고르고, 모자라면 전체 상품을 추천순으로 채운다. 기준 상품은 빼며, 고객에게 보이지 않는 기준 상품이면 404다.
	 */
	public List<ProductSummaryResponse> getRelated(Long productId, int limit) {
		requireCollectionLimit(limit);
		Product base = visibleProduct(productId);
		Long categoryId = base.getCategory() == null ? null : base.getCategory().getId();
		return readCache.getOrLoad(new CollectionKey("related", productId, limit), SUMMARY_LIST, () -> {
			List<Product> picked = new ArrayList<>(limit);
			Set<Long> scope = sameRootCategories(categoryId);
			if (scope != null) {
				addUntil(picked, recommended(scope, limit + 1), base.getId(), limit);
			}
			if (picked.size() < limit) {
				addUntil(picked, recommended(null, limit + picked.size() + 1), base.getId(), limit);
			}
			return picked.stream().map(ProductSummaryResponse::from).toList();
		});
	}

	/** 검색 결과가 없을 때 보여 줄 추천 상품. 고객에게 보이는 상품을 추천순(관리자 추천 점수 → 최근 등록)으로 */
	public List<ProductSummaryResponse> getRecommended(int limit) {
		requireCollectionLimit(limit);
		return readCache.getOrLoad(new CollectionKey("recommended", null, limit), SUMMARY_LIST,
				() -> recommended(null, limit).stream().map(ProductSummaryResponse::from).toList());
	}

	private List<Product> recommended(Set<Long> categoryIds, int limit) {
		return productRepository.findTop(ProductSearchCondition.of(ProductStatus.CUSTOMER_VISIBLE, categoryIds, null),
				ProductSort.RECOMMENDED, limit);
	}

	/** 카테고리가 속한 최상위 카테고리와 그 아래 모든 카테고리. 카테고리가 없으면 null */
	private Set<Long> sameRootCategories(Long categoryId) {
		if (categoryId == null) {
			return null;
		}
		List<Category> all = categoryRepository.findAll();
		Map<Long, Category> byId = new HashMap<>();
		all.forEach(category -> byId.put(category.getId(), category));
		Category root = rootOf(byId, categoryId);
		return root == null ? null : withDescendants(all, root.getId());
	}

	/** 기준 상품과 이미 고른 상품을 빼고 limit개가 될 때까지 담는다. */
	private static void addUntil(List<Product> picked, List<Product> candidates, Long excludedId, int limit) {
		Set<Long> pickedIds = new HashSet<>();
		picked.forEach(product -> pickedIds.add(product.getId()));
		for (Product candidate : candidates) {
			if (picked.size() >= limit) {
				return;
			}
			if (!candidate.getId().equals(excludedId) && pickedIds.add(candidate.getId())) {
				picked.add(candidate);
			}
		}
	}

	private static void requireCollectionLimit(int limit) {
		if (limit < 1 || limit > MAX_COLLECTION_LIMIT) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}

	private Product visibleProduct(Long productId) {
		return productRepository.findById(productId)
				.filter(p -> ProductStatus.CUSTOMER_VISIBLE.contains(p.getStatus()))
				.orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
	}

	/** 노출 중인 카테고리. 상위 카테고리가 비노출이면 하위 카테고리도 함께 숨긴다. */
	private List<Category> visibleCategories() {
		List<Category> visible = new ArrayList<>(categoryRepository.findByActiveTrueOrderBySortOrderAsc());

		// 여러 단계일 수 있어 더 빠질 것이 없을 때까지 반복한다.
		boolean removed = true;
		while (removed) {
			Set<Long> visibleIds = new HashSet<>();
			visible.forEach(category -> visibleIds.add(category.getId()));
			removed = visible.removeIf(category -> category.getParent() != null
					&& !visibleIds.contains(category.getParent().getId()));
		}
		return visible;
	}

	/** 상품 검색의 카테고리 조건. 카테고리를 고르지 않았으면 null(조건 없음) */
	private Set<Long> categoryScope(Long categoryId) {
		return categoryId == null ? null : withDescendants(categoryRepository.findAll(), categoryId);
	}

	/** 카테고리와 그 아래의 모든 하위 카테고리 ID. categoryId가 null이면 카테고리 조건 없음(null) */
	private Set<Long> withDescendants(List<Category> all, Long categoryId) {
		if (categoryId == null) {
			return null;
		}
		Map<Long, List<Long>> childrenByParent = new HashMap<>();
		for (Category category : all) {
			if (category.getParent() != null) {
				childrenByParent.computeIfAbsent(category.getParent().getId(), id -> new ArrayList<>())
						.add(category.getId());
			}
		}
		Set<Long> ids = new HashSet<>();
		Deque<Long> pending = new ArrayDeque<>(List.of(categoryId));
		while (!pending.isEmpty()) {
			Long id = pending.pop();
			if (ids.add(id)) {
				pending.addAll(childrenByParent.getOrDefault(id, List.of()));
			}
		}
		return ids;
	}

	/**
	 * 카테고리별 상품 수를 최상위 카테고리로 합친다. 비노출 최상위 카테고리는 뺀다.
	 * (상위가 노출 중이 아니면 하위도 숨기므로, 최상위 카테고리의 노출 여부만 보면 된다.)
	 */
	private List<FacetItem<Long>> rootCategoryFacets(List<Category> all, Map<Long, Long> countByCategory) {
		Map<Long, Category> byId = new HashMap<>();
		all.forEach(category -> byId.put(category.getId(), category));

		Map<Category, Long> countByRoot = new HashMap<>();
		countByCategory.forEach((categoryId, count) -> {
			Category root = rootOf(byId, categoryId);
			if (root != null && root.getParent() == null && root.isActive()) {
				countByRoot.merge(root, count, Long::sum);
			}
		});
		return facets(countByRoot, Category::getId, Category::getName);
	}

	/** 상위로 거슬러 올라가 최상위 카테고리를 찾는다. 잘못된 데이터로 순환하더라도 멈추도록 지나온 카테고리를 기억한다. */
	private Category rootOf(Map<Long, Category> byId, Long categoryId) {
		Category current = byId.get(categoryId);
		Set<Long> visited = new HashSet<>();
		while (current != null && current.getParent() != null && visited.add(current.getId())) {
			current = byId.get(current.getParent().getId());
		}
		return current;
	}

	/** 상품 수가 많은 순, 같으면 이름순으로 정렬한 필터 항목 */
	private <K, V> List<FacetItem<V>> facets(Map<K, Long> counts, Function<K, V> value, Function<K, String> label) {
		return counts.entrySet().stream()
				.map(entry -> new FacetItem<>(value.apply(entry.getKey()), label.apply(entry.getKey()),
						entry.getValue()))
				.sorted(Comparator.comparingLong((FacetItem<V> item) -> item.count()).reversed()
						.thenComparing(FacetItem::label))
				.toList();
	}

	private static String keyword(String query) {
		if (!StringUtils.hasText(query)) {
			return null;
		}
		String keyword = query.trim();
		if (keyword.length() > MAX_KEYWORD_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return keyword;
	}

	private record ReadKey(String operation, Long categoryId, String query) {
	}

	/** 연관·추천 상품 캐시 키. 추천 상품은 productId가 null이다. */
	private record CollectionKey(String operation, Long productId, int limit) {
	}

	private record SearchKey(Long categoryId, String query, List<String> brands, Long minPrice, Long maxPrice,
			boolean certified, List<Certification> certifications, boolean excludeSoldOut, ProductSort sort, int page,
			int size, ProductCollection collection) {
	}
}
