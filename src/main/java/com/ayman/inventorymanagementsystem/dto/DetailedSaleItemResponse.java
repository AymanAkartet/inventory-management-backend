
package com.ayman.inventorymanagementsystem.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class DetailedSaleItemResponse {

    private final Long saleId;
    private final Long saleItemId;
    private final String customerName;
    private final LocalDateTime completedAt;

    private final Long productId;
    private final String productName;
    private final String sku;

    private final Integer quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal unitCost;

    private final BigDecimal revenue;
    private final BigDecimal totalCost;
    private final BigDecimal grossProfit;
    private final BigDecimal profitMargin;

    private final boolean costDataComplete;

    public DetailedSaleItemResponse(
            Long saleId,
            Long saleItemId,
            String customerName,
            LocalDateTime completedAt,
            Long productId,
            String productName,
            String sku,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal unitCost,
            BigDecimal revenue,
            BigDecimal totalCost,
            BigDecimal grossProfit,
            BigDecimal profitMargin,
            boolean costDataComplete
    ) {
        this.saleId = saleId;
        this.saleItemId = saleItemId;
        this.customerName = customerName;
        this.completedAt = completedAt;
        this.productId = productId;
        this.productName = productName;
        this.sku = sku;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.unitCost = unitCost;
        this.revenue = revenue;
        this.totalCost = totalCost;
        this.grossProfit = grossProfit;
        this.profitMargin = profitMargin;
        this.costDataComplete = costDataComplete;
    }

    public Long getSaleId() {
        return saleId;
    }

    public Long getSaleItemId() {
        return saleItemId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public Long getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public String getSku() {
        return sku;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getRevenue() {
        return revenue;
    }

    public BigDecimal getTotalCost() {
        return totalCost;
    }

    public BigDecimal getGrossProfit() {
        return grossProfit;
    }

    public BigDecimal getProfitMargin() {
        return profitMargin;
    }

    public boolean isCostDataComplete() {
        return costDataComplete;
    }
}
