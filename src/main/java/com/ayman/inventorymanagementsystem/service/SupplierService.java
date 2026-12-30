package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.entity.Supplier;
import com.ayman.inventorymanagementsystem.repository.SupplierRepository;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final Clock clock;

    @Autowired
    public SupplierService(
            SupplierRepository supplierRepository,
            Clock clock) {
        this.supplierRepository = supplierRepository;
        this.clock = clock;
    }

    public SupplierService(SupplierRepository supplierRepository) {
        this(supplierRepository, Clock.systemDefaultZone());
    }

    // Get all suppliers
    public List<Supplier> getAllSuppliers() {
        return supplierRepository.findAll();
    }

    // Get supplier by ID
    public Supplier getSupplierById(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Supplier not found"));
    }

    // Create supplier
    public Supplier createSupplier(Supplier supplier) {
        supplier.setCreatedAt(LocalDateTime.now(clock));

        return supplierRepository.save(supplier);
    }

    // Update supplier
    public Supplier updateSupplier(Long id, Supplier updatedSupplier) {

        Supplier existingSupplier = getSupplierById(id);

        existingSupplier.setName(updatedSupplier.getName());
        existingSupplier.setContactPerson(updatedSupplier.getContactPerson());
        existingSupplier.setPhone(updatedSupplier.getPhone());
        existingSupplier.setEmail(updatedSupplier.getEmail());
        existingSupplier.setAddress(updatedSupplier.getAddress());

        return supplierRepository.save(existingSupplier);
    }

    // Delete supplier
    public void deleteSupplier(Long id) {
        Supplier existingSupplier = getSupplierById(id);

        supplierRepository.delete(existingSupplier);
    }
}