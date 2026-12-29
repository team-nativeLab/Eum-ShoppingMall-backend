package com.example.shopping.domain.product.dto.response;

import com.example.shopping.domain.product.entity.Category;

/**
 * 관리자 카테고리. 숨긴 카테고리도 들어 있다.
 *
 * @param id                카테고리 ID
 * @param parentId          상위 카테고리 ID. 최상위면 null
 * @param name              이름
 * @param slug              주소에 쓰는 영문 이름
 * @param description       짧은 소개. 없으면 null
 * @param iconKey           아이콘 이름(Lucide, 예: hard-hat). 없으면 null
 * @param sortOrder         정렬 순서. 작을수록 앞
 * @param active            고객 화면에 보이는지
 * @param productCount      이 카테고리에 바로 속한 상품 수(#283). 판매중·품절·숨김 상품을 세고 삭제한 상품은 빼며, 하위 카테고리 상품은
 *                          세지 않는다. 0이 아니면 카테고리를 지울 수 없다(CATEGORY_NOT_EMPTY)
 * @param totalProductCount 하위 카테고리까지 합친 상품 수(#283). 세는 상품은 productCount와 같다
 */
public record AdminCategoryResponse(Long id, Long parentId, String name, String slug, String description,
		String iconKey, int sortOrder, boolean active, long productCount, long totalProductCount) {

	public static AdminCategoryResponse of(Category category, long productCount, long totalProductCount) {
		Long parentId = category.getParent() == null ? null : category.getParent().getId();
		return new AdminCategoryResponse(category.getId(), parentId, category.getName(), category.getSlug(),
				category.getDescription(), category.getIconKey(), category.getSortOrder(), category.isActive(),
				productCount, totalProductCount);
	}
}
