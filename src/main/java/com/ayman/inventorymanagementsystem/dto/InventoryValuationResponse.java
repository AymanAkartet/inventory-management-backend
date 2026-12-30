
package com.ayman.inventorymanagementsystem.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class InventoryValuationResponse {

    // Report generation date
    private final LocalDateTime generatedAt;

    // Financial metrics
    private final BigDecimal knownInventoryValue;
    private final BigDecimal totalInventoryValue;

    private final BigDecimal knownPotentialRevenue;
    private final BigDecimal potentialRevenue;

    private final BigDecimal potentialGrossProfit;
    private final BigDecimal potentialProfitMargin;

    // Inventory statistics
    private final long totalStockUnits;
    private final long totalProducts;
    private final long inStockProducts;
    private final long outOfStockProducts;

    // Data quality statistics
    private final long productsWithInvalidCost;
    private final long productsWithInvalidSellingPrice;
    private final long productsWithInvalidQuantity;

    // Data completeness indicators
    private final boolean inventoryValueComplete;
    private final boolean potentialRevenueComplete;
    private final boolean dataComplete;


    public InventoryValuationResponse(
            LocalDateTime generatedAt,
            BigDecimal knownInventoryValue,
            BigDecimal totalInventoryValue,
            BigDecimal knownPotentialRevenue,
            BigDecimal potentialRevenue,
            BigDecimal potentialGrossProfit,
            BigDecimal potentialProfitMargin,
            long totalStockUnits,
            long totalProducts,
            long inStockProducts,
            long outOfStockProducts,
            long productsWithInvalidCost,
            long productsWithInvalidSellingPrice,
            long productsWithInvalidQuantity,
            boolean inventoryValueComplete,
            boolean potentialRevenueComplete,
            boolean dataComplete
    ) {
        this.generatedAt = generatedAt;
        this.knownInventoryValue = knownInventoryValue;
        this.totalInventoryValue = totalInventoryValue;
        this.knownPotentialRevenue = knownPotentialRevenue;
        this.potentialRevenue = potentialRevenue;
        this.potentialGrossProfit = potentialGrossProfit;
        this.potentialProfitMargin = potentialProfitMargin;
        this.totalStockUnits = totalStockUnits;
        this.totalProducts = totalProducts;
        this.inStockProducts = inStockProducts;
        this.outOfStockProducts = outOfStockProducts;
        this.productsWithInvalidCost = productsWithInvalidCost;
        this.productsWithInvalidSellingPrice = productsWithInvalidSellingPrice;
        this.productsWithInvalidQuantity = productsWithInvalidQuantity;
        this.inventoryValueComplete = inventoryValueComplete;
        this.potentialRevenueComplete = potentialRevenueComplete;
        this.dataComplete = dataComplete;
    }


    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }

    public BigDecimal getKnownInventoryValue() {
        return knownInventoryValue;
    }

    public BigDecimal getTotalInventoryValue() {
        return totalInventoryValue;
    }

    public BigDecimal getKnownPotentialRevenue() {
        return knownPotentialRevenue;
    }

    public BigDecimal getPotentialRevenue() {
        return potentialRevenue;
    }

    public BigDecimal getPotentialGrossProfit() {
        return potentialGrossProfit;
    }

    public BigDecimal getPotentialProfitMargin() {
        return potentialProfitMargin;
    }

    public long getTotalStockUnits() {
        return totalStockUnits;
    }

    public long getTotalProducts() {
        return totalProducts;
    }

    public long getInStockProducts() {
        return inStockProducts;
    }

    public long getOutOfStockProducts() {
        return outOfStockProducts;
    }

    public long getProductsWithInvalidCost() {
        return productsWithInvalidCost;
    }

    public long getProductsWithInvalidSellingPrice() {
        return productsWithInvalidSellingPrice;
    }

    public long getProductsWithInvalidQuantity() {
        return productsWithInvalidQuantity;
    }

    public boolean isInventoryValueComplete() {
        return inventoryValueComplete;
    }

    public boolean isPotentialRevenueComplete() {
        return potentialRevenueComplete;
    }

    public boolean isDataComplete() {
        return dataComplete;
    }
}
