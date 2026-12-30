package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.Sale;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaleRepository extends JpaRepository<Sale, Long> {
}