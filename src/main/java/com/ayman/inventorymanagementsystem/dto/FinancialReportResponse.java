package com.ayman.inventorymanagementsystem.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class FinancialReportResponse {

    private final LocalDateTime startDate;
    private final LocalDateTime endDate;

    private final BigDecimal totalRevenue;
    private final BigDecimal knownCogs;
    private final BigDecimal totalCogs;
    private final BigDecimal grossProfit;
    private final BigDecimal profitMargin;
    private final BigDecimal averageOrderValue;

    private final long totalSales;
    private final long unitsSold;
    private final long missingHistoricalCosts;
    private final long salesWithoutCompletionDate;

    private final boolean costDataComplete;

    public FinancialReportResponse(
            LocalDateTime startDate,
            LocalDateTime endDate,
            BigDecimal totalRevenue,
            BigDecimal knownCogs,
            BigDecimal totalCogs,
            BigDecimal grossProfit,
            BigDecimal profitMargin,
            BigDecimal averageOrderValue,
            long totalSales,
            long unitsSold,
            long missingHistoricalCosts,
            long salesWithoutCompletionDate,
            boolean costDataComplete) {

        this.startDate = startDate;
        this.endDate = endDate;
        this.totalRevenue = totalRevenue;
        this.knownCogs = knownCogs;
        this.totalCogs = totalCogs;
        this.grossProfit = grossProfit;
        this.profitMargin = profitMargin;
        this.averageOrderValue = averageOrderValue;
        this.totalSales = totalSales;
        this.unitsSold = unitsSold;
        this.missingHistoricalCosts = missingHistoricalCosts;
        this.salesWithoutCompletionDate = salesWithoutCompletionDate;
        this.costDataComplete = costDataComplete;
    }

    public LocalDateTime getStartDate() {
        return startDate;
    }

    public LocalDateTime getEndDate() {
        return endDate;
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

    public BigDecimal getAverageOrderValue() {
        return averageOrderValue;
    }

    public long getTotalSales() {
        return totalSales;
    }

    public long getUnitsSold() {
        return unitsSold;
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
}