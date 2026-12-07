package com.example.shopping.domain.cart.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.cart.dto.request.CartItemAddRequest;
import com.example.shopping.domain.cart.dto.request.CartItemUpdateRequest;
import com.example.shopping.domain.cart.dto.response.CartResponse;
import com.example.shopping.domain.cart.entity.CartItem;
import com.example.shopping.domain.cart.entity.CartItemIdempotencyRecord;
import com.example.shopping.domain.cart.repository.CartItemIdempotencyRepository;
import com.example.shopping.domain.cart.repository.CartItemRepository;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.order.service.ShippingPolicyService;
import com.example.shopping.domain.product.entity.ProductSku;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.repository.ProductSkuRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 모든 조회·변경은 로그인한 회원 본인의 장바구니로만 한정한다. */
@Service
@RequiredArgsConstructor
@Transactional
public class CartService {

	/** 장바구니 담기 재전송 기록의 보관 기간 */
	public static final Duration IDEMPOTENCY_RETENTION = Duration.ofHours(24);
	/** 적립금 지급(POST /api/v1/admin/points)과 같은 키 형식 */
	private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

	private final CartItemRepository cartItemRepository;
	private final ProductSkuRepository productSkuRepository;
	private final MemberRepository memberRepository;
	private final ShippingPolicyService shippingPolicyService;
	private final CartItemIdempotencyRepository idempotencyRepository;

	@Transactional(readOnly = true)
	public CartResponse getCart(Long memberId) {
		return CartResponse.from(cartItemRepository.findAllWithProduct(memberId), shippingPolicyService.current());
	}

	/**
	 * Idempotency-Key를 함께 받는 장바구니 담기(3-6). 키는 선택이며, 없으면 addItem(memberId, request)와 같다.
	 * 같은 회원이 같은 키·같은 본문(옵션 ID·수량)을 24시간 안에 다시 보내면 수량을 다시 더하지 않고 지금 장바구니를 돌려준다(replayed).
	 * 같은 키에 다른 본문이면 409(IDEMPOTENCY_KEY_CONFLICT), 키 형식이 틀리면 400(IDEMPOTENCY_KEY_INVALID)이다.
	 * 회원 행 잠금으로 같은 회원의 담기 요청을 한 줄로 세우므로 같은 키의 동시 요청도 한 번만 더한다.
	 */
	public AddResult addItem(Long memberId, CartItemAddRequest request, String idempotencyKey) {
		if (idempotencyKey == null) {
			return new AddResult(addItem(memberId, request), false);
		}
		if (!IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_INVALID);
		}
		memberRepository.findByIdForUpdate(memberId);
		String requestHash = fingerprint(request);
		LocalDateTime now = LocalDateTime.now();
		var stored = idempotencyRepository.findByMemberIdAndIdempotencyKey(memberId, idempotencyKey);
		if (stored.isPresent()) {
			CartItemIdempotencyRecord record = stored.get();
			if (record.getCreatedAt().isBefore(now.minus(IDEMPOTENCY_RETENTION))) {
				idempotencyRepository.delete(record);
				idempotencyRepository.flush();
			} else if (MessageDigest.isEqual(record.getRequestHash().getBytes(StandardCharsets.US_ASCII),
					requestHash.getBytes(StandardCharsets.US_ASCII))) {
				return new AddResult(getCart(memberId), true);
			} else {
				throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_CONFLICT);
			}
		}
		CartResponse cart = addItem(memberId, request);
		idempotencyRepository.saveAndFlush(
				CartItemIdempotencyRecord.create(memberId, idempotencyKey, requestHash, now));
		return new AddResult(cart, false);
	}

	/**
	 * @param cart     바뀐(재전송이면 지금) 장바구니 전체
	 * @param replayed 같은 키의 재전송이라 수량을 더하지 않았는지
	 */
	public record AddResult(CartResponse cart, boolean replayed) {
	}

	private static String fingerprint(CartItemAddRequest request) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest((request.skuId() + ":" + request.quantity()).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}

	/** 이미 담긴 옵션이면 수량을 더한다. 금액 미표시 상품도 담을 수는 있다(주문은 불가). */
	public CartResponse addItem(Long memberId, CartItemAddRequest request) {
		// 같은 회원의 동시 요청만 한 줄로 세운다. 그래야 같은 옵션의 첫 행이 두 번 들어가거나 수량이 빠지지 않고,
		// 담을 수 있는 종류 수(MAX_KINDS)도 넘지 않는다. 모든 회원이 함께 쓰는 옵션 행은 잠그지 않으므로
		// 다른 회원의 장바구니 담기나 주문(재고 차감)·입고와 서로 기다리지 않는다. 회원이 있는지는 토큰 검증에서 이미 확인했다.
		memberRepository.findByIdForUpdate(memberId);
		ProductSku sku = productSkuRepository.findWithProductById(request.skuId())
				.filter(ProductSku::isActive)
				.filter(s -> ProductStatus.CUSTOMER_VISIBLE.contains(s.getProduct().getStatus()))
				.orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

		CartItem existing = cartItemRepository.findByMemberIdAndSkuId(memberId, sku.getId()).orElse(null);
		if (existing != null) {
			existing.addQuantity(request.quantity());
		} else {
			if (cartItemRepository.countByMemberId(memberId) >= CartItem.MAX_KINDS) {
				throw new BusinessException(ErrorCode.CART_LIMIT_EXCEEDED);
			}
			cartItemRepository.save(CartItem.create(memberId, sku, request.quantity()));
		}
		return getCart(memberId);
	}

	public CartResponse updateItem(Long memberId, Long skuId, CartItemUpdateRequest request) {
		CartItem item = find(memberId, skuId);
		if (request.quantity() != null) {
			item.changeQuantity(request.quantity());
		}
		if (request.selected() != null) {
			item.changeSelected(request.selected());
		}
		return getCart(memberId);
	}

	public CartResponse removeItem(Long memberId, Long skuId) {
		cartItemRepository.delete(find(memberId, skuId));
		return getCart(memberId);
	}

	private CartItem find(Long memberId, Long skuId) {
		return cartItemRepository.findByMemberIdAndSkuId(memberId, skuId)
				.orElseThrow(() -> new BusinessException(ErrorCode.CART_ITEM_NOT_FOUND));
	}
}
