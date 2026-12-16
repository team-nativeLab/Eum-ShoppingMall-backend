package com.example.shopping.domain.wishlist.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.product.dto.response.ProductSummaryResponse;
import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.domain.wishlist.dto.response.WishlistItemResponse;
import com.example.shopping.domain.wishlist.entity.WishlistItem;
import com.example.shopping.domain.wishlist.repository.WishlistItemRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * 찜. 등록·해제는 여러 번 보내도 결과가 같다(이미 찜했거나 찜하지 않은 상품이어도 성공).
 * 숨김·삭제된 상품은 새로 찜할 수 없고 목록에서도 빠진다. 다시 공개되면 목록에 돌아온다.
 */
@Service
@RequiredArgsConstructor
public class WishlistService {

	private final WishlistItemRepository wishlistItemRepository;
	private final ProductRepository productRepository;

	/**
	 * 찜 등록. 같은 요청이 동시에 와도 한 줄만 남는다(유일 제약에 걸린 요청은 이미 찜한 것으로 본다).
	 * 트랜잭션을 걸지 않아 저장이 실패해도 호출한 쪽 트랜잭션이 롤백 전용으로 바뀌지 않는다.
	 */
	public void add(Long memberId, Long productId) {
		productRepository.findById(productId)
				.filter(product -> ProductStatus.CUSTOMER_VISIBLE.contains(product.getStatus()))
				.orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
		if (wishlistItemRepository.existsByMemberIdAndProductId(memberId, productId)) {
			return;
		}
		if (wishlistItemRepository.countByMemberId(memberId) >= WishlistItem.MAX_PER_MEMBER) {
			throw new BusinessException(ErrorCode.WISHLIST_LIMIT_EXCEEDED);
		}
		try {
			wishlistItemRepository.saveAndFlush(WishlistItem.of(memberId, productId));
		} catch (DataIntegrityViolationException e) {
			// 같은 상품을 동시에 찜한 요청. 이미 저장됐다.
		}
	}

	@Transactional
	public void remove(Long memberId, Long productId) {
		wishlistItemRepository.deleteByMemberIdAndProductId(memberId, productId);
	}

	/** 찜한 순서의 역순(최근에 찜한 상품부터) */
	@Transactional(readOnly = true)
	public PageResponse<WishlistItemResponse> list(Long memberId, Pageable pageable) {
		Page<WishlistItem> page = wishlistItemRepository.findVisible(memberId, ProductStatus.CUSTOMER_VISIBLE,
				PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
		Map<Long, Product> products = productRepository
				.findAllById(page.getContent().stream().map(WishlistItem::getProductId).toList()).stream()
				.collect(Collectors.toMap(Product::getId, Function.identity()));
		return PageResponse.from(page.map(item -> new WishlistItemResponse(
				ProductSummaryResponse.from(products.get(item.getProductId())), item.getCreatedAt())));
	}

	/** 화면에서 하트를 칠할 때 쓰는, 찜한(고객에게 보이는) 상품 ID 전체. 최근에 찜한 상품부터 */
	@Transactional(readOnly = true)
	public List<Long> productIds(Long memberId) {
		return wishlistItemRepository.findVisibleProductIds(memberId, ProductStatus.CUSTOMER_VISIBLE);
	}
}
