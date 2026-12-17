package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.UserResponse;
import com.vignesh.eventticketingsystem.dto.UserProfileUpdateRequest;
import com.vignesh.eventticketingsystem.dto.UserUpdateRequest;
import com.vignesh.eventticketingsystem.entity.User;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import com.vignesh.eventticketingsystem.service.UserService;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.bind.annotation.RequestBody;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

import org.springframework.web.bind.annotation.PutMapping;


import org.springframework.web.bind.annotation.DeleteMapping;


@RestController
public class UserController {
    private final UserService userService;

    
    public UserController(UserService userService) {
        this.userService = userService;
    }
    
    @GetMapping("/users/{id}")
    public UserResponse getUserById(@PathVariable Long id) {
        return userService.getUserById(id);
    }

    @GetMapping("/users")
    public List<UserResponse> getAllUsers() {
        return userService.getAllUsers();
    }

    @GetMapping("/users/me")
    public UserResponse getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        User user = getCurrentUser(jwt);
        return toUserResponse(user);
    }

    @PutMapping("/users/me")
    public UserResponse updateMyProfile(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody UserProfileUpdateRequest request) {

        User user = getCurrentUser(jwt);
        return userService.updateUserByKeycloakId(
                user.getKeycloakId(),
                request
        );
    }

    @PutMapping("/users/{id}")
    public UserResponse updateUser(
        @PathVariable Long id,
        @RequestBody UserUpdateRequest request) {

        return userService.updateUser(id, request);
    }

    @DeleteMapping("/users/{id}")
    public void deleteUser(@PathVariable Long id) {
        userService.deleteUser(id);
    }

    private User getCurrentUser(Jwt jwt) {
        return userService.getOrCreateUser(
                jwt.getSubject(),
                jwt.getClaimAsString("preferred_username"),
                jwt.getClaimAsString("email")
        );
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole()
        );
    }
}
