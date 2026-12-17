package com.vignesh.eventticketingsystem.service;

import org.springframework.stereotype.Service;
import com.vignesh.eventticketingsystem.repository.UserRepository;

import com.vignesh.eventticketingsystem.entity.User;


import com.vignesh.eventticketingsystem.dto.UserResponse;
import com.vignesh.eventticketingsystem.dto.UserProfileUpdateRequest;
import com.vignesh.eventticketingsystem.dto.UserUpdateRequest;

import java.util.Optional;
import com.vignesh.eventticketingsystem.exception.UserNotFoundException;
import java.util.List;



@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
    this.userRepository = userRepository;
    }

    //get
    public UserResponse getUserById(Long id) {

    Optional<User> user = userRepository.findById(id);

    if (user.isEmpty()) {
        throw new UserNotFoundException("User not found");
    }

    //dto
    User foundUser = user.get();

    return new UserResponse(
            foundUser.getId(),
            foundUser.getName(),
            foundUser.getEmail(),
            foundUser.getRole()
    );
    }
    public List<UserResponse> getAllUsers() {
        List<User> users = userRepository.findAll();

        return users.stream()
        .map(user -> new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole()
        ))
        .toList();
    }

    //update
    public UserResponse updateUser(Long id, UserUpdateRequest request) {

    Optional<User> user = userRepository.findById(id);

    if (user.isEmpty()) {
        throw new UserNotFoundException("User not found");
    }

    User existingUser = user.get();

    existingUser.setName(request.getName());
    existingUser.setEmail(request.getEmail());
    existingUser.setRole(request.getRole());

    User updatedUser = userRepository.save(existingUser);

    return new UserResponse(
        updatedUser.getId(),
        updatedUser.getName(),
        updatedUser.getEmail(),
        updatedUser.getRole()
);

    }

    // Update a profile using the authenticated Keycloak identity, never a client-supplied user ID
    public UserResponse updateUserByKeycloakId(
            String keycloakId,
            UserProfileUpdateRequest request) {

        User existingUser = userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        existingUser.setName(request.getName());

        User updatedUser = userRepository.save(existingUser);

        return new UserResponse(
                updatedUser.getId(),
                updatedUser.getName(),
                updatedUser.getEmail(),
                updatedUser.getRole()
        );
    }

    //delete
    public void deleteUser(Long id) {

    Optional<User> user = userRepository.findById(id);

    if (user.isEmpty()) {
        throw new UserNotFoundException("User not found");
    }
    userRepository.deleteById(id);

}
public User getOrCreateUser(String keycloakId, String username,String email) {

    return userRepository.findByKeycloakId(keycloakId)
            .orElseGet(() -> {

                User user = new User();

                user.setKeycloakId(keycloakId);
                user.setName(username);
                user.setEmail(email);
                user.setPassword("unused");
                user.setRole("USER");

                return userRepository.save(user);
            });
}
}
