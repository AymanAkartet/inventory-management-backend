package com.ayman.inventorymanagementsystem.controller;
//controller huwa bab li kaydkhel mno backend l frontend
import org.springframework.web.bind.annotation.*;
import com.ayman.inventorymanagementsystem.service.ProductService;//rbatna controller b product service
import com.ayman.inventorymanagementsystem.entity.Product;
import java.util.List;
import jakarta.validation.Valid;

@RestController//katgol l spring had class katakhd http request w treje3 response
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService productService;
//db spring mli kaychuf hadi kaygol controller mhtaj product service n3teh ana
    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public List<Product> getAllProducts() {
        return productService.getAllProducts();
    }

    @GetMapping("/low-stock")
    public List<Product> getLowStockProducts() {
        return productService.getLowStockProducts();
    }

    @GetMapping("/{id}")
    public Product getProductById(@PathVariable Long id) {
        return productService.getProductById(id);
    }
//db ila dkhelti l http://localhost:8080/api/products spring ghadi ydir GET /api/products
//       ↓
//ProductController
//       ↓
//ProductService
//       ↓
//ProductRepository
//       ↓
//PostgreSQL
@PostMapping //bach nzido product
public Product createProduct(@Valid @RequestBody Product product) {return productService.createProduct(product);
}
//db bach ydirlina update product
    @PutMapping("/{id}")
    public Product updateProduct(
            @PathVariable Long id,
            @Valid @RequestBody Product updatedProduct) {

        return productService.updateProduct(id, updatedProduct);
    }
    //db bach ndeletew product
    @DeleteMapping("/{id}")
    public void deleteProduct(@PathVariable Long id) {
        productService.deleteProduct(id);
    }
}