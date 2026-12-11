package com.example.shopping.domain.benefit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.shopping.domain.benefit.entity.CouponPolicy;

public interface CouponPolicyRepository extends JpaRepository<CouponPolicy, Long> {
}
