package de.com.saenz.minidoodle.domain.repository;

import de.com.saenz.minidoodle.domain.model.Meeting;

import java.util.List;
import java.util.Optional;

/**
 * Domain repository port for Meeting entities.
 * Pure interface without Spring, JPA, or database framework dependencies.
 */
public interface MeetingRepository {

    Meeting save(Meeting meeting);

    Optional<Meeting> findById(Long id);

    List<Meeting> findByOrganizerId(Long organizerId);

    List<Meeting> findByOrganizerUsername(String username);

    List<Meeting> findByParticipantUserId(Long userId);

    List<Meeting> findByParticipantUsername(String username);

    List<Meeting> findByOrganizerIdAndParticipantUserId(Long organizerId, Long participantId);

    List<Meeting> findByOrganizerAndParticipantUsername(String organizerUsername, String participantUsername);

    void deleteById(Long id);
}
