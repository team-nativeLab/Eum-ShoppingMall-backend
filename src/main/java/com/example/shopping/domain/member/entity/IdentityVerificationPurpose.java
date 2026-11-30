package com.example.shopping.domain.member.entity;

/** 본인인증을 어디에 썼는지(#239) */
public enum IdentityVerificationPurpose {
	SIGNUP,
	FIND_EMAIL,
	PASSWORD_RESET,
	PHONE_CHANGE
}
