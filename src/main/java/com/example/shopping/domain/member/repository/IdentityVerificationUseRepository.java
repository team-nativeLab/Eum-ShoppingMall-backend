package com.example.shopping.domain.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.shopping.domain.member.entity.IdentityVerificationUse;

public interface IdentityVerificationUseRepository extends JpaRepository<IdentityVerificationUse, Long> {

	boolean existsByVerificationId(String verificationId);
}
