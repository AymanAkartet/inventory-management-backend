
package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.PurchaseRequest;
import com.ayman.inventorymanagementsystem.entity.Purchase;
import com.ayman.inventorymanagementsystem.service.PurchaseService;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = purchaseService;
    }

    // Get all purchases
    @GetMapping
    public List<Purchase> getAllPurchases() {
        return purchaseService.getAllPurchases();
    }

    // Get purchase by ID
    @GetMapping("/{id}")
    public Purchase getPurchaseById(@PathVariable Long id) {
        return purchaseService.getPurchaseById(id);
    }

    // Create a new purchase
    @PostMapping
    public Purchase createPurchase(
            @Valid @RequestBody PurchaseRequest request) {
        return purchaseService.createPurchase(request);
    }

    // Receive purchase
    @PutMapping("/{id}/receive")
    public Purchase receivePurchase(@PathVariable Long id) {
        return purchaseService.receivePurchase(id);
    }

    // Cancel purchase
    @PutMapping("/{id}/cancel")
    public Purchase cancelPurchase(@PathVariable Long id) {
        return purchaseService.cancelPurchase(id);
    }
}
