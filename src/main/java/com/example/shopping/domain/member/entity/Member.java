package com.example.shopping.domain.member.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.util.StringUtils;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true)
	private String email;

	@Column(nullable = false, length = 100)
	private String passwordHash;

	@Column(nullable = false, length = 50)
	private String name;

	@Column(length = 30)
	private String phone;

	// enum은 MySQL ENUM 타입 대신 VARCHAR로 저장한다 (값 추가 시 컬럼 변경이 필요 없도록).
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private MemberRole role = MemberRole.USER;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private MemberStatus status = MemberStatus.ACTIVE;

	private LocalDateTime withdrawnAt;

	@Column(length = 200)
	private String suspensionReason;

	// 탈퇴 사유(#234). 화면의 선택지 문구와 기타 상세. 탈퇴할 때만 채운다.
	@Column(length = 50)
	private String withdrawalReason;

	@Column(length = 500)
	private String withdrawalReasonDetail;

	/** Persisted generation used to invalidate access and refresh tokens after credential changes. */
	@ColumnDefault("0")
	@Column(name = "access_token_version", nullable = false)
	private long accessTokenVersion;

	/**
	 * 지금 쓸 수 있는 적립금(#256). 증감 내역은 point_history에 남기고, 값은 조건부 UPDATE
	 * (PointHistoryRepository.changeBalance)로만 바꾼다(동시에 써도 음수가 되지 않게).
	 */
	@ColumnDefault("0")
	@Column(name = "point_balance", nullable = false)
	private long pointBalance;

	/**
	 * 사업자 회원 신청(#283). 신청하지 않았으면 모두 비어 있다. 승인(APPROVED)한 회원에게만 사업자 회원 할인을 적용한다.
	 * 사업자등록번호는 숫자 10자리로 저장하고 로그에 남기지 않는다.
	 */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 10)
	private BusinessStatus businessStatus;

	@Column(length = 10)
	private String businessRegistrationNumber;

	@Column(length = 100)
	private String businessCompanyName;

	@Column(length = 50)
	private String businessRepresentative;

	private LocalDateTime businessRequestedAt;

	private LocalDateTime businessReviewedAt;

	@Column(length = 200)
	private String businessRejectReason;

	/** 비밀번호 없이 가입한 계정의 비밀번호 칸. BCrypt 형식이 아니라 어떤 비밀번호와도 맞지 않는다(#225). */
	private static final String NO_PASSWORD = "!no-password!";

	/** 가입할 때 이메일 인증을 마친 시각. 인증 없이 가입한 계정(기능 도입 전 가입 등)은 비어 있다. */
	private LocalDateTime emailVerifiedAt;

	/** 일반 회원(USER, ACTIVE)으로 생성한다. */
	public static Member create(String email, String passwordHash, String name, String phone) {
		Member member = new Member();
		member.email = email;
		member.passwordHash = passwordHash;
		member.name = name;
		member.phone = phone;
		return member;
	}

	/**
	 * 카카오·구글로 가입한 일반 회원(#225). 비밀번호가 없어 이메일 로그인은 할 수 없고, 비밀번호 찾기로 비밀번호를 정하면 쓸 수 있다.
	 * 비밀번호 칸에는 어떤 비밀번호와도 맞지 않는 표시 값을 넣는다(BCrypt 형식이 아니다).
	 */
	public static Member createSocial(String email, String name, String phone) {
		return create(email, NO_PASSWORD, name, phone);
	}

	/** 비밀번호가 있는 계정인지. 카카오·구글로만 가입해 아직 비밀번호를 정하지 않았으면 false */
	public boolean hasPassword() {
		return !NO_PASSWORD.equals(passwordHash);
	}

	public static Member createAdmin(String email, String passwordHash, String name) {
		Member member = create(email, passwordHash, name, null);
		member.role = MemberRole.ADMIN;
		return member;
	}

	public static Member createSuperAdmin(String email, String passwordHash, String name) {
		Member member = create(email, passwordHash, name, null);
		member.role = MemberRole.SUPER_ADMIN;
		return member;
	}

	public void markEmailVerified(LocalDateTime verifiedAt) {
		this.emailVerifiedAt = verifiedAt;
	}

	/** 이전 권한이 담긴 Access 토큰을 더 쓸 수 없게 토큰 버전도 올린다. */
	public void changeRole(MemberRole role) {
		this.role = role;
		this.accessTokenVersion++;
	}

	/** null인 항목은 바꾸지 않는다. 연락처는 빈 문자열을 주면 지운다. */
	public void updateProfile(String name, String phone) {
		if (name != null) {
			this.name = name;
		}
		if (phone != null) {
			this.phone = StringUtils.hasText(phone) ? phone : null;
		}
	}

	public void changePassword(String passwordHash) {
		this.passwordHash = passwordHash;
		this.accessTokenVersion++;
	}

	/** 모든 기존 Access·Refresh 세션을 무효화한다. MFA 초기화 같은 보안 사건에서 쓴다. */
	public void invalidateSessions() {
		this.accessTokenVersion++;
	}

	public void withdraw(String reason, String reasonDetail) {
		this.withdrawalReason = reason;
		this.withdrawalReasonDetail = reasonDetail;
		this.status = MemberStatus.WITHDRAWN;
		this.withdrawnAt = LocalDateTime.now();
		this.email = "withdrawn+" + id + "@invalid.local";
		this.name = "탈퇴한 회원";
		this.phone = null;
		this.passwordHash = "!withdrawn!" + id;
		this.suspensionReason = null;
		clearBusiness();
		this.accessTokenVersion++;
	}

	/** 승인한 사업자 회원인지(#283). 사업자 회원 할인의 대상이다. */
	public boolean isApprovedBusiness() {
		return businessStatus == BusinessStatus.APPROVED;
	}

	/**
	 * 사업자 회원 신청(#283). 심사 중이거나 승인된 신청과 내용이 같으면 그대로 두고, 내용을 바꾸거나 반려 뒤 다시 보내면
	 * 심사 중(PENDING)으로 돌아간다(다시 승인할 때까지 사업자 회원 할인을 하지 않는다).
	 *
	 * @param registrationNumber 숫자 10자리 사업자등록번호
	 */
	public void requestBusiness(String registrationNumber, String companyName, String representative,
			LocalDateTime requestedAt) {
		boolean unchanged = businessStatus != null && businessStatus != BusinessStatus.REJECTED
				&& registrationNumber.equals(businessRegistrationNumber) && companyName.equals(businessCompanyName)
				&& representative.equals(businessRepresentative);
		if (unchanged) {
			return;
		}
		this.businessStatus = BusinessStatus.PENDING;
		this.businessRegistrationNumber = registrationNumber;
		this.businessCompanyName = companyName;
		this.businessRepresentative = representative;
		this.businessRequestedAt = requestedAt;
		this.businessReviewedAt = null;
		this.businessRejectReason = null;
	}

	/** 관리자의 사업자 회원 승인·반려(#283). 승인한 회원을 반려하면 사업자 회원 할인을 멈춘다. */
	public void reviewBusiness(BusinessStatus status, String rejectReason, LocalDateTime reviewedAt) {
		this.businessStatus = status;
		this.businessReviewedAt = reviewedAt;
		this.businessRejectReason = status == BusinessStatus.REJECTED ? rejectReason : null;
	}

	/** 사업자 회원 신청을 지운다(신청 취소·해지, 탈퇴). */
	public void clearBusiness() {
		this.businessStatus = null;
		this.businessRegistrationNumber = null;
		this.businessCompanyName = null;
		this.businessRepresentative = null;
		this.businessRequestedAt = null;
		this.businessReviewedAt = null;
		this.businessRejectReason = null;
	}

	public void changeStatus(MemberStatus status, String reason) {
		this.status = status;
		this.suspensionReason = status == MemberStatus.SUSPENDED ? reason : null;
	}
}
