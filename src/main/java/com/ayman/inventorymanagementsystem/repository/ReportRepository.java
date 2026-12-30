
package com.ayman.inventorymanagementsystem.repository;

import com.ayman.inventorymanagementsystem.entity.Sale;
import com.ayman.inventorymanagementsystem.entity.SaleStatus;

import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.ayman.inventorymanagementsystem.entity.SaleItem;
import java.util.List;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface ReportRepository extends Repository<Sale, Long> {

    // ==========================================
    // FINANCIAL REPORT QUERIES
    // ==========================================

    // Calculate total revenue
    @Query("""
            SELECT COALESCE(SUM(si.lineTotal), 0)
            FROM SaleItem si
            WHERE si.sale.status = :status
            AND si.sale.completedAt >= :startDate
            AND si.sale.completedAt < :endDate
            """)
    BigDecimal calculateTotalRevenue(
            @Param("status") SaleStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    // Calculate known cost of goods sold
    @Query("""
            SELECT COALESCE(SUM(si.quantity * si.unitCost), 0)
            FROM SaleItem si
            WHERE si.sale.status = :status
            AND si.sale.completedAt >= :startDate
            AND si.sale.completedAt < :endDate
            AND si.unitCost IS NOT NULL
            """)
    BigDecimal calculateKnownCogs(
            @Param("status") SaleStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    // Count completed sales
    @Query("""
            SELECT COUNT(s)
            FROM Sale s
            WHERE s.status = :status
            AND s.completedAt >= :startDate
            AND s.completedAt < :endDate
            """)
    long countCompletedSales(
            @Param("status") SaleStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    // Calculate total units sold
    @Query("""
            SELECT COALESCE(SUM(si.quantity), 0)
            FROM SaleItem si
            WHERE si.sale.status = :status
            AND si.sale.completedAt >= :startDate
            AND si.sale.completedAt < :endDate
            """)
    long calculateUnitsSold(
            @Param("status") SaleStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    // Count sale items with missing historical cost
    @Query("""
            SELECT COUNT(si)
            FROM SaleItem si
            WHERE si.sale.status = :status
            AND si.sale.completedAt >= :startDate
            AND si.sale.completedAt < :endDate
            AND si.unitCost IS NULL
            """)
    long countMissingHistoricalCosts(
            @Param("status") SaleStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    // Count completed sales without completion date
    @Query("""
            SELECT COUNT(s)
            FROM Sale s
            WHERE s.status = :status
            AND s.completedAt IS NULL
            """)
    long countSalesWithoutCompletionDate(
            @Param("status") SaleStatus status
    );


    // ==========================================
    // INVENTORY VALUATION QUERIES
    // ==========================================

    // Calculate inventory value using valid cost prices
    @Query("""
            SELECT COALESCE(SUM(p.quantity * p.costPrice), 0)
            FROM Product p
            WHERE p.quantity > 0
            AND p.costPrice IS NOT NULL
            AND p.costPrice >= 0
            """)
    BigDecimal calculateKnownInventoryValue();


    // Calculate potential revenue from current stock
    @Query("""
            SELECT COALESCE(SUM(p.quantity * p.price), 0)
            FROM Product p
            WHERE p.quantity > 0
            AND p.price IS NOT NULL
            AND p.price >= 0
            """)
    BigDecimal calculateKnownPotentialRevenue();


    // Calculate total available stock units
    @Query("""
            SELECT COALESCE(SUM(p.quantity), 0)
            FROM Product p
            WHERE p.quantity > 0
            """)
    long calculateTotalInventoryUnits();


    // Count all products
    @Query("""
            SELECT COUNT(p)
            FROM Product p
            """)
    long countInventoryProducts();


    // Count products currently in stock
    @Query("""
            SELECT COUNT(p)
            FROM Product p
            WHERE p.quantity > 0
            """)
    long countInStockProducts();


    // Count products currently out of stock
    @Query("""
            SELECT COUNT(p)
            FROM Product p
            WHERE p.quantity = 0
            """)
    long countOutOfStockProducts();


    // Count in-stock products with missing or invalid cost
    @Query("""
            SELECT COUNT(p)
            FROM Product p
            WHERE p.quantity > 0
            AND (
                p.costPrice IS NULL
                OR p.costPrice < 0
            )
            """)
    long countProductsWithInvalidCost();


    // Count in-stock products with missing or invalid selling price
    @Query("""
            SELECT COUNT(p)
            FROM Product p
            WHERE p.quantity > 0
            AND (
                p.price IS NULL
                OR p.price < 0
            )
            """)
    long countProductsWithInvalidSellingPrice();


    // Count products with invalid stock quantities
    @Query("""
            SELECT COUNT(p)
            FROM Product p
            WHERE p.quantity IS NULL
            OR p.quantity < 0
            """)

    long countProductsWithInvalidQuantity();

    // ==========================================
    // DETAILED SALES REPORT QUERIES
    // ==========================================

    @Query("""
            SELECT si
            FROM SaleItem si
            JOIN FETCH si.sale s
            LEFT JOIN FETCH s.customer
            JOIN FETCH si.product
            WHERE s.status = :status
            AND s.completedAt >= :startDate
            AND s.completedAt < :endDate
            ORDER BY s.completedAt DESC,
                     s.id DESC,
                     si.id ASC
            """)
    List<SaleItem> findDetailedSales(
            @Param("status") SaleStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

}
