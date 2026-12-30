package com.ayman.inventorymanagementsystem.service;
//ghadi ihssb lina 5 arqam 1.totalProducts  2.lowStockProducts  3.totalStock  4.totalStockIn 5.totalStockOut
import com.ayman.inventorymanagementsystem.dto.DashboardResponse;
import com.ayman.inventorymanagementsystem.entity.MovementType;
import com.ayman.inventorymanagementsystem.entity.Product;
import com.ayman.inventorymanagementsystem.entity.StockMovement;
import com.ayman.inventorymanagementsystem.repository.ProductRepository;
import com.ayman.inventorymanagementsystem.repository.StockMovementRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DashboardService {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;

    public DashboardService(
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository) {

        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    public DashboardResponse getDashboard() {

        // Total number of products
        long totalProducts = productRepository.count();

        // Number of products with low stock
        long lowStockProducts = productRepository
                .findLowStockProducts()
                .size();

        // Total quantity currently in stock
        List<Product> products = productRepository.findAll();

        long totalStock = products.stream()
                .mapToLong(Product::getQuantity)
                .sum();

        // Get all stock movements
        List<StockMovement> movements = stockMovementRepository.findAll();

        // Total stock IN
        long totalStockIn = movements.stream()
                .filter(movement -> movement.getType() == MovementType.IN)
                .mapToLong(StockMovement::getQuantity)
                .sum();

        // Total stock OUT
        long totalStockOut = movements.stream()
                .filter(movement -> movement.getType() == MovementType.OUT)
                .mapToLong(StockMovement::getQuantity)
                .sum();

        return new DashboardResponse(
                totalProducts,
                lowStockProducts,
                totalStock,
                totalStockIn,
                totalStockOut
        );
    }
}