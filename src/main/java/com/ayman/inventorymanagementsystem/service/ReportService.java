
package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.FinancialReportResponse;
import com.ayman.inventorymanagementsystem.dto.InventoryValuationResponse;
import com.ayman.inventorymanagementsystem.entity.SaleStatus;
import com.ayman.inventorymanagementsystem.repository.ReportRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import com.ayman.inventorymanagementsystem.dto.DetailedSaleItemResponse;
import com.ayman.inventorymanagementsystem.dto.DetailedSalesReportResponse;
import com.ayman.inventorymanagementsystem.entity.SaleItem;
import com.ayman.inventorymanagementsystem.entity.Sale;
import com.ayman.inventorymanagementsystem.entity.Product;

import java.util.ArrayList;
import java.util.List;

@Service
public class ReportService {

    private final ReportRepository reportRepository;
    private final Clock clock;

    @Autowired
    public ReportService(
            ReportRepository reportRepository,
            Clock clock) {
        this.reportRepository = reportRepository;
        this.clock = clock;
    }

    public ReportService(ReportRepository reportRepository) {
        this(reportRepository, Clock.systemDefaultZone());
    }


    // ==========================================
    // FINANCIAL REPORT
    // ==========================================

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public FinancialReportResponse getFinancialReport(
            LocalDateTime startDate,
            LocalDateTime endDate) {

        // 1. Validate report dates

        if (startDate == null || endDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date and end date are required."
            );
        }

        if (!startDate.isBefore(endDate)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date must be before end date."
            );
        }

        // 2. Only completed sales are included

        SaleStatus status = SaleStatus.COMPLETED;

        // 3. Retrieve financial data

        BigDecimal totalRevenue =
                reportRepository.calculateTotalRevenue(
                        status, startDate, endDate
                );

        BigDecimal knownCogs =
                reportRepository.calculateKnownCogs(
                        status, startDate, endDate
                );

        long totalSales =
                reportRepository.countCompletedSales(
                        status, startDate, endDate
                );

        long unitsSold =
                reportRepository.calculateUnitsSold(
                        status, startDate, endDate
                );

        long missingHistoricalCosts =
                reportRepository.countMissingHistoricalCosts(
                        status, startDate, endDate
                );

        long salesWithoutCompletionDate =
                reportRepository.countSalesWithoutCompletionDate(
                        status
                );

        // 4. Check historical cost completeness

        boolean costDataComplete =
                missingHistoricalCosts == 0;

        BigDecimal totalCogs = null;
        BigDecimal grossProfit = null;
        BigDecimal profitMargin = null;

        // 5. Calculate profit only when costs are complete

        if (costDataComplete) {

            totalCogs = knownCogs;

            grossProfit = totalRevenue.subtract(totalCogs);

            if (totalRevenue.signum() > 0) {

                profitMargin = grossProfit
                        .multiply(BigDecimal.valueOf(100))
                        .divide(
                                totalRevenue,
                                2,
                                RoundingMode.HALF_UP
                        );
            }
        }

        // 6. Calculate average order value

        BigDecimal averageOrderValue = BigDecimal.ZERO;

        if (totalSales > 0) {

            averageOrderValue = totalRevenue.divide(
                    BigDecimal.valueOf(totalSales),
                    2,
                    RoundingMode.HALF_UP
            );
        }

        // 7. Return the financial report

        return new FinancialReportResponse(
                startDate,
                endDate,
                totalRevenue,
                knownCogs,
                totalCogs,
                grossProfit,
                profitMargin,
                averageOrderValue,
                totalSales,
                unitsSold,
                missingHistoricalCosts,
                salesWithoutCompletionDate,
                costDataComplete
        );
    }


    // ==========================================
    // INVENTORY VALUATION REPORT
    // ==========================================

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public InventoryValuationResponse getInventoryValuationReport() {

        // 1. Record report generation time

        LocalDateTime generatedAt = LocalDateTime.now(clock);


        // 2. Retrieve known financial values

        BigDecimal knownInventoryValue =
                reportRepository.calculateKnownInventoryValue();

        BigDecimal knownPotentialRevenue =
                reportRepository.calculateKnownPotentialRevenue();


        // 3. Retrieve inventory statistics

        long totalStockUnits =
                reportRepository.calculateTotalInventoryUnits();

        long totalProducts =
                reportRepository.countInventoryProducts();

        long inStockProducts =
                reportRepository.countInStockProducts();

        long outOfStockProducts =
                reportRepository.countOutOfStockProducts();


        // 4. Retrieve data quality statistics

        long productsWithInvalidCost =
                reportRepository.countProductsWithInvalidCost();

        long productsWithInvalidSellingPrice =
                reportRepository.countProductsWithInvalidSellingPrice();

        long productsWithInvalidQuantity =
                reportRepository.countProductsWithInvalidQuantity();


        // 5. Check data completeness

        boolean inventoryValueComplete =
                productsWithInvalidCost == 0
                        && productsWithInvalidQuantity == 0;

        boolean potentialRevenueComplete =
                productsWithInvalidSellingPrice == 0
                        && productsWithInvalidQuantity == 0;

        boolean dataComplete =
                inventoryValueComplete
                        && potentialRevenueComplete;


        // 6. Initialize financial metrics

        BigDecimal totalInventoryValue = null;

        BigDecimal potentialRevenue = null;

        BigDecimal potentialGrossProfit = null;

        BigDecimal potentialProfitMargin = null;


        // 7. Calculate total inventory value

        if (inventoryValueComplete) {

            totalInventoryValue = knownInventoryValue;
        }


        // 8. Calculate total potential revenue

        if (potentialRevenueComplete) {

            potentialRevenue = knownPotentialRevenue;
        }


        // 9. Calculate potential gross profit

        if (dataComplete) {

            potentialGrossProfit =
                    potentialRevenue.subtract(totalInventoryValue);

            if (potentialRevenue.signum() > 0) {

                potentialProfitMargin = potentialGrossProfit
                        .multiply(BigDecimal.valueOf(100))
                        .divide(
                                potentialRevenue,
                                2,
                                RoundingMode.HALF_UP
                        );
            }
        }


        // 10. Return inventory valuation report

        return new InventoryValuationResponse(
                generatedAt,
                knownInventoryValue,
                totalInventoryValue,
                knownPotentialRevenue,
                potentialRevenue,
                potentialGrossProfit,
                potentialProfitMargin,
                totalStockUnits,
                totalProducts,
                inStockProducts,
                outOfStockProducts,
                productsWithInvalidCost,
                productsWithInvalidSellingPrice,
                productsWithInvalidQuantity,
                inventoryValueComplete,
                potentialRevenueComplete,
                dataComplete
        );
    }

    // ==========================================
    // DETAILED SALES REPORT
                // ==========================================

        @Transactional(
                readOnly = true,
                isolation = Isolation.REPEATABLE_READ
        )
        public DetailedSalesReportResponse getDetailedSalesReport(
                LocalDateTime startDate,
                LocalDateTime endDate
    ) {

            // 1. Validate report dates

            if (startDate == null || endDate == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Start date and end date are required."
                );
            }

            if (!startDate.isBefore(endDate)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Start date must be before end date."
                );
            }

            // 2. Retrieve completed sale items

            SaleStatus status = SaleStatus.COMPLETED;

            List<SaleItem> saleItems =
                    reportRepository.findDetailedSales(
                            status,
                            startDate,
                            endDate
                    );

            List<DetailedSaleItemResponse> items =
                    new ArrayList<>();

            // 3. Initialize report totals

            BigDecimal totalRevenue = BigDecimal.ZERO;
            BigDecimal knownCogs = BigDecimal.ZERO;

            long unitsSold = 0;
            long missingHistoricalCosts = 0;

            // 4. Process each sale item

            for (SaleItem item : saleItems) {

                Sale sale = item.getSale();
                Product product = item.getProduct();

                BigDecimal revenue = item.getLineTotal();
                BigDecimal unitCost = item.getUnitCost();

                BigDecimal totalCost = null;
                BigDecimal grossProfit = null;
                BigDecimal profitMargin = null;

                boolean costDataComplete = unitCost != null;

                // Calculate historical cost and profit

                if (costDataComplete) {

                    totalCost = unitCost.multiply(
                            BigDecimal.valueOf(item.getQuantity())
                    );

                    grossProfit = revenue.subtract(totalCost);

                    knownCogs = knownCogs.add(totalCost);

                    if (revenue.signum() > 0) {

                        profitMargin = grossProfit
                                .multiply(BigDecimal.valueOf(100))
                                .divide(
                                        revenue,
                                        2,
                                        RoundingMode.HALF_UP
                                );
                    }

                } else {

                    missingHistoricalCosts++;
                }

                // Update report totals

                totalRevenue = totalRevenue.add(revenue);

                unitsSold += item.getQuantity();

                // Resolve customer name

                String customerName =
                        sale.getCustomer() != null
                                ? sale.getCustomer().getName()
                                : "Unknown Customer";

                // Create detailed sale item response

                items.add(
                        new DetailedSaleItemResponse(
                                sale.getId(),
                                item.getId(),
                                customerName,
                                sale.getCompletedAt(),
                                product.getId(),
                                product.getName(),
                                product.getSku(),
                                item.getQuantity(),
                                item.getUnitPrice(),
                                unitCost,
                                revenue,
                                totalCost,
                                grossProfit,
                                profitMargin,
                                costDataComplete
                        )
                );
            }

            // 5. Retrieve sales statistics

            long totalSales =
                    reportRepository.countCompletedSales(
                            status,
                            startDate,
                            endDate
                    );

            long totalSaleItems = items.size();

            long salesWithoutCompletionDate =
                    reportRepository.countSalesWithoutCompletionDate(
                            status
                    );

            // 6. Check historical cost completeness

            boolean costDataComplete =
                    missingHistoricalCosts == 0;

            BigDecimal totalCogs = null;
            BigDecimal grossProfit = null;
            BigDecimal profitMargin = null;

            // 7. Calculate overall financial performance

            if (costDataComplete) {

                totalCogs = knownCogs;

                grossProfit = totalRevenue.subtract(totalCogs);

                if (totalRevenue.signum() > 0) {

                    profitMargin = grossProfit
                            .multiply(BigDecimal.valueOf(100))
                            .divide(
                                    totalRevenue,
                                    2,
                                    RoundingMode.HALF_UP
                            );
                }
            }

            // 8. Return detailed sales report

            return new DetailedSalesReportResponse(
                    startDate,
                    endDate,
                    totalSales,
                    totalSaleItems,
                    unitsSold,
                    totalRevenue,
                    knownCogs,
                    totalCogs,
                    grossProfit,
                    profitMargin,
                    missingHistoricalCosts,
                    salesWithoutCompletionDate,
                    costDataComplete,
                    items
            );
        }
    }