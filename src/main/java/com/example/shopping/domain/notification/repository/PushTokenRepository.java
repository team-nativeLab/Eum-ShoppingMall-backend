package com.example.shopping.domain.notification.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.notification.entity.PushToken;

public interface PushTokenRepository extends JpaRepository<PushToken, Long> {

	Optional<PushToken> findByDeviceId(String deviceId);

	List<PushToken> findByMemberId(Long memberId);

	/** 오래 등록하지 않은 기기부터 */
	List<PushToken> findByMemberIdOrderByLastRegisteredAtAsc(Long memberId);

	/** 같은 토큰을 다른 기기 식별자로 등록한 줄(앱을 다시 설치한 경우 등). 한 기기에 두 번 보내지 않도록 지운다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from PushToken t where t.token = :token and t.deviceId <> :deviceId")
	int deleteSameTokenOnOtherDevices(@Param("token") String token, @Param("deviceId") String deviceId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from PushToken t where t.memberId = :memberId and t.deviceId = :deviceId")
	int deleteByMemberIdAndDeviceId(@Param("memberId") Long memberId, @Param("deviceId") String deviceId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from PushToken t where t.memberId = :memberId")
	int deleteAllByMemberId(@Param("memberId") Long memberId);
}
