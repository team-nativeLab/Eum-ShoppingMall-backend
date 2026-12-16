package com.example.shopping.domain.notification.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.notification.entity.NotificationSetting;

public interface NotificationSettingRepository extends JpaRepository<NotificationSetting, Long> {

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from NotificationSetting s where s.memberId = :memberId")
	int deleteByMemberId(@Param("memberId") Long memberId);
}
