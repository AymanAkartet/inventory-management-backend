package com.ayman.inventorymanagementsystem.controller;
//had controller ay3tena 3 endpoints getstock mvt / product1 / quantiy 10
import com.ayman.inventorymanagementsystem.entity.MovementType;
import com.ayman.inventorymanagementsystem.dto.StockMovementResponse;
import com.ayman.inventorymanagementsystem.service.StockMovementService;
import org.springframework.web.bind.annotation.*;

        import java.util.List;

@RestController
@RequestMapping("/api/stock-movements")
public class StockMovementController {

    private final StockMovementService stockMovementService;

    public StockMovementController(StockMovementService stockMovementService) {
        this.stockMovementService = stockMovementService;
    }

    @GetMapping
    public List<StockMovementResponse> getAllMovements() {
        return stockMovementService.getAllMovements();
    }

    @GetMapping("/product/{productId}")
    public List<StockMovementResponse> getMovementsByProduct(
            @PathVariable Long productId) {

        return stockMovementService.getMovementsByProduct(productId);
    }

    @PostMapping("/product/{productId}")
    public StockMovementResponse createMovement(
            @PathVariable Long productId,
            @RequestParam MovementType type,
            @RequestParam Integer quantity) {

        return stockMovementService.createMovement(
                productId,
                type,
                quantity
        );
    }
}