package com.ayman.inventorymanagementsystem.service;
import com.ayman.inventorymanagementsystem.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.List;
import java.time.Clock;
import java.time.LocalDateTime;
import com.ayman.inventorymanagementsystem.entity.Product;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.ayman.inventorymanagementsystem.entity.Category;
import com.ayman.inventorymanagementsystem.repository.CategoryRepository;

//nrbto ProductRepository b ProductService
@Service//had service dir liha management f spring
public class ProductService {
   //product service ghadi tsta3mel product repository
   private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final Clock clock;

    @Autowired
    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            Clock clock) {

        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.clock = clock;
    }

    public ProductService(
            ProductRepository productRepository,
            CategoryRepository categoryRepository) {

        this(productRepository, categoryRepository, Clock.systemDefaultZone());
    }
    //GET /api/products
    public List<Product> getAllProducts() {
        return productRepository.findAll();
    }

    public List<Product> getLowStockProducts() {
        return productRepository.findLowStockProducts();
    }
    //GET /api/products/5 ila lqato atrje3 product
    public Product getProductById(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }
    //nsavyiw product
    public Product createProduct(Product product) {

        if (productRepository.existsBySku(product.getSku())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "SKU already exists. Please use a different SKU."
            );
        }

        LocalDateTime now = LocalDateTime.now(clock);

        product.setCreatedAt(now);
        product.setUpdatedAt(now);
        product.setCategory(resolveCategory(product));

        return productRepository.save(product);
    }
    //ila bghina nchanjiw price
    // Check if SKU is already used by another product
    // Update product
    public Product updateProduct(Long id, Product updatedProduct) {

        Product existingProduct = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        // Check if SKU is already used by another product
        if (!existingProduct.getSku().equals(updatedProduct.getSku())
                && productRepository.existsBySku(updatedProduct.getSku())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "SKU already exists. Please use a different SKU."
            );
        }

        existingProduct.setName(updatedProduct.getName());
        existingProduct.setSku(updatedProduct.getSku());
        existingProduct.setDescription(updatedProduct.getDescription());
        existingProduct.setPrice(updatedProduct.getPrice());
        existingProduct.setCostPrice(updatedProduct.getCostPrice());
        existingProduct.setQuantity(updatedProduct.getQuantity());
        existingProduct.setMinimumStock(updatedProduct.getMinimumStock());
        if (updatedProduct.getCategory() != null) {
            existingProduct.setCategory(resolveCategory(updatedProduct));
        }
        existingProduct.setUpdatedAt(LocalDateTime.now(clock));

        return productRepository.save(existingProduct);
    }
    //ila bghina ndeletew product
    public void deleteProduct(Long id) {
        Product existingProduct = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        productRepository.delete(existingProduct);
    }
    //CREATE → createProduct()
    //READ   → getAllProducts()
    //READ   → getProductById()
    //UPDATE → updateProduct()
    //DELETE → deleteProduct()
    private Category resolveCategory(Product product) {

        if (product.getCategory() == null ||
                product.getCategory().getId() == null) {
            return null;
        }

        return categoryRepository.findById(product.getCategory().getId())
                .orElseThrow(() ->
                        new ResourceNotFoundException("Category not found"));
    }
}
