package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.config.SecurityConfig;
import com.vignesh.eventticketingsystem.dto.UserResponse;
import com.vignesh.eventticketingsystem.entity.User;
import com.vignesh.eventticketingsystem.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class)
@Import({SecurityConfig.class, ServletWebSecurityAutoConfiguration.class})
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void getMyProfile_shouldResolveTheAuthenticatedJwtSubject() throws Exception {
        User user = user(10L, "keycloak-user-a", "alice", "alice@example.com", "USER");
        when(jwtDecoder.decode("user-token")).thenReturn(jwt("user-token", "keycloak-user-a", "USER"));
        when(userService.getOrCreateUser(
                "keycloak-user-a", "alice", "alice@example.com"))
                .thenReturn(user);

        mockMvc.perform(get("/users/me")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.name").value("alice"));

        verify(userService).getOrCreateUser(
                "keycloak-user-a", "alice", "alice@example.com");
    }

    @Test
    void updateMyProfile_shouldUseJwtSubjectAndIgnoreCallerSuppliedIdentityFields()
            throws Exception {

        User user = user(10L, "keycloak-user-a", "alice", "alice@example.com", "USER");
        when(jwtDecoder.decode("user-token")).thenReturn(jwt("user-token", "keycloak-user-a", "USER"));
        when(userService.getOrCreateUser(
                "keycloak-user-a", "alice", "alice@example.com"))
                .thenReturn(user);
        when(userService.updateUserByKeycloakId(eq("keycloak-user-a"), any()))
                .thenReturn(new UserResponse(10L, "Alice", "alice@example.com", "USER"));

        mockMvc.perform(put("/users/me")
                        .header("Authorization", "Bearer user-token")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Alice",
                                  "email": "attacker@example.com",
                                  "role": "ADMIN",
                                  "id": 99,
                                  "keycloakId": "another-user",
                                  "password": "attacker-supplied"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("USER"));

        verify(userService).updateUserByKeycloakId(
                eq("keycloak-user-a"), any());
        verify(userService, never()).updateUser(eq(99L), any());
    }

    @Test
    void ordinaryUser_shouldBeForbiddenFromUserAdministrationEndpoints()
            throws Exception {

        when(jwtDecoder.decode("user-token")).thenReturn(jwt("user-token", "keycloak-user-a", "USER"));

        mockMvc.perform(get("/users")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/users/22")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/users/22")
                        .header("Authorization", "Bearer user-token")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/users/22")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(userService);
    }

    @Test
    void adminRealmRole_shouldAccessUserAdministrationEndpoints()
            throws Exception {

        when(jwtDecoder.decode("admin-token")).thenReturn(jwt("admin-token", "keycloak-admin", "ADMIN"));
        when(userService.getAllUsers()).thenReturn(List.of(
                new UserResponse(22L, "Bob", "bob@example.com", "USER")));
        when(userService.getUserById(22L)).thenReturn(
                new UserResponse(22L, "Bob", "bob@example.com", "USER"));
        when(userService.updateUser(eq(22L), any()))
                .thenReturn(new UserResponse(22L, "Bobby", "bob@example.com", "USER"));

        String authorization = "Bearer admin-token";
        mockMvc.perform(get("/users").header("Authorization", authorization))
                .andExpect(status().isOk());
        mockMvc.perform(get("/users/22").header("Authorization", authorization))
                .andExpect(status().isOk());
        mockMvc.perform(put("/users/22")
                        .header("Authorization", authorization)
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/users/22").header("Authorization", authorization))
                .andExpect(status().isOk());

        verify(userService).getAllUsers();
        verify(userService).getUserById(22L);
        verify(userService).updateUser(eq(22L), any());
        verify(userService).deleteUser(22L);
    }

    @Test
    void selfProfile_shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/users/me"))
                .andExpect(status().isUnauthorized());
    }

    private Jwt jwt(String token, String subject, String role) {
        return Jwt.withTokenValue(token)
                .header("alg", "none")
                .subject(subject)
                .claim("preferred_username", subject.equals("keycloak-admin") ? "admin" : "alice")
                .claim("email", subject.equals("keycloak-admin") ? "admin@example.com" : "alice@example.com")
                .claim("realm_access", Map.of("roles", List.of(role)))
                .build();
    }

    private User user(Long id, String keycloakId, String name, String email, String role) {
        User user = new User();
        user.setId(id);
        user.setKeycloakId(keycloakId);
        user.setName(name);
        user.setEmail(email);
        user.setRole(role);
        return user;
    }
}
