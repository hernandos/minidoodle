package de.com.saenz.minidoodle.infrastructure.persistence.jpa.adapter;

import de.com.saenz.minidoodle.PostgresIntegrationTest;
import de.com.saenz.minidoodle.domain.model.User;
import de.com.saenz.minidoodle.domain.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@PostgresIntegrationTest
class UserRepositoryAdapterTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CacheManager cacheManager;

    private User createUniqueUser(String prefix) {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder(prefix + "_" + uid)
                                       .name("User " + uid)
                                       .email(prefix + "_" + uid + "@example.com")
                                       .build());
    }

    @Test
    @DisplayName("should find user by username and cache the result in Caffeine")
    void findByUsername_shouldReturnUser_andCacheResult() {
        User user = createUniqueUser("cached_user");

        // First lookup populates the cache
        Optional<User> found = userRepository.findByUsername(user.getUsername());
        assertThat(found).isPresent();
        assertThat(found.get().getUsername()).isEqualTo(user.getUsername());

        // Verify cache has the entry
        var cache = cacheManager.getCache("users-by-username");
        assertThat(cache).isNotNull();
        assertThat(cache.get(user.getUsername())).isNotNull();

        // Second lookup retrieves from cache
        Optional<User> cached = userRepository.findByUsername(user.getUsername());
        assertThat(cached).isPresent();
        assertThat(cached.get().getId()).isEqualTo(user.getId());
    }

    @Test
    @DisplayName("should find missing usernames correctly")
    void findMissingUsernames_shouldReturnOnlyNonExisting() {
        User user1 = createUniqueUser("existing1");
        User user2 = createUniqueUser("existing2");

        List<String> queryUsernames = List.of(user1.getUsername(), "ghost_user_123", user2.getUsername(), "ghost_user_456");
        List<String> missing = userRepository.findMissingUsernames(queryUsernames);

        assertThat(missing).containsExactlyInAnyOrder("ghost_user_123", "ghost_user_456");
    }

    @Test
    @DisplayName("should find users by list of usernames")
    void findByUsernames_shouldReturnMatchingUsers() {
        User user1 = createUniqueUser("batch1");
        User user2 = createUniqueUser("batch2");

        List<User> found = userRepository.findByUsernames(List.of(user1.getUsername(), user2.getUsername(), "nonexistent"));
        assertThat(found).hasSize(2)
                         .extracting(User::getUsername)
                         .containsExactlyInAnyOrder(user1.getUsername(), user2.getUsername());
    }
}
