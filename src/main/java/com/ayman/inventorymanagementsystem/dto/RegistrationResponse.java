package com.ayman.inventorymanagementsystem.dto;

import com.ayman.inventorymanagementsystem.entity.Role;

public class RegistrationResponse {

    private Long id;
    private String username;
    private Role role;

    public RegistrationResponse() {
    }

    public RegistrationResponse(Long id, String username, Role role) {
        this.id = id;
        this.username = username;
        this.role = role;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public Role getRole() {
        return role;
    }
}
