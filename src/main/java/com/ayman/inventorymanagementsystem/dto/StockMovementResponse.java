package com.ayman.inventorymanagementsystem.dto;
//hada ghaykhtasser lina data li ghatkhrj
import com.ayman.inventorymanagementsystem.entity.MovementType;
import java.time.LocalDateTime;

public class StockMovementResponse {

    private Long id;
    private Long productId;
    private String productName;
    private MovementType type;
    private Integer quantity;
    private LocalDateTime createdAt;

    public StockMovementResponse() {
    }

    public StockMovementResponse(
            Long id,
            Long productId,
            String productName,
            MovementType type,
            Integer quantity,
            LocalDateTime createdAt) {

        this.id = id;
        this.productId = productId;
        this.productName = productName;
        this.type = type;
        this.quantity = quantity;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public MovementType getType() {
        return type;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}