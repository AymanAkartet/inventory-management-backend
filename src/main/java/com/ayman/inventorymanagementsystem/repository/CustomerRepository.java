package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
}