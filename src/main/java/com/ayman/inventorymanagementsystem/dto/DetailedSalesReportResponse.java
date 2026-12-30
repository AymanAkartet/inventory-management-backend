
package com.ayman.inventorymanagementsystem.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class DetailedSalesReportResponse {

    private final LocalDateTime startDate;
    private final LocalDateTime endDate;

    private final long totalSales;
    private final long totalSaleItems;
    private final long unitsSold;

    private final BigDecimal totalRevenue;
    private final BigDecimal knownCogs;
    private final BigDecimal totalCogs;
    private final BigDecimal grossProfit;
    private final BigDecimal profitMargin;

    private final long missingHistoricalCosts;
    private final long salesWithoutCompletionDate;

    private final boolean costDataComplete;

    private final List<DetailedSaleItemResponse> items;

    public DetailedSalesReportResponse(
            LocalDateTime startDate,
            LocalDateTime endDate,
            long totalSales,
            long totalSaleItems,
            long unitsSold,
            BigDecimal totalRevenue,
            BigDecimal knownCogs,
            BigDecimal totalCogs,
            BigDecimal grossProfit,
            BigDecimal profitMargin,
            long missingHistoricalCosts,
            long salesWithoutCompletionDate,
            boolean costDataComplete,
            List<DetailedSaleItemResponse> items
    ) {
        this.startDate = startDate;
        this.endDate = endDate;
        this.totalSales = totalSales;
        this.totalSaleItems = totalSaleItems;
        this.unitsSold = unitsSold;
        this.totalRevenue = totalRevenue;
        this.knownCogs = knownCogs;
        this.totalCogs = totalCogs;
        this.grossProfit = grossProfit;
        this.profitMargin = profitMargin;
        this.missingHistoricalCosts = missingHistoricalCosts;
        this.salesWithoutCompletionDate = salesWithoutCompletionDate;
        this.costDataComplete = costDataComplete;
        this.items = List.copyOf(items);
    }

    public LocalDateTime getStartDate() {
        return startDate;
    }

    public LocalDateTime getEndDate() {
        return endDate;
    }

    public long getTotalSales() {
        return totalSales;
    }

    public long getTotalSaleItems() {
        return totalSaleItems;
    }

    public long getUnitsSold() {
        return unitsSold;
    }

    public BigDecimal getTotalRevenue() {
        return totalRevenue;
    }

    public BigDecimal getKnownCogs() {
        return knownCogs;
    }

    public BigDecimal getTotalCogs() {
        return totalCogs;
    }

    public BigDecimal getGrossProfit() {
        return grossProfit;
    }

    public BigDecimal getProfitMargin() {
        return profitMargin;
    }

    public long getMissingHistoricalCosts() {
        return missingHistoricalCosts;
    }

    public long getSalesWithoutCompletionDate() {
        return salesWithoutCompletionDate;
    }

    public boolean isCostDataComplete() {
        return costDataComplete;
    }

    public List<DetailedSaleItemResponse> getItems() {
        return items;
    }
}
