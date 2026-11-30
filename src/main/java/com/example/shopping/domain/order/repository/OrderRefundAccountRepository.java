package com.example.shopping.domain.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.shopping.domain.order.entity.OrderRefundAccount;

public interface OrderRefundAccountRepository extends JpaRepository<OrderRefundAccount, Long> {
}
