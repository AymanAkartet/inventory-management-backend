
package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.PurchaseRequest;
import com.ayman.inventorymanagementsystem.dto.PurchaseItemRequest;

import com.ayman.inventorymanagementsystem.entity.*;
import com.ayman.inventorymanagementsystem.repository.*;

import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class PurchaseService {

    private final PurchaseRepository purchaseRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final Clock clock;

    @Autowired
    public PurchaseService(
            PurchaseRepository purchaseRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository,
            Clock clock) {

        this.purchaseRepository = purchaseRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.clock = clock;
    }

    public PurchaseService(
            PurchaseRepository purchaseRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository) {

        this(
                purchaseRepository,
                supplierRepository,
                productRepository,
                stockMovementRepository,
                Clock.systemDefaultZone()
        );
    }

    // Get all purchases
    @Transactional(readOnly = true)
    public List<Purchase> getAllPurchases() {
        return purchaseRepository.findAll();
    }

    // Get purchase by ID
    @Transactional(readOnly = true)
    public Purchase getPurchaseById(Long id) {
        return purchaseRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Purchase not found"));
    }

    // Create a new purchase
    @Transactional
    public Purchase createPurchase(PurchaseRequest request) {

        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() ->
                        new ResourceNotFoundException("Supplier not found"));

        Purchase purchase = new Purchase();

        purchase.setSupplier(supplier);
        purchase.setStatus(PurchaseStatus.PENDING);
        purchase.setPurchaseDate(LocalDateTime.now(clock));
        purchase.setCreatedAt(LocalDateTime.now(clock));

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (PurchaseItemRequest itemRequest : request.getItems()) {

            if (itemRequest.getProductId() == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Product ID is required"
                );
            }

            if (itemRequest.getQuantity() == null ||
                    itemRequest.getQuantity() <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Quantity must be greater than 0"
                );
            }

            if (itemRequest.getUnitCost() == null ||
                    itemRequest.getUnitCost().signum() <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unit cost must be greater than 0"
                );
            }

            Product product = productRepository.findById(itemRequest.getProductId())
                    .orElseThrow(() ->
                            new ResourceNotFoundException("Product not found"));

            PurchaseItem purchaseItem = new PurchaseItem();

            purchaseItem.setProduct(product);
            purchaseItem.setQuantity(itemRequest.getQuantity());
            purchaseItem.setUnitCost(itemRequest.getUnitCost());

            BigDecimal lineTotal = itemRequest.getUnitCost()
                    .multiply(BigDecimal.valueOf(itemRequest.getQuantity()));

            purchaseItem.setLineTotal(lineTotal);

            purchase.addItem(purchaseItem);

            totalAmount = totalAmount.add(lineTotal);
        }

        purchase.setTotalAmount(totalAmount);

        return purchaseRepository.save(purchase);
    }

    // Receive purchase and update inventory using Weighted Average Cost
    @Transactional
    public Purchase receivePurchase(Long purchaseId) {

        Purchase purchase = purchaseRepository.findById(purchaseId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Purchase not found"));

        if (purchase.getStatus() != PurchaseStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only pending purchases can be received"
            );
        }

        for (PurchaseItem item : purchase.getItems()) {

            Product product = item.getProduct();

            int currentQuantity = product.getQuantity() == null
                    ? 0
                    : product.getQuantity();

            int receivedQuantity = item.getQuantity();

            BigDecimal oldCostPrice = product.getCostPrice();
            BigDecimal purchaseUnitCost = item.getUnitCost();

            if (currentQuantity < 0 ||
                    receivedQuantity <= 0 ||
                    purchaseUnitCost == null ||
                    purchaseUnitCost.signum() <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Invalid inventory quantity or purchase cost"
                );
            }

            if (currentQuantity > Integer.MAX_VALUE - receivedQuantity) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Inventory quantity exceeds the allowed limit"
                );
            }

            int newQuantity = currentQuantity + receivedQuantity;

            BigDecimal newCostPrice;

            // If there is no old stock, use the new purchase cost directly
            if (currentQuantity == 0) {

                newCostPrice = purchaseUnitCost;

            } else {

                // Existing stock must have a valid cost price
                if (oldCostPrice == null || oldCostPrice.signum() < 0) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Product has existing stock but no valid cost price"
                    );
                }

                BigDecimal oldStockValue = oldCostPrice
                        .multiply(BigDecimal.valueOf(currentQuantity));

                BigDecimal newStockValue = purchaseUnitCost
                        .multiply(BigDecimal.valueOf(receivedQuantity));

                BigDecimal totalStockValue = oldStockValue.add(newStockValue);

                newCostPrice = totalStockValue.divide(
                        BigDecimal.valueOf(newQuantity),
                        4,
                        RoundingMode.HALF_UP
                );
            }

            // Update product quantity and weighted average cost
            product.setQuantity(newQuantity);
            product.setCostPrice(newCostPrice);

            productRepository.save(product);

            // Record stock IN movement
            StockMovement movement = new StockMovement();

            movement.setProduct(product);
            movement.setType(MovementType.IN);
            movement.setQuantity(receivedQuantity);
            movement.setCreatedAt(LocalDateTime.now(clock));

            stockMovementRepository.save(movement);
        }

        purchase.setStatus(PurchaseStatus.RECEIVED);

        return purchaseRepository.save(purchase);
    }

    // Cancel a pending purchase
    @Transactional
    public Purchase cancelPurchase(Long purchaseId) {

        Purchase purchase = purchaseRepository.findById(purchaseId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Purchase not found"));

        if (purchase.getStatus() != PurchaseStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only pending purchases can be cancelled"
            );
        }

        purchase.setStatus(PurchaseStatus.CANCELLED);

        return purchaseRepository.save(purchase);
    }
}
