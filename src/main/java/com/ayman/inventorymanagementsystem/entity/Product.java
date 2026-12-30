package com.ayman.inventorymanagementsystem.entity;

import jakarta.persistence.Entity;//tables dyal PostgreSQL
import jakarta.persistence.GeneratedValue;//kola product endou id dyalo
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;//imta tzad w imta tbdel product
import jakarta.validation.constraints.DecimalMin;//price maykunch negative
import jakarta.validation.constraints.NotBlank;//name w sku maymknch ykono null
import jakarta.validation.constraints.NotNull;//lqima li khasha tkun
import jakarta.validation.constraints.PositiveOrZero;//quantity mat9drch tkun -10
import jakarta.persistence.Column;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.JoinColumn;

@Entity
@Table(name = "products")
public class Product {


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @NotBlank
    private String name;
    @NotBlank
    @Column(unique = true, nullable = false)
    private String sku;
    private String description;
    @NotNull
    @DecimalMin(value = "0.0")
    private BigDecimal price;// price dyal company
    @NotNull
    @DecimalMin(value = "0.0")
    @Column(precision = 14, scale = 4)
    private BigDecimal costPrice;
    @NotNull
    @PositiveOrZero
    private Integer quantity;//shhal kayen f stok
    @NotNull
    @PositiveOrZero
    private Integer minimumStock;//minimum li kayn f stok
    @ManyToOne
    @JoinColumn(name = "category_id")
    private Category category;
    private LocalDateTime createdAt;//imta tzad product
    private LocalDateTime updatedAt;//imta tbdel product

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public BigDecimal getCostPrice() {
        return costPrice;
    }

    public void setCostPrice(BigDecimal costPrice) {
        this.costPrice = costPrice;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public Integer getMinimumStock() {
        return minimumStock;
    }

    public void setMinimumStock(Integer minimumStock) {
        this.minimumStock = minimumStock;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
//hada howa li ghay3ammr object b les infos li jaya mn database
    public Product() {
    }
}