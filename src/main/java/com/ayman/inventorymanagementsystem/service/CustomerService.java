
package com.ayman.inventorymanagementsystem.service;

import com.ayman.inventorymanagementsystem.entity.Customer;
import com.ayman.inventorymanagementsystem.repository.CustomerRepository;
import com.ayman.inventorymanagementsystem.exception.ResourceNotFoundException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final Clock clock;

    @Autowired
    public CustomerService(
            CustomerRepository customerRepository,
            Clock clock) {
        this.customerRepository = customerRepository;
        this.clock = clock;
    }

    public CustomerService(CustomerRepository customerRepository) {
        this(customerRepository, Clock.systemDefaultZone());
    }

    // Get all customers
    public List<Customer> getAllCustomers() {
        return customerRepository.findAll();
    }

    // Get customer by ID
    public Customer getCustomerById(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Customer not found"));
    }

    // Create customer
    public Customer createCustomer(Customer customer) {
        customer.setName(customer.getName().trim());
        customer.setCreatedAt(LocalDateTime.now(clock));

        return customerRepository.save(customer);
    }

    // Update customer
    public Customer updateCustomer(Long id, Customer updatedCustomer) {
        Customer existingCustomer = getCustomerById(id);

        existingCustomer.setName(updatedCustomer.getName().trim());
        existingCustomer.setPhone(updatedCustomer.getPhone());
        existingCustomer.setEmail(updatedCustomer.getEmail());
        existingCustomer.setAddress(updatedCustomer.getAddress());

        return customerRepository.save(existingCustomer);
    }

    // Delete customer
    public void deleteCustomer(Long id) {
        Customer existingCustomer = getCustomerById(id);
        customerRepository.delete(existingCustomer);
    }
}
