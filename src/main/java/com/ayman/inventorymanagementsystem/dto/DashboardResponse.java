package com.ayman.inventorymanagementsystem.dto;
//had dto ghadi yrje3 lina dashbord
public class DashboardResponse {

    private long totalProducts;
    private long lowStockProducts;
    private long totalStock;
    private long totalStockIn;
    private long totalStockOut;

    public DashboardResponse(
            long totalProducts,
            long lowStockProducts,
            long totalStock,
            long totalStockIn,
            long totalStockOut) {

        this.totalProducts = totalProducts;
        this.lowStockProducts = lowStockProducts;
        this.totalStock = totalStock;
        this.totalStockIn = totalStockIn;
        this.totalStockOut = totalStockOut;
    }

    public long getTotalProducts() {
        return totalProducts;
    }

    public long getLowStockProducts() {
        return lowStockProducts;
    }

    public long getTotalStock() {
        return totalStock;
    }

    public long getTotalStockIn() {
        return totalStockIn;
    }

    public long getTotalStockOut() {
        return totalStockOut;
    }
}