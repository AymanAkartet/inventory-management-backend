package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.Product;
import com.ayman.inventorymanagementsystem.entity.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findByProductId(Long productId);
}