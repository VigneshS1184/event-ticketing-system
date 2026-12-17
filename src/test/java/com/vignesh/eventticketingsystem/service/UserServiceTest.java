package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.UserResponse;
import com.vignesh.eventticketingsystem.dto.UserProfileUpdateRequest;
import com.vignesh.eventticketingsystem.entity.User;
import com.vignesh.eventticketingsystem.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserService userService;

    @Test
    void updateUserByKeycloakId_shouldUpdateOnlyTheMatchedUsersProfile() {
        User user = new User();
        user.setId(10L);
        user.setKeycloakId("keycloak-user-a");
        user.setName("Alice");
        user.setEmail("alice@example.com");
        user.setRole("USER");

        UserProfileUpdateRequest request = new UserProfileUpdateRequest();
        request.setName("Alice Updated");

        when(userRepository.findByKeycloakId("keycloak-user-a"))
                .thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);

        UserResponse response = userService.updateUserByKeycloakId(
                "keycloak-user-a",
                request
        );

        assertEquals("Alice Updated", response.getName());
        assertEquals("alice@example.com", response.getEmail());
        assertEquals("USER", user.getRole());
        verify(userRepository).findByKeycloakId("keycloak-user-a");
        verify(userRepository).save(user);
    }
}
