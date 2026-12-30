package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.dto.StockMovementResponse;
import com.ayman.inventorymanagementsystem.entity.MovementType;
import com.ayman.inventorymanagementsystem.entity.Product;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;
import com.ayman.inventorymanagementsystem.repository.ProductRepository;
import com.ayman.inventorymanagementsystem.repository.StockMovementRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.ayman.inventorymanagementsystem.entity.StockMovement;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class StockMovementService {

    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;
    private final Clock clock;

    @Autowired
    public StockMovementService(
            StockMovementRepository stockMovementRepository,
            ProductRepository productRepository,
            Clock clock) {

        this.stockMovementRepository = stockMovementRepository;
        this.productRepository = productRepository;
        this.clock = clock;
    }

    public StockMovementService(
            StockMovementRepository stockMovementRepository,
            ProductRepository productRepository) {

        this(
                stockMovementRepository,
                productRepository,
                Clock.systemDefaultZone()
        );
    }
    @Transactional
    public StockMovementResponse createMovement(
            Long productId,
            MovementType type,
            Integer quantity) {

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        if (quantity <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Quantity must be greater than 0"
            );
        }

        if (type == MovementType.OUT && product.getQuantity() < quantity) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Not enough stock"
            );
        }

        if (type == MovementType.IN) {
            product.setQuantity(product.getQuantity() + quantity);
        } else {
            product.setQuantity(product.getQuantity() - quantity);
        }

        productRepository.save(product);

        StockMovement movement = new StockMovement();
        movement.setProduct(product);
        movement.setType(type);
        movement.setQuantity(quantity);
        movement.setCreatedAt(LocalDateTime.now(clock));

        StockMovement savedMovement = stockMovementRepository.save(movement);

        return new StockMovementResponse(
                savedMovement.getId(),
                product.getId(),
                product.getName(),
                savedMovement.getType(),
                savedMovement.getQuantity(),
                savedMovement.getCreatedAt()
        );
    }

    public List<StockMovementResponse> getAllMovements() {

        return stockMovementRepository.findAll()
                .stream()
                .map(movement -> new StockMovementResponse(
                        movement.getId(),
                        movement.getProduct().getId(),
                        movement.getProduct().getName(),
                        movement.getType(),
                        movement.getQuantity(),
                        movement.getCreatedAt()
                ))
                .toList();
    }

    public List<StockMovementResponse> getMovementsByProduct(Long productId) {

        productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        return stockMovementRepository.findByProductId(productId)
                .stream()
                .map(movement -> new StockMovementResponse(
                        movement.getId(),
                        movement.getProduct().getId(),
                        movement.getProduct().getName(),
                        movement.getType(),
                        movement.getQuantity(),
                        movement.getCreatedAt()
                ))
                .toList();
    }
}
