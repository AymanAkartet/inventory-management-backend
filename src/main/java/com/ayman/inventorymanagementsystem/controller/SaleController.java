package com.ayman.inventorymanagementsystem.controller;

import com.ayman.inventorymanagementsystem.dto.SaleRequest;
import com.ayman.inventorymanagementsystem.entity.Sale;
import com.ayman.inventorymanagementsystem.service.SaleService;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/sales")
public class SaleController {

    private final SaleService saleService;

    public SaleController(SaleService saleService) {
        this.saleService = saleService;
    }

    // Get all sales
    @GetMapping
    public List<Sale> getAllSales() {
        return saleService.getAllSales();
    }

    // Get sale by ID
    @GetMapping("/{id}")
    public Sale getSaleById(@PathVariable Long id) {
        return saleService.getSaleById(id);
    }

    // Create sale
    @PostMapping
    public Sale createSale(@Valid @RequestBody SaleRequest request) {
        return saleService.createSale(request);
    }

    // Complete sale
    @PutMapping("/{id}/complete")
    public Sale completeSale(@PathVariable Long id) {
        return saleService.completeSale(id);
    }

    // Cancel sale
    @PutMapping("/{id}/cancel")
    public Sale cancelSale(@PathVariable Long id) {
        return saleService.cancelSale(id);
    }
}