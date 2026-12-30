package com.ayman.inventorymanagementsystem.repository;
////kangolo l spring bli had repository ms2ola ela product w primary key is long
import com.ayman.inventorymanagementsystem.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
// kangolo l Spring bli had repository ms2ola ela Product w primary key is Long
public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("SELECT p FROM Product p WHERE p.quantity <= p.minimumStock") List<Product> findLowStockProducts();
//had ster kaygol l spring jib liya ga3 product li quantity dyalhom<= minstock
boolean existsBySku(String sku);
}