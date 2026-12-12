package com.example.shopping.domain.benefit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.shopping.domain.benefit.entity.DiscountPolicy;

public interface DiscountPolicyRepository extends JpaRepository<DiscountPolicy, Long> {
}
