package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.entity.Category;
import com.ayman.inventorymanagementsystem.repository.CategoryRepository;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final Clock clock;

    @Autowired
    public CategoryService(
            CategoryRepository categoryRepository,
            Clock clock) {
        this.categoryRepository = categoryRepository;
        this.clock = clock;
    }

    public CategoryService(CategoryRepository categoryRepository) {
        this(categoryRepository, Clock.systemDefaultZone());
    }

    // Get all categories
    public List<Category> getAllCategories() {
        return categoryRepository.findAll();
    }

    // Get category by ID
    public Category getCategoryById(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Category not found"));
    }

    // Create category
    public Category createCategory(Category category) {

        String name = category.getName().trim();

        if (categoryRepository.existsByName(name)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Category name already exists."
            );
        }

        category.setName(name);
        category.setCreatedAt(LocalDateTime.now(clock));

        return categoryRepository.save(category);
    }

    // Update category
    public Category updateCategory(Long id, Category updatedCategory) {

        Category existingCategory = getCategoryById(id);

        String newName = updatedCategory.getName().trim();

        if (!existingCategory.getName().equals(newName)
                && categoryRepository.existsByName(newName)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Category name already exists."
            );
        }

        existingCategory.setName(newName);
        existingCategory.setDescription(updatedCategory.getDescription());

        return categoryRepository.save(existingCategory);
    }

    // Delete category
    public void deleteCategory(Long id) {

        Category existingCategory = getCategoryById(id);

        categoryRepository.delete(existingCategory);
    }
}