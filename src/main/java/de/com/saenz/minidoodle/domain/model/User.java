package de.com.saenz.minidoodle.domain.model;

import lombok.*;

/**
 * Pure domain entity representing a registered platform user.
 * Zero framework or persistence annotations.
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class User {

    private Long id;

    @NonNull
    @EqualsAndHashCode.Include
    private String username;

    private String name;
    private String email;

    public static UserBuilder builder(@NonNull String username) {
        if (username.isBlank()) {
            throw new IllegalArgumentException("Username must not be blank");
        }
        return new UserBuilder().username(username);
    }
}
