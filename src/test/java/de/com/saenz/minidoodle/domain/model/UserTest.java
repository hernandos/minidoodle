package de.com.saenz.minidoodle.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    @Test
    @DisplayName("should create user when username is valid and non-blank")
    void builder_shouldCreateUser_whenUsernameIsValid() {
        User user = User.builder("alice")
                        .id(1L)
                        .name("Alice Wonderland")
                        .email("alice@example.com")
                        .build();

        assertThat(user.getId()).isEqualTo(1L);
        assertThat(user.getUsername()).isEqualTo("alice");
        assertThat(user.getName()).isEqualTo("Alice Wonderland");
        assertThat(user.getEmail()).isEqualTo("alice@example.com");
    }

    @Test
    @DisplayName("should throw NullPointerException when username is null")
    void builder_shouldThrowNullPointerException_whenUsernameIsNull() {
        assertThatThrownBy(() -> User.builder(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("should throw IllegalArgumentException when username is empty or blank")
    void builder_shouldThrowIllegalArgumentException_whenUsernameIsBlank() {
        assertThatThrownBy(() -> User.builder(""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be blank");

        assertThatThrownBy(() -> User.builder("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be blank");
    }

    @Test
    @DisplayName("should verify equality and hashcode based exclusively on username")
    void equalsAndHashCode_shouldDependOnlyOnUsername() {
        User user1 = User.builder("alice")
                         .id(1L)
                         .name("Alice One")
                         .email("alice1@example.com")
                         .build();

        User user2 = User.builder("alice")
                         .id(2L)
                         .name("Alice Two")
                         .email("alice2@example.com")
                         .build();

        User user3 = User.builder("bob")
                         .id(1L)
                         .name("Alice One")
                         .email("alice1@example.com")
                         .build();

        assertThat(user1).isEqualTo(user2);
        assertThat(user1.hashCode()).isEqualTo(user2.hashCode());

        assertThat(user1).isNotEqualTo(user3);
    }
}
