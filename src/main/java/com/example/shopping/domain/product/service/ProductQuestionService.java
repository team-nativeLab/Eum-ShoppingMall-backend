package com.example.shopping.domain.product.service;

import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.history.entity.StatusHistoryTarget;
import com.example.shopping.domain.history.service.StatusHistoryService;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.product.dto.request.ProductQuestionCreateRequest;
import com.example.shopping.domain.product.dto.response.ProductQuestionResponse;
import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductQuestion;
import com.example.shopping.domain.product.entity.ProductQuestionStatus;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.repository.ProductQuestionRepository;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/** 상품 상세의 상품 문의(Q&A). 누구나 목록을 보고, 회원만 문의를 남긴다. 고객에게 보이는 상품에만 남길 수 있다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductQuestionService {

	static final int MAX_PAGE_SIZE = 50;

	private final ProductQuestionRepository questionRepository;
	private final ProductRepository productRepository;
	private final MemberRepository memberRepository;
	private final StatusHistoryService statusHistoryService;

	/**
	 * 최근 순 목록. 작성자 이름은 가리고, 비밀 문의는 작성자 본인이 아니면 내용과 답변을 비운다.
	 *
	 * @param viewerId 로그인한 회원. 비회원이면 null
	 */
	public PageResponse<ProductQuestionResponse> list(Long productId, Long viewerId, Pageable pageable) {
		visibleProduct(productId);
		Pageable page = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
		Page<ProductQuestion> questions = questionRepository.findByProductId(productId, page);
		Map<Long, Member> authors = AuthorNames.load(memberRepository,
				questions.map(ProductQuestion::getMemberId).toSet());
		return PageResponse.from(questions.map(question -> ProductQuestionResponse.of(question,
				AuthorNames.masked(authors.get(question.getMemberId())), viewerId)));
	}

	@Transactional
	public ProductQuestionResponse create(Long productId, Long memberId, ProductQuestionCreateRequest request) {
		Product product = visibleProduct(productId);
		Member author = memberRepository.findById(memberId)
				.filter(member -> member.getStatus() == MemberStatus.ACTIVE)
				.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
		ProductQuestion question = questionRepository.save(ProductQuestion.create(product, memberId,
				request.title().trim(), request.content().trim(), Boolean.TRUE.equals(request.isPrivate())));
		statusHistoryService.record(StatusHistoryTarget.PRODUCT_QUESTION, question.getId(), question.getStatus(),
				"문의 등록");
		return ProductQuestionResponse.of(question, AuthorNames.masked(author), memberId);
	}

	/** 내 문의 삭제(#234). 답변이 달린 문의는 409, 남의 문의나 다른 상품의 문의는 404 */
	@Transactional
	public void delete(Long productId, Long questionId, Long memberId) {
		ProductQuestion question = questionRepository.findById(questionId)
				.filter(found -> found.getMemberId().equals(memberId))
				.filter(found -> found.getProduct().getId().equals(productId))
				.orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_QUESTION_NOT_FOUND));
		if (question.getStatus() == ProductQuestionStatus.ANSWERED) {
			throw new BusinessException(ErrorCode.PRODUCT_QUESTION_ANSWERED);
		}
		questionRepository.delete(question);
	}

	private Product visibleProduct(Long productId) {
		return productRepository.findById(productId)
				.filter(product -> ProductStatus.CUSTOMER_VISIBLE.contains(product.getStatus()))
				.orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
	}
}
