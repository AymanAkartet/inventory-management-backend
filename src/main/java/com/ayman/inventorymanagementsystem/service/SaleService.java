package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.SaleRequest;
import com.ayman.inventorymanagementsystem.dto.SaleItemRequest;

import com.ayman.inventorymanagementsystem.entity.*;
import com.ayman.inventorymanagementsystem.entity.Customer;
import com.ayman.inventorymanagementsystem.repository.*;

import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Service
public class SaleService {

    private final SaleRepository saleRepository;
    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final StockMovementRepository stockMovementRepository;
    private final Clock clock;

    @Autowired
    public SaleService(
            SaleRepository saleRepository,
            ProductRepository productRepository,
            CustomerRepository customerRepository,
            StockMovementRepository stockMovementRepository,
            Clock clock) {

        this.saleRepository = saleRepository;
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.clock = clock;
    }

    public SaleService(
            SaleRepository saleRepository,
            ProductRepository productRepository,
            CustomerRepository customerRepository,
            StockMovementRepository stockMovementRepository) {

        this(
                saleRepository,
                productRepository,
                customerRepository,
                stockMovementRepository,
                Clock.systemDefaultZone()
        );
    }

    // Get all sales
    @Transactional(readOnly = true)
    public List<Sale> getAllSales() {
        return saleRepository.findAll();
    }

    // Get sale by ID
    @Transactional(readOnly = true)
    public Sale getSaleById(Long id) {
        return saleRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Sale not found"));
    }

    // Create a new sale
    @Transactional
    public Sale createSale(SaleRequest request) {

        if (request.getCustomerId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Customer is required"
            );
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A sale must contain at least one product"
            );
        }

        Customer customer = customerRepository.findById(
                request.getCustomerId()
        ).orElseThrow(() ->
                new ResourceNotFoundException("Customer not found"));

        Sale sale = new Sale();

        sale.setCustomer(customer);
        sale.setStatus(SaleStatus.PENDING);
        sale.setSaleDate(LocalDateTime.now(clock));
        sale.setCreatedAt(LocalDateTime.now(clock));

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (SaleItemRequest itemRequest : request.getItems()) {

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

            if (itemRequest.getUnitPrice() == null ||
                    itemRequest.getUnitPrice().signum() <= 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unit price must be greater than 0"
                );
            }

            Product product = productRepository.findById(
                    itemRequest.getProductId()
            ).orElseThrow(() ->
                    new ResourceNotFoundException("Product not found"));

            SaleItem saleItem = new SaleItem();

            saleItem.setProduct(product);
            saleItem.setQuantity(itemRequest.getQuantity());
            saleItem.setUnitPrice(itemRequest.getUnitPrice());

            BigDecimal lineTotal = itemRequest.getUnitPrice()
                    .multiply(BigDecimal.valueOf(itemRequest.getQuantity()));

            saleItem.setLineTotal(lineTotal);

            sale.addItem(saleItem);

            totalAmount = totalAmount.add(lineTotal);
        }

        sale.setTotalAmount(totalAmount);

        return saleRepository.save(sale);
    }

    // Complete sale, decrease stock and save historical cost
    @Transactional
    public Sale completeSale(Long saleId) {

        Sale sale = saleRepository.findById(saleId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Sale not found"));

        if (sale.getStatus() != SaleStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only pending sales can be completed"
            );
        }

        // First, validate total requested quantity per product.
        // This prevents overselling if the same product appears
        // more than once in the sale.
        Map<Long, Integer> requestedQuantities = new HashMap<>();

        for (SaleItem item : sale.getItems()) {

            Long productId = item.getProduct().getId();

            requestedQuantities.merge(
                    productId,
                    item.getQuantity(),
                    Integer::sum
            );
        }

        for (Map.Entry<Long, Integer> entry : requestedQuantities.entrySet()) {

            Product product = productRepository.findById(entry.getKey())
                    .orElseThrow(() ->
                            new ResourceNotFoundException("Product not found"));

            int currentQuantity = product.getQuantity() == null
                    ? 0
                    : product.getQuantity();

            if (currentQuantity < entry.getValue()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Not enough stock for product: " + product.getName()
                );
            }

            if (product.getCostPrice() == null ||
                    product.getCostPrice().signum() < 0) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Product has no valid cost price: " + product.getName()
                );
            }
        }

        // Complete sale items
        for (SaleItem item : sale.getItems()) {

            Product product = productRepository.findById(
                    item.getProduct().getId()
            ).orElseThrow(() ->
                    new ResourceNotFoundException("Product not found"));

            int currentQuantity = product.getQuantity() == null
                    ? 0
                    : product.getQuantity();

            // Save weighted average cost at the moment of sale completion
            item.setUnitCost(product.getCostPrice());

            // Decrease product stock
            product.setQuantity(
                    currentQuantity - item.getQuantity()
            );

            productRepository.save(product);

            // Record stock OUT movement
            StockMovement movement = new StockMovement();

            movement.setProduct(product);
            movement.setType(MovementType.OUT);
            movement.setQuantity(item.getQuantity());
            movement.setCreatedAt(LocalDateTime.now(clock));

            stockMovementRepository.save(movement);
        }

        // Mark sale as completed
        sale.setStatus(SaleStatus.COMPLETED);

        // Record the actual sale completion date
        sale.setCompletedAt(LocalDateTime.now(clock));

        return saleRepository.save(sale);
    }

    // Cancel pending sale
    @Transactional
    public Sale cancelSale(Long saleId) {

        Sale sale = saleRepository.findById(saleId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Sale not found"));

        if (sale.getStatus() != SaleStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only pending sales can be cancelled"
            );
        }

        sale.setStatus(SaleStatus.CANCELLED);

        return saleRepository.save(sale);
    }
}