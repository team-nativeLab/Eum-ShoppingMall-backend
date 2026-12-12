package com.example.shopping.domain.product.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.product.dto.response.AdminCategoryResponse;
import com.example.shopping.domain.product.dto.request.CategoryCreateRequest;
import com.example.shopping.domain.product.dto.request.CategoryUpdateRequest;
import com.example.shopping.domain.product.entity.Category;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.repository.CategoryRepository;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminCategoryService {

	private final CategoryRepository categoryRepository;
	private final ProductRepository productRepository;
	private final ProductReadCache readCache;

	/** 비노출 카테고리까지 전부. 트리는 parentId로 프론트에서 조립한다. 카테고리마다 상품 수를 함께 준다(#283). */
	public List<AdminCategoryResponse> getAll() {
		List<Category> categories = categoryRepository.findAllByOrderBySortOrderAscIdAsc();
		ProductCounts counts = productCounts(categories);
		return categories.stream().map(counts::response).toList();
	}

	@Transactional
	public AdminCategoryResponse create(CategoryCreateRequest request) {
		Category parent = request.parentId() == null ? null : find(request.parentId());
		int sortOrder = request.sortOrder() == null ? 0 : request.sortOrder();
		boolean active = request.active() == null || request.active();
		if (categoryRepository.existsBySlug(request.slug())) {
			throw new BusinessException(ErrorCode.CATEGORY_SLUG_EXISTS);
		}
		Category category = Category.create(parent, request.name().trim(), request.slug(), sortOrder, active);
		category.update(null, null, request.description(), request.iconKey(), null, null);
		// 새 카테고리에는 상품도 하위 카테고리도 없다.
		AdminCategoryResponse response = AdminCategoryResponse.of(saveCheckingSlug(category), 0, 0);
		readCache.invalidateAfterCommit();
		return response;
	}

	@Transactional
	public AdminCategoryResponse update(Long categoryId, CategoryUpdateRequest request) {
		Category category = find(categoryId);
		if (request.slug() != null && categoryRepository.existsBySlugAndIdNot(request.slug(), categoryId)) {
			throw new BusinessException(ErrorCode.CATEGORY_SLUG_EXISTS);
		}
		String name = request.name() == null ? null : request.name().trim();
		category.update(name, request.slug(), request.description(), request.iconKey(), request.sortOrder(),
				request.active());
		Category saved = saveCheckingSlug(category);
		AdminCategoryResponse response = productCounts(categoryRepository.findAllByOrderBySortOrderAscIdAsc())
				.response(saved);
		readCache.invalidateAfterCommit();
		return response;
	}

	/** 하위 카테고리나 소속 상품이 있으면 거부한다. 소프트 삭제된 상품은 소속 상품으로 세지 않는다. */
	@Transactional
	public void delete(Long categoryId) {
		if (!categoryRepository.existsById(categoryId)) {
			throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
		}
		if (categoryRepository.existsByParentId(categoryId)
				|| productRepository.existsByCategoryIdAndStatusNot(categoryId, ProductStatus.DELETED)) {
			throw new BusinessException(ErrorCode.CATEGORY_NOT_EMPTY);
		}
		productRepository.detachDeletedProductsFromCategory(categoryId);
		try {
			categoryRepository.deleteById(categoryId);
			categoryRepository.flush();
			readCache.invalidateAfterCommit();
		} catch (DataIntegrityViolationException e) {
			// 위의 검사와 삭제 사이에 다른 요청이 하위 카테고리나 상품을 추가한 경우
			throw new BusinessException(ErrorCode.CATEGORY_NOT_EMPTY);
		}
	}

	/** 위의 중복 검사와 저장 사이에 다른 요청이 같은 주소 이름을 먼저 쓴 경우도 409로 돌려준다. */
	private Category saveCheckingSlug(Category category) {
		try {
			return categoryRepository.saveAndFlush(category);
		} catch (DataIntegrityViolationException e) {
			throw new BusinessException(ErrorCode.CATEGORY_SLUG_EXISTS);
		}
	}

	/**
	 * 카테고리마다 바로 속한 상품 수와 하위 카테고리까지 합친 상품 수. 판매중·품절·숨김 상품을 세고 삭제한 상품은 뺀다
	 * (카테고리 삭제를 막는 기준과 같다).
	 */
	private ProductCounts productCounts(List<Category> categories) {
		Map<Long, Long> direct = new HashMap<>();
		for (Object[] row : productRepository.countByCategory(ProductStatus.MANAGEABLE)) {
			direct.put((Long) row[0], ((Number) row[1]).longValue());
		}
		Map<Long, List<Long>> children = new HashMap<>();
		for (Category category : categories) {
			if (category.getParent() != null) {
				children.computeIfAbsent(category.getParent().getId(), key -> new ArrayList<>()).add(category.getId());
			}
		}
		Map<Long, Long> total = new HashMap<>();
		for (Category category : categories) {
			total.put(category.getId(), totalOf(category.getId(), direct, children, total));
		}
		return new ProductCounts(direct, total);
	}

	/** 하위 카테고리까지 합친 상품 수. 카테고리는 상위를 바꿀 수 없어 순환이 없다. */
	private static long totalOf(Long categoryId, Map<Long, Long> direct, Map<Long, List<Long>> children,
			Map<Long, Long> memo) {
		Long known = memo.get(categoryId);
		if (known != null) {
			return known;
		}
		long sum = direct.getOrDefault(categoryId, 0L);
		for (Long childId : children.getOrDefault(categoryId, List.of())) {
			sum += totalOf(childId, direct, children, memo);
		}
		memo.put(categoryId, sum);
		return sum;
	}

	private record ProductCounts(Map<Long, Long> direct, Map<Long, Long> total) {

		AdminCategoryResponse response(Category category) {
			return AdminCategoryResponse.of(category, direct.getOrDefault(category.getId(), 0L),
					total.getOrDefault(category.getId(), 0L));
		}
	}

	private Category find(Long categoryId) {
		return categoryRepository.findById(categoryId)
				.orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
	}
}
