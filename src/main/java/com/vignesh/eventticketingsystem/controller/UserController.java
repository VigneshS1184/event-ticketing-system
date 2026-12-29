package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.UserResponse;
import com.vignesh.eventticketingsystem.dto.UserProfileUpdateRequest;
import com.vignesh.eventticketingsystem.dto.UserUpdateRequest;
import com.vignesh.eventticketingsystem.entity.User;
import com.vignesh.eventticketingsystem.exception.ErrorResponse;
import com.vignesh.eventticketingsystem.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    // Get a user by ID (ADMIN only)
    @Operation(
            summary = "Get user by ID",
            description = "Retrieves a user's details. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "200", description = "User retrieved successfully")
    @ApiResponse(
            responseCode = "404",
            description = "User not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @GetMapping("/users/{id}")
    public UserResponse getUserById(@PathVariable Long id) {
        return userService.getUserById(id);
    }

    // Get all users (ADMIN only)
    @Operation(
            summary = "Get all users",
            description = "Retrieves all registered users. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "200", description = "Users retrieved successfully")
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @GetMapping("/users")
    public List<UserResponse> getAllUsers() {
        return userService.getAllUsers();
    }

    // Get the currently authenticated user's profile
    @Operation(
            summary = "Get my profile",
            description = "Retrieves the profile of the currently authenticated user."
    )
    @ApiResponse(responseCode = "200", description = "Profile retrieved successfully")
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @GetMapping("/users/me")
    public UserResponse getMyProfile(@AuthenticationPrincipal Jwt jwt) {
        User user = getCurrentUser(jwt);
        return toUserResponse(user);
    }

    // Update the currently authenticated user's profile
    @Operation(
            summary = "Update my profile",
            description = "Updates the profile of the currently authenticated user."
    )
    @ApiResponse(responseCode = "200", description = "Profile updated successfully")
    @ApiResponse(
            responseCode = "404",
            description = "User not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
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

    // Update a user (ADMIN only)
    @Operation(
            summary = "Update user",
            description = "Updates a user's details. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "200", description = "User updated successfully")
    @ApiResponse(
            responseCode = "404",
            description = "User not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @PutMapping("/users/{id}")
    public UserResponse updateUser(
            @PathVariable Long id,
            @RequestBody UserUpdateRequest request) {

        return userService.updateUser(id, request);
    }

    // Delete a user (ADMIN only)
    @Operation(
            summary = "Delete user",
            description = "Deletes a user. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "200", description = "User deleted successfully")
    @ApiResponse(
            responseCode = "404",
            description = "User not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @DeleteMapping("/users/{id}")
    public void deleteUser(@PathVariable Long id) {
        userService.deleteUser(id);
    }

    // Resolve the currently authenticated user from the JWT
    private User getCurrentUser(Jwt jwt) {
        return userService.getOrCreateUser(
                jwt.getSubject(),
                jwt.getClaimAsString("preferred_username"),
                jwt.getClaimAsString("email")
        );
    }

    // Convert the User entity into a safe response DTO
    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole()
        );
    }
}
