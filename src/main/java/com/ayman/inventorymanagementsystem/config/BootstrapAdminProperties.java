package com.ayman.inventorymanagementsystem.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.bootstrap-admin")
public class BootstrapAdminProperties {

    private String username = "";
    private String email = "";
    private String password = "";
    private String fullName = "";

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    @Override
    public String toString() {
        return "BootstrapAdminProperties{" +
                "username='" + username + '\'' +
                ", email='" + email + '\'' +
                ", password=REDACTED" +
                ", fullName='" + fullName + '\'' +
                '}';
    }
}
