package com.project.ecommerce.dto;

public class UserResponseDTO {
    private String id;
    private String name;
    private String email;
    private String phoneNumber;
    private String role;
    private String profileImageUrl;
    private String dob;
    private String address;
    private boolean hasPassword;

    public UserResponseDTO(String id, String name, String email, String phoneNumber, String role, String profileImageUrl, String dob, String address) {
        this(id, name, email, phoneNumber, role, profileImageUrl, dob, address, true);
    }

    public UserResponseDTO(String id, String name, String email, String phoneNumber, String role, String profileImageUrl, String dob, String address, boolean hasPassword) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.phoneNumber = phoneNumber;
        this.role = role;
        this.profileImageUrl = profileImageUrl;
        this.dob = dob;
        this.address = address;
        this.hasPassword = hasPassword;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPhoneNumber() { return phoneNumber; }
    public String getRole() { return role; }
    public String getProfileImageUrl() { return profileImageUrl; }
    public String getDob() { return dob; }
    public String getAddress() { return address; }
    public boolean isHasPassword() { return hasPassword; }
}